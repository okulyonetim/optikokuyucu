package com.okulyonetim.optikokuyucu.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.okulyonetim.optikokuyucu.exam.FileExamRepository
import com.okulyonetim.optikokuyucu.omr.designer.DesignerStarterTemplates
import com.okulyonetim.optikokuyucu.omr.designer.FileDesignerDocumentRepository
import com.okulyonetim.optikokuyucu.omr.scoring.AnswerKeyPdfExporter
import com.okulyonetim.optikokuyucu.omr.scoring.FileAnswerKeyRepository
import com.okulyonetim.optikokuyucu.omr.scoring.ManualAnswerKeyBuilder
import com.okulyonetim.optikokuyucu.omr.scoring.MiniAnswerKeyLayout
import com.okulyonetim.optikokuyucu.omr.scoring.MiniAnswerKeyPdfExporter
import com.okulyonetim.optikokuyucu.omr.template.ActiveOmrTemplateResolver
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSource
import com.okulyonetim.optikokuyucu.omr.template.OmrRecognitionBindingsResolver
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import java.io.ByteArrayOutputStream

@Composable
fun MiniAnswerKeyScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val examRepository = remember(context) { FileExamRepository(appContext) }
    val keyRepository = remember(context) { FileAnswerKeyRepository(appContext) }
    val documentRepository = remember(context) { FileDesignerDocumentRepository(appContext) }
    val exams = remember { examRepository.list().sortedByDescending { it.examDateEpochDay } }
    val keys = remember { keyRepository.list() }

    var selectedExamId by remember { mutableStateOf<String?>(null) }
    var copies by remember { mutableStateOf(6) }
    var orientation by remember { mutableStateOf(MiniAnswerKeyPdfExporter.Orientation.PORTRAIT) }
    var selectedBooklets by remember { mutableStateOf<Set<String>>(emptySet()) }
    var status by remember { mutableStateOf("") }
    var previewBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingPdfBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingCopyCount by remember { mutableStateOf(0) }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val bytes = pendingPdfBytes
        val savedCopies = pendingCopyCount
        pendingPdfBytes = null
        pendingCopyCount = 0
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openOutputStream(uri, "w").use { output ->
                requireNotNull(output) { "PDF çıktı akışı açılamadı." }
                output.write(bytes)
                output.flush()
            }
        }.onSuccess { status = "Mini cevap anahtarı PDF kaydedildi · $savedCopies adet" }
            .onFailure { error -> status = "PDF kaydedilemedi: ${error.message ?: error.javaClass.simpleName}" }
    }

    val exam = selectedExamId?.let(examRepository::load)
    val resolvedData = remember(exam, selectedExamId) {
        exam?.let { current ->
            val savedDocuments = documentRepository.list()
            val starterDocuments = DesignerStarterTemplates.all()
            val resolved = runCatching {
                ActiveOmrTemplateResolver.resolve(
                    selection = current.templateSelection,
                    savedDocuments = savedDocuments,
                    starterDocuments = starterDocuments
                )
            }.getOrNull() ?: return@let null
            val document = if (current.templateSelection.source != ActiveTemplateSource.DESIGNER_DOCUMENT) null
            else savedDocuments.firstOrNull {
                it.id == current.templateSelection.templateId && it.version == current.templateSelection.templateVersion
            } ?: starterDocuments.firstOrNull {
                it.id == current.templateSelection.templateId && it.version == current.templateSelection.templateVersion
            }
            val sections = ManualAnswerKeyBuilder.sections(document, resolved.template)
            val bindings = OmrRecognitionBindingsResolver.fromTemplate(resolved.template)
            val bookletGridId = bindings.bookletGridId
            val booklets = bookletGridId?.let { gridId -> resolved.template.markGrids.firstOrNull { it.id == gridId } }
                ?.columns
                ?.flatMap { column -> column.marks.map { it.id } }
                ?.distinct()
                .orEmpty()
            MiniAnswerKeyData(resolved.template.id, resolved.template.version, bookletGridId, booklets, sections)
        }
    }

    val data = resolvedData
    val availableEntries = remember(data, keys, exam) {
        if (data == null || exam == null) emptyList() else {
            val matching = keys.filter { key ->
                key.examId == exam.id &&
                    key.templateId == data.templateId &&
                    key.templateVersion == data.templateVersion
            }
            if (data.booklets.isEmpty()) {
                matching.firstOrNull { it.variantValue == null }?.let { key ->
                    listOf(AnswerKeyPdfExporter.SheetEntry(key, exam.name, data.sections))
                }.orEmpty()
            } else {
                data.booklets.mapNotNull { booklet ->
                    matching.firstOrNull { key -> key.variantGridId == data.bookletGridId && key.variantValue == booklet }
                        ?.let { key -> AnswerKeyPdfExporter.SheetEntry(key, exam.name, data.sections) }
                }
            }
        }
    }
    val effectiveEntries = if (selectedBooklets.isEmpty()) availableEntries else {
        availableEntries.filter { it.key.variantValue in selectedBooklets }
    }
    val availableCopyCounts = remember(data?.sections, orientation) {
        data?.let { MiniAnswerKeyLayout.availableCopies(it.sections, orientation) }.orEmpty()
    }
    val recommendedCopies = remember(data?.sections, orientation) {
        data?.let { MiniAnswerKeyLayout.recommendedCopies(it.sections, orientation) } ?: 6
    }

    LaunchedEffect(selectedExamId, data?.templateId, data?.templateVersion, orientation) {
        if (data != null) copies = recommendedCopies
    }
    LaunchedEffect(selectedExamId, selectedBooklets, copies, orientation, effectiveEntries.size) {
        previewBytes = null
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ProductTopBar(
            title = "Mini cevap anahtarı",
            onBack = onBack
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = OptikSpacing.page, end = OptikSpacing.page, bottom = OptikSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
        ) {
            if (exams.isEmpty()) {
                item { ProductEmptyState("Henüz sınav yok", "Mini anahtar için önce bir sınav oluşturup cevap anahtarını gir.") }
            } else {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)) {
                        ProductSectionTitle(
                            "Hangi sınav?",
                            Modifier.padding(bottom = OptikSpacing.sm),
                            supporting = "Anahtar, A4'e sığan en çok kopyayla hazırlanır; kesip dağıtabilirsin."
                        )
                        exams.forEachIndexed { index, item ->
                            val chosen = item.id == selectedExamId
                            ProductListRow(
                                title = item.name,
                                supporting = formatLongDate(item.examDateEpochDay),
                                shape = OptikShape.segment(index, exams.size),
                                selected = chosen,
                                onClick = {
                                    selectedExamId = item.id
                                    selectedBooklets = emptySet()
                                    previewBytes = null
                                    status = ""
                                },
                                trailing = {
                                    if (chosen) Icon(Icons.Rounded.CheckCircle, contentDescription = "Seçili", tint = MaterialTheme.colorScheme.primary)
                                }
                            )
                        }
                    }
                }
            }

            if (exam != null) {
                item {
                    ProductSettingsSection("Kitapçıklar", "Seçim yapmazsan hepsi basılır.") {
                        if (data == null) {
                            ProductNotice("Sınavın optik formu bulunamadı.", tone = ProductBadgeTone.RED)
                        } else if (data.booklets.isEmpty()) {
                            Text("Bu sınavın tek cevap anahtarı var.", style = MaterialTheme.typography.bodyMedium)
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm),
                                verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
                            ) {
                                data.booklets.forEach { booklet ->
                                    val ready = availableEntries.any { it.key.variantValue == booklet }
                                    ProductFilterPill(
                                        if (ready) "$booklet kitapçığı" else "$booklet anahtarı eksik",
                                        selected = booklet in selectedBooklets,
                                        multiple = true,
                                        enabled = ready
                                    ) { selectedBooklets = selectedBooklets.toggleMini(booklet) }
                                }
                            }
                        }
                    }
                }
                item {
                    ProductSettingsSection(
                        "Bir sayfadaki kopya",
                        if (data != null) "Bu soru sayısı için önerilen: $recommendedCopies" else null
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
                        ) {
                            MiniAnswerKeyLayout.supportedCopies.forEach { count ->
                                ProductFilterPill(
                                    count.toString(),
                                    selected = copies == count,
                                    enabled = count in availableCopyCounts
                                ) { copies = count }
                            }
                        }
                        ProductSegmentedChoice(
                            options = listOf(
                                MiniAnswerKeyPdfExporter.Orientation.PORTRAIT to "Dikey",
                                MiniAnswerKeyPdfExporter.Orientation.LANDSCAPE to "Yatay"
                            ),
                            selected = orientation,
                            onSelect = { orientation = it }
                        )
                        if (effectiveEntries.isEmpty()) {
                            ProductNotice("Önce sınavın cevap anahtarını kaydet.", tone = ProductBadgeTone.ORANGE)
                        } else if (copies !in availableCopyCounts) {
                            ProductNotice("Bu kadar kopya sığmıyor; daha küçük bir sayı seç.", tone = ProductBadgeTone.ORANGE)
                        }
                    }
                }
                item {
                    ProductPrimaryButton(
                        text = "Önizlemeyi göster",
                        modifier = Modifier.fillMaxWidth(),
                        enabled = effectiveEntries.isNotEmpty() && copies in availableCopyCounts,
                        onClick = {
                            runCatching {
                                ByteArrayOutputStream().use { output ->
                                    MiniAnswerKeyPdfExporter.export(effectiveEntries, copies, orientation, output)
                                    output.toByteArray()
                                }
                            }.onSuccess { bytes ->
                                previewBytes = bytes
                                status = ""
                            }.onFailure { error ->
                                previewBytes = null
                                status = "PDF önizleme oluşturulamadı: ${error.message ?: error.javaClass.simpleName}"
                            }
                        }
                    )
                }

                previewBytes?.let { bytes ->
                    item {
                        ProductSettingsSection("Önizleme", "Kaydedilecek dosyanın aynısı.") {
                            PdfReportPreview(pdfBytes = bytes, modifier = Modifier.fillMaxWidth())
                            ProductPrimaryButton(
                                text = "PDF olarak kaydet",
                                modifier = Modifier.fillMaxWidth(),
                                icon = Icons.Rounded.PictureAsPdf,
                                onClick = {
                                    pendingPdfBytes = bytes
                                    pendingCopyCount = copies
                                    launcher.launch(miniAnswerKeyFileName(exam.name, copies))
                                }
                            )
                        }
                    }
                }
            }
            if (status.isNotBlank()) item { ProductNotice(status) }
        }
    }
}

private data class MiniAnswerKeyData(
    val templateId: String,
    val templateVersion: Int,
    val bookletGridId: String?,
    val booklets: List<String>,
    val sections: List<com.okulyonetim.optikokuyucu.omr.scoring.ManualAnswerSection>
)

private fun <T> Set<T>.toggleMini(value: T): Set<T> = toMutableSet().apply {
    if (!add(value)) remove(value)
}.toSet()

private fun miniAnswerKeyFileName(examName: String, copies: Int): String {
    val safe = examName.trim().replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').take(48).ifBlank { "sinav" }
    return "$safe-mini-cevap-anahtari-${copies}li.pdf"
}

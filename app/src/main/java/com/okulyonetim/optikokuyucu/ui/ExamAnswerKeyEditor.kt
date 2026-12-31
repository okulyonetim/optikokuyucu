package com.okulyonetim.optikokuyucu.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.okulyonetim.optikokuyucu.exam.AnswerKeyPdfReader
import com.okulyonetim.optikokuyucu.exam.Exam
import com.okulyonetim.optikokuyucu.omr.designer.DesignerStarterTemplates
import com.okulyonetim.optikokuyucu.omr.designer.FileDesignerDocumentRepository
import com.okulyonetim.optikokuyucu.omr.gallery.GalleryOmrReader
import com.okulyonetim.optikokuyucu.omr.scoring.AnswerKey
import com.okulyonetim.optikokuyucu.omr.scoring.AnswerKeyCapture
import com.okulyonetim.optikokuyucu.omr.scoring.AnswerKeyChoiceCodec
import com.okulyonetim.optikokuyucu.omr.scoring.AnswerKeySource
import com.okulyonetim.optikokuyucu.omr.scoring.AnswerKeySpreadsheetImporter
import com.okulyonetim.optikokuyucu.omr.scoring.AnswerKeyXlsxExporter
import com.okulyonetim.optikokuyucu.omr.scoring.FileAnswerKeyRepository
import com.okulyonetim.optikokuyucu.omr.scoring.ManualAnswerKeyBuilder
import com.okulyonetim.optikokuyucu.omr.scoring.StoredAnswerKey
import com.okulyonetim.optikokuyucu.omr.scoring.questionsNotAsked
import com.okulyonetim.optikokuyucu.omr.template.ActiveOmrTemplateResolver
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSource
import com.okulyonetim.optikokuyucu.omr.template.OmrRecognitionBindingsResolver
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import com.okulyonetim.optikokuyucu.ui.theme.OptikTheme
import java.io.File
import java.util.concurrent.Executors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamAnswerKeyEditor(
    exam: Exam,
    openCvReady: Boolean,
    onChanged: () -> Unit = {}
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val feedback = LocalAppFeedback.current
    val repository = remember(context) { FileAnswerKeyRepository(appContext) }
    val documentRepository = remember(context) { FileDesignerDocumentRepository(appContext) }
    val savedDocuments = remember(exam.templateSelection) { documentRepository.list() }
    val starterDocuments = remember { DesignerStarterTemplates.all() }
    val resolved = remember(exam.templateSelection, savedDocuments, starterDocuments) {
        runCatching {
            ActiveOmrTemplateResolver.resolve(
                selection = exam.templateSelection,
                savedDocuments = savedDocuments,
                starterDocuments = starterDocuments
            )
        }.getOrNull()
    }

    if (resolved == null) {
        ProductEmptyState(
            title = "Cevap anahtarı açılamadı",
            body = "Sınavın optik formu bulunamadı veya bozulmuş. Sınavı düzenleyip formunu yeniden seç."
        )
        return
    }

    val template = resolved.template
    val designerDocument = remember(exam.templateSelection, savedDocuments, starterDocuments) {
        if (exam.templateSelection.source != ActiveTemplateSource.DESIGNER_DOCUMENT) null
        else savedDocuments.firstOrNull {
            it.id == exam.templateSelection.templateId && it.version == exam.templateSelection.templateVersion
        } ?: starterDocuments.firstOrNull {
            it.id == exam.templateSelection.templateId && it.version == exam.templateSelection.templateVersion
        }
    }
    val sections = remember(designerDocument, template) {
        ManualAnswerKeyBuilder.sections(designerDocument, template)
    }
    val rowsById = remember(template) { template.bubbleRows.associateBy { it.id } }
    val bindings = remember(template) { OmrRecognitionBindingsResolver.fromTemplate(template) }
    val bookletGridId = bindings.bookletGridId
    val bookletChoices = remember(template, bookletGridId) {
        bookletGridId?.let { gridId -> template.markGrids.firstOrNull { it.id == gridId } }
            ?.columns
            ?.flatMap { column -> column.marks.map { it.id } }
            ?.distinct()
            .orEmpty()
    }
    val worker = remember { Executors.newSingleThreadExecutor() }
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }

    fun examKeys(): List<StoredAnswerKey> = repository.list().filter { it.examId == exam.id }

    var keys by remember(exam.id) { mutableStateOf(examKeys()) }
    var booklet by remember(exam.id, bookletChoices) { mutableStateOf(bookletChoices.firstOrNull()) }
    var sectionId by remember(exam.id, sections) { mutableStateOf(sections.firstOrNull()?.id) }
    var answers by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var optionsOpen by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingXlsx by remember { mutableStateOf<ByteArray?>(null) }
    var pdfReview by remember { mutableStateOf<PdfKeyReviewState?>(null) }

    fun matchingKey(): StoredAnswerKey? = keys.firstOrNull { key ->
        key.examId == exam.id &&
            key.templateId == template.id &&
            key.templateVersion == template.version &&
            if (booklet.isNullOrBlank()) {
                key.variantGridId == null && key.variantValue == null
            } else {
                key.variantGridId == bookletGridId && key.variantValue == booklet
            }
    }

    LaunchedEffect(booklet, keys) {
        answers = matchingKey()?.answerKey?.answers.orEmpty()
    }

    DisposableEffect(Unit) {
        onDispose { worker.shutdown() }
    }

    fun refreshKeys(message: String? = null) {
        keys = examKeys()
        message?.let {
            status = it
            feedback.success(it)
        }
        onChanged()
    }

    fun persistAnswers(updated: Map<String, String>) {
        runCatching {
            if (updated.isEmpty()) {
                repository.delete(
                    templateId = template.id,
                    templateVersion = template.version,
                    variantGridId = if (booklet.isNullOrBlank()) null else bookletGridId,
                    variantValue = booklet,
                    examId = exam.id
                )
            } else {
                StoredAnswerKey(
                    answerKey = AnswerKey(template.id, template.version, updated),
                    variantGridId = if (booklet.isNullOrBlank()) null else bookletGridId,
                    variantValue = booklet,
                    source = AnswerKeySource.MANUAL,
                    examId = exam.id
                ).also(repository::save)
            }
        }.onSuccess {
            answers = updated
            keys = examKeys()
            status = "Otomatik kaydedildi · ${updated.size}/${template.bubbleRows.size} soru"
            onChanged()
        }.onFailure { error ->
            val message = "Anahtar kaydedilemedi: ${error.message ?: error.javaClass.simpleName}"
            status = message
            feedback.error(message)
        }
    }

    fun toggleChoice(questionId: String, choice: String) {
        val rowChoices = rowsById[questionId]?.bubbles?.map { it.id }.orEmpty()
        val selected = AnswerKeyChoiceCodec.decode(answers[questionId]).toMutableSet()
        if (choice in selected) selected.remove(choice) else selected.add(choice)
        val ordered = rowChoices.filter { it in selected }
        val updated = answers.toMutableMap()
        if (ordered.isEmpty()) updated.remove(questionId)
        else updated[questionId] = AnswerKeyChoiceCodec.encode(ordered)
        persistAnswers(updated)
    }

    /** The key a teacher marked on one of the exam's own forms. */
    fun readMarkedForm(uri: Uri, source: AnswerKeySource, openBooklet: String?): StoredAnswerKey {
        val result = GalleryOmrReader.read(context = context, uri = uri, template = template, allowFullFrameFallback = true)
        try {
            result.requireReadable()
            val capture = AnswerKeyCapture.fromRead(template.id, template.version, result.bubbleResult)
            require(capture.successful) {
                "Formda boş veya şüpheli sorular var: ${capture.invalidQuestionIds.take(8).joinToString(", ")}"
            }
            val targetBooklet = bindings.booklet(result.markGridResult)?.takeIf { it in bookletChoices } ?: openBooklet
            if (bookletGridId != null) require(!targetBooklet.isNullOrBlank()) { "Kitapçık türünü seç." }
            return StoredAnswerKey(
                answerKey = requireNotNull(capture.answerKey),
                variantGridId = if (targetBooklet.isNullOrBlank()) null else bookletGridId,
                variantValue = targetBooklet,
                source = source,
                examId = exam.id
            )
        } finally {
            result.bitmap.recycle()
        }
    }

    /** The key a publisher printed as a table or a list. */
    fun readPrintedKey(uri: Uri, openBooklet: String?): PdfKeyReviewState {
        val file = AnswerKeyPdfReader.read(context, uri, sections)
        val booklets = file.forBooklets(bookletChoices, openBooklet)
        return PdfKeyReviewState(
            booklets = booklets,
            warning = file.warningFor(exam.participants.map { it.className } + exam.papers.map { it.className }, openBooklet),
            replaces = booklets.any { read -> examKeys().any { it.variantValue == read.booklet && it.answerKey.answers.isNotEmpty() } }
        )
    }

    fun fail(message: String) {
        busy = false
        status = message
        feedback.error(message)
    }

    /** A photo or a picture from the gallery: a marked form, or the printed key of a publisher. */
    fun importPicture(uri: Uri, source: AnswerKeySource) {
        if (busy) return
        val openBooklet = booklet
        busy = true
        status = "Cevap anahtarı okunuyor…"
        worker.execute {
            val marked = runCatching {
                check(openCvReady) { "Form okuyucu hazır değil." }
                readMarkedForm(uri, source, openBooklet).also(repository::save)
            }
            val printed = if (marked.isSuccess) null else runCatching { readPrintedKey(uri, openBooklet) }
            mainExecutor.execute {
                val stored = marked.getOrNull()
                val review = printed?.getOrNull()
                when {
                    stored != null -> {
                        if (!stored.variantValue.isNullOrBlank()) booklet = stored.variantValue
                        busy = false
                        refreshKeys("Cevap anahtarı aktarıldı · ${stored.answerKey.answers.size} soru")
                    }
                    review != null -> {
                        busy = false
                        status = ""
                        pdfReview = review
                    }
                    else -> fail(
                        "Cevaplar alınamadı. İşaretlenmiş form olarak: ${marked.exceptionOrNull()?.message.orEmpty()} " +
                            "Basılı anahtar olarak: ${printed?.exceptionOrNull()?.message.orEmpty()}"
                    )
                }
            }
        }
    }

    val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) importPicture(uri, AnswerKeySource.GALLERY)
    }

    fun createCameraUri(): Uri {
        val directory = File(context.cacheDir, "exam-answer-key-camera").apply { mkdirs() }
        val file = File(directory, "answer-key-${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (success && uri != null) importPicture(uri, AnswerKeySource.CAMERA)
    }
    fun launchCamera() {
        runCatching { createCameraUri() }
            .onSuccess { uri -> pendingCameraUri = uri; cameraLauncher.launch(uri) }
            .onFailure { feedback.error("Kamera açılamadı: ${it.message ?: it.javaClass.simpleName}") }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else feedback.warning("Kamera izni verilmedi.")
    }
    fun requestCamera() {
        if (busy) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            launchCamera()
        } else permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    val spreadsheetPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || busy) return@rememberLauncherForActivityResult
        val requestedBooklet = booklet
        busy = true
        worker.execute {
            runCatching {
                val fileName = examAnswerKeyContentName(context, uri) ?: "cevap-anahtari.xlsx"
                val imported = context.contentResolver.openInputStream(uri).use { input ->
                    requireNotNull(input) { "Excel dosyası açılamadı." }
                    AnswerKeySpreadsheetImporter.import(
                        input = input,
                        fileName = fileName,
                        template = template,
                        fallbackVariant = requestedBooklet
                    )
                }
                val targetBooklet = imported.variantValue ?: requestedBooklet
                if (bookletGridId != null) {
                    require(!targetBooklet.isNullOrBlank()) { "Kitapçık türünü seçin." }
                    require(targetBooklet in bookletChoices) { "Excel kitapçık türü forma ait değil: $targetBooklet" }
                }
                StoredAnswerKey(
                    answerKey = imported.answerKey,
                    variantGridId = if (targetBooklet.isNullOrBlank()) null else bookletGridId,
                    variantValue = targetBooklet,
                    source = AnswerKeySource.SPREADSHEET,
                    examId = exam.id
                ).also(repository::save)
            }.onSuccess { stored ->
                mainExecutor.execute {
                    if (!stored.variantValue.isNullOrBlank()) booklet = stored.variantValue
                    busy = false
                    refreshKeys("Excel anahtarı içe aktarıldı")
                }
            }.onFailure { error ->
                mainExecutor.execute {
                    busy = false
                    val message = "Excel içe aktarılamadı: ${error.message ?: error.javaClass.simpleName}"
                    status = message
                    feedback.error(message)
                }
            }
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || busy) return@rememberLauncherForActivityResult
        val openBooklet = booklet
        busy = true
        status = "Dosya okunuyor…"
        worker.execute {
            val outcome = runCatching { readPrintedKey(uri, openBooklet) }
            mainExecutor.execute {
                outcome.onSuccess {
                    busy = false
                    status = ""
                    pdfReview = it
                }.onFailure { fail("Cevaplar alınamadı. ${it.message ?: it.javaClass.simpleName}") }
            }
        }
    }

    fun saveReview(review: PdfKeyReviewState) {
        runCatching {
            review.booklets.map { key ->
                StoredAnswerKey(
                    answerKey = AnswerKey(template.id, template.version, key.answers),
                    variantGridId = key.booklet?.let { bookletGridId },
                    variantValue = key.booklet,
                    source = AnswerKeySource.SPREADSHEET,
                    examId = exam.id
                )
            }.forEach(repository::save)
        }.onSuccess {
            val names = review.booklets.mapNotNull { it.booklet }
            if (names.isNotEmpty() && booklet !in names) booklet = names.first()
            val count = review.booklets.map { it.answers.size }.distinct().joinToString(" ve ")
            refreshKeys(
                when (names.size) {
                    0 -> "$count cevap kaydedildi"
                    1 -> "${names.single()} kitapçığına $count cevap kaydedildi"
                    else -> "${names.dropLast(1).joinToString(", ")} ve ${names.last()} kitapçığı kaydedildi, her birinde $count cevap"
                }
            )
        }.onFailure { error -> feedback.error("Anahtar kaydedilemedi. ${error.message ?: error.javaClass.simpleName}") }
    }

    val xlsxLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(EXAM_XLSX_MIME)
    ) { uri ->
        val bytes = pendingXlsx
        pendingXlsx = null
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openOutputStream(uri, "w").use { output ->
                requireNotNull(output) { "XLSX çıktı akışı açılamadı." }
                output.write(bytes)
                output.flush()
            }
        }.onSuccess {
            feedback.success("Cevap anahtarı dışa aktarıldı.")
        }.onFailure {
            feedback.error("Dışa aktarılamadı: ${it.message ?: it.javaClass.simpleName}")
        }
    }

    fun exportCurrent() {
        val scopedKeys = keys.filter { key ->
            key.examId == exam.id &&
                key.templateId == template.id &&
                key.templateVersion == template.version
        }
        if (scopedKeys.isEmpty()) {
            feedback.warning("Önce en az bir cevap anahtarı oluşturun.")
            return
        }
        runCatching {
            AnswerKeyXlsxExporter.exportStructured(
                keys = scopedKeys,
                sections = sections,
                subjectName = exam.subjectName.takeIf { it.isNotBlank() }
            )
        }.onSuccess { bytes ->
            pendingXlsx = bytes
            xlsxLauncher.launch(examAnswerKeyFileName(exam.name, null))
        }.onFailure {
            feedback.error("XLSX oluşturulamadı: ${it.message ?: it.javaClass.simpleName}")
        }
    }

    val selectedSection = sections.firstOrNull { it.id == sectionId } ?: sections.firstOrNull()

    val section = selectedSection
    if (section == null) {
        ProductEmptyState("Cevap alanı yok", "Bu formda soru bulunmuyor.")
        return
    }
    val answeredCount = section.questionIds.count { AnswerKeyChoiceCodec.decode(answers[it]).isNotEmpty() }
    val notAsked = questionsNotAsked(section.questionIds, answers.keys)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = OptikSpacing.lg, bottom = OptikSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)
    ) {
        item {
            Column(
                modifier = Modifier.padding(bottom = OptikSpacing.md),
                verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
            ) {
                if (bookletChoices.isNotEmpty()) {
                    Row(
                        modifier = Modifier.padding(horizontal = OptikSpacing.page),
                        horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Kitapçık", modifier = Modifier.padding(horizontal = OptikSpacing.xs), style = MaterialTheme.typography.titleSmall)
                        bookletChoices.forEach { value ->
                            ProductFilterPill(value, selected = value == booklet) { booklet = value }
                        }
                    }
                }
                if (sections.size > 1) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = OptikSpacing.page),
                        horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
                    ) {
                        items(sections, key = { it.id }) { item ->
                            ProductFilterPill(item.label, selected = item.id == section.id) { sectionId = item.id }
                        }
                    }
                }
                Row(
                    modifier = Modifier.padding(start = 20.dp, end = OptikSpacing.page),
                    horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)) {
                        Text("${section.questionIds.size} sorudan $answeredCount cevap girildi", style = MaterialTheme.typography.titleSmall)
                        Text(
                            status.ifBlank { "Birden çok doğru cevap varsa hepsine dokun." },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ProductSecondaryButton(onClick = { optionsOpen = true }) {
                        Text("Aktar", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        itemsIndexed(section.questionIds, key = { _, id -> id }) { index, questionId ->
            val choices = rowsById[questionId]?.bubbles?.map { it.id }.orEmpty()
            val selectedChoices = AnswerKeyChoiceCodec.decode(answers[questionId]).toSet()
            ProductPanel(
                modifier = Modifier.fillMaxWidth().padding(horizontal = OptikSpacing.page),
                shape = OptikShape.segment(index, section.questionIds.size)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = OptikSpacing.lg, vertical = OptikSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
                ) {
                    Text("${index + 1}", modifier = Modifier.width(36.dp), style = numeralStyle(OptikTextSize.title))
                    choices.forEach { choice ->
                        AnswerBubble(
                            choice = choice,
                            selected = choice in selectedChoices,
                            onClick = { toggleChoice(questionId, choice) },
                            fill = OptikTheme.result.correct,
                            onFill = OptikTheme.result.onFill,
                            size = 42.dp
                        )
                    }
                }
            }
        }
        if (notAsked.isNotEmpty()) {
            item(key = "not-asked") {
                val first = section.questionIds.indexOf(notAsked.first()) + 1
                val last = section.questionIds.size
                Text(
                    "${if (first == last) "$last. sorunun" else "$first–$last. soruların"} cevabı yok. " +
                        "Bu haliyle sınavda sorulmamış sayılır ve puanlamaya girmez.",
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = OptikSpacing.md),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    pdfReview?.let { review ->
        PdfKeyReview(
            state = review,
            sections = sections,
            onDismiss = { pdfReview = null },
            onSave = {
                pdfReview = null
                saveReview(review)
            }
        )
    }

    if (optionsOpen) {
        ProductActionSheet(
            title = booklet?.let { "$it kitapçığının anahtarı" } ?: "Cevap anahtarı",
            onDismiss = { optionsOpen = false }
        ) {
            fun run(action: () -> Unit): () -> Unit = {
                optionsOpen = false
                action()
            }
            ProductSheetAction(
                Icons.Rounded.PhotoCamera, "Kamerayla oku",
                supporting = "İşaretlenmiş form veya basılı cevap anahtarı",
                enabled = !busy,
                onClick = run(::requestCamera)
            )
            ProductSheetAction(
                Icons.Rounded.PhotoLibrary, "Galeriden seç",
                supporting = "İşaretlenmiş form veya basılı cevap anahtarı",
                enabled = !busy,
                onClick = run { galleryPicker.launch("image/*") }
            )
            ProductSheetAction(
                Icons.Rounded.PictureAsPdf, "Dosyalardan al",
                supporting = if (bookletChoices.isEmpty()) "Yayınevinin PDF'i veya resmi"
                else "Yayınevinin PDF'i veya resmi, tüm kitapçıklar birlikte",
                enabled = !busy,
                onClick = run { pdfPicker.launch(arrayOf("application/pdf", "image/*")) }
            )
            ProductSheetAction(
                Icons.Rounded.UploadFile, "Excel'den al",
                enabled = !busy,
                onClick = run { spreadsheetPicker.launch(arrayOf(EXAM_XLSX_MIME, "application/vnd.ms-excel", "application/octet-stream")) }
            )
            ProductSheetAction(Icons.Rounded.TableChart, "Excel'e kaydet", onClick = run(::exportCurrent))
        }
    }
}

private fun examAnswerKeyContentName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
    }
}.getOrNull()

private fun examAnswerKeyFileName(examName: String, booklet: String?): String {
    val base = examName.trim()
        .replace(Regex("[^\\p{L}\\p{N}]+"), "-")
        .trim('-')
        .take(42)
        .ifBlank { "sinav" }
    return "$base-cevap-anahtari${booklet?.let { "-$it" }.orEmpty()}.xlsx"
}

private const val EXAM_XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

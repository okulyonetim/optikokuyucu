package com.okulyonetim.optikokuyucu.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.exam.Exam
import com.okulyonetim.optikokuyucu.exam.FileExamRepository
import com.okulyonetim.optikokuyucu.ocr.OcrAnswerKeyExtraction
import com.okulyonetim.optikokuyucu.ocr.OcrAnswerKeyParser
import com.okulyonetim.optikokuyucu.ocr.OcrAnswerTableParser
import com.okulyonetim.optikokuyucu.ocr.OcrRecognitionResult
import com.okulyonetim.optikokuyucu.ocr.OcrTextRecognizer
import com.okulyonetim.optikokuyucu.ocr.toDrafts
import com.okulyonetim.optikokuyucu.ocr.toTableSubjects
import com.okulyonetim.optikokuyucu.omr.designer.DesignerStarterTemplates
import com.okulyonetim.optikokuyucu.omr.designer.FileDesignerDocumentRepository
import com.okulyonetim.optikokuyucu.omr.scoring.AnswerKey
import com.okulyonetim.optikokuyucu.omr.scoring.AnswerKeySource
import com.okulyonetim.optikokuyucu.omr.scoring.FileAnswerKeyRepository
import com.okulyonetim.optikokuyucu.omr.scoring.ManualAnswerKeyBuilder
import com.okulyonetim.optikokuyucu.omr.scoring.ManualAnswerSection
import com.okulyonetim.optikokuyucu.omr.scoring.StoredAnswerKey
import com.okulyonetim.optikokuyucu.omr.template.ActiveOmrTemplateResolver
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSource
import com.okulyonetim.optikokuyucu.omr.template.OmrRecognitionBindingsResolver
import com.okulyonetim.optikokuyucu.omr.template.OmrTemplate
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import com.okulyonetim.optikokuyucu.ui.theme.OptikTheme

private enum class OcrWorkspaceMode { DOCUMENT_LAYOUT, ANSWER_KEY }
private enum class OcrWritingMode { PRINTED, HANDWRITING }

private data class OcrExamTarget(
    val exam: Exam,
    val template: OmrTemplate,
    val sections: List<ManualAnswerSection>,
    val bookletGridId: String?,
    val bookletChoices: List<String>
)

@Composable
fun OcrWorkspaceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val exams = remember(context) { FileExamRepository(appContext).list() }
    val keyRepository = remember(context) { FileAnswerKeyRepository(appContext) }

    var mode by remember { mutableStateOf(OcrWorkspaceMode.DOCUMENT_LAYOUT) }
    var writingMode by remember { mutableStateOf(OcrWritingMode.PRINTED) }
    var selectedExamId by remember { mutableStateOf<String?>(null) }
    var examMenuOpen by remember { mutableStateOf(false) }
    var recognition by remember { mutableStateOf<OcrRecognitionResult?>(null) }
    var extraction by remember { mutableStateOf<OcrAnswerKeyExtraction?>(null) }
    var tableReview by remember { mutableStateOf<OcrTableReviewState?>(null) }
    var editedAnswers by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var selectedBooklet by remember { mutableStateOf<String?>(null) }
    var bookletMenuOpen by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

    val selectedExam = remember(selectedExamId, exams) { exams.firstOrNull { it.id == selectedExamId } }
    val target = remember(selectedExam?.id, selectedExam?.templateSelection) {
        selectedExam?.let { loadOcrExamTarget(appContext, it) }
    }

    fun processPages(pageUris: List<android.net.Uri>) {
        if (busy || pageUris.isEmpty()) return
        busy = true
        status = when {
            writingMode == OcrWritingMode.HANDWRITING -> "Belge düzeltildi · el yazısı iyileştirilerek yerinde tanınıyor…"
            pageUris.size > 1 -> "Belge düzeltildi · ${pageUris.size} sayfa yerleşimi korunarak tanınıyor…"
            else -> "Belge düzeltildi · metinler kendi konumlarında tanınıyor…"
        }
        OcrTextRecognizer.recognizePages(
            context = appContext,
            uris = pageUris,
            handwritingMode = writingMode == OcrWritingMode.HANDWRITING,
            answerKeyMode = mode == OcrWorkspaceMode.ANSWER_KEY
        ) { result ->
            busy = false
            result.onSuccess { value ->
                recognition = value
                status = buildString {
                    append("OCR tamamlandı · ${value.tokens.size} konumlu öğe · belge düzeni korundu")
                    if (value.enhancedForHandwriting) append(" · el yazısı iyileştirmesi")
                }
            }.onFailure { error ->
                recognition = null
                extraction = null
                status = "OCR başarısız: ${error.message ?: error.javaClass.simpleName}"
            }
        }
    }

    LaunchedEffect(mode, recognition, target?.exam?.id) {
        tableReview = null
        if (mode != OcrWorkspaceMode.ANSWER_KEY) {
            extraction = null
            editedAnswers = emptyMap()
            selectedBooklet = null
            return@LaunchedEffect
        }
        val currentRecognition = recognition
        val currentTarget = target
        if (currentRecognition == null || currentTarget == null) {
            extraction = null
            editedAnswers = emptyMap()
            selectedBooklet = null
            return@LaunchedEffect
        }
        // Printed tables with "12-B" cells (several booklets per page) get their own reader and review screen;
        // anything else goes through the geometry-based row reader below.
        val table = OcrAnswerTableParser.parse(
            recognition = currentRecognition,
            subjects = currentTarget.sections.toTableSubjects(),
            knownBooklets = currentTarget.bookletChoices
        )
        if (table != null) {
            val review = OcrTableReviewState(table.toDrafts(currentTarget.sections), table.warnings)
            tableReview = review
            extraction = null
            editedAnswers = emptyMap()
            selectedBooklet = null
            val total = currentTarget.sections.sumOf { it.questionIds.size } * review.drafts.size
            val read = review.drafts.sumOf { it.answeredCount(currentTarget.sections) }
            status = "${review.drafts.size} tablo okundu · $read/$total cevap · kontrol edip kaydedin"
            return@LaunchedEffect
        }
        val parsed = OcrAnswerKeyParser.parse(
            recognition = currentRecognition,
            sections = currentTarget.sections,
            knownBooklets = currentTarget.bookletChoices
        )
        extraction = parsed
        editedAnswers = parsed.answers
        selectedBooklet = parsed.detectedBooklet ?: currentTarget.bookletChoices.singleOrNull()
        status = "${parsed.answers.size}/${currentTarget.sections.sumOf { it.questionIds.size }} cevap konumlarından algılandı"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ProductTopBar(
            title = "Belge oku",
            onBack = onBack
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = OptikSpacing.page, end = OptikSpacing.page, bottom = OptikSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
        ) {
            item {
                ProductSettingsSection("Ne okunacak?") {
                    ProductSegmentedChoice(
                        options = listOf(OcrWorkspaceMode.DOCUMENT_LAYOUT to "Yazı ve tablo", OcrWorkspaceMode.ANSWER_KEY to "Cevap anahtarı"),
                        selected = mode,
                        onSelect = { mode = it }
                    )
                    ProductSegmentedChoice(
                        options = listOf(OcrWritingMode.PRINTED to "Basılı", OcrWritingMode.HANDWRITING to "El yazısı"),
                        selected = writingMode,
                        onSelect = { writingMode = it }
                    )
                }
            }

            if (mode == OcrWorkspaceMode.ANSWER_KEY) {
                item {
                    ProductSettingsSection(
                        title = "Hangi sınavın anahtarı?"
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            ProductSelectField("Sınav", selectedExam?.name ?: "Sınav seç") { examMenuOpen = true }
                            DropdownMenu(expanded = examMenuOpen, onDismissRequest = { examMenuOpen = false }) {
                                exams.forEach { exam ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(exam.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(exam.schoolName, fontSize = OptikTextSize.micro, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        },
                                        onClick = {
                                            selectedExamId = exam.id
                                            examMenuOpen = false
                                        }
                                    )
                                }
                            }
                        }
                        when {
                            exams.isEmpty() -> ProductNotice("Önce bir sınav oluştur.", tone = ProductBadgeTone.ORANGE)
                            selectedExam != null && target == null -> ProductNotice(
                                "Bu sınavın optik formu bulunamadı.",
                                tone = ProductBadgeTone.RED
                            )
                            target != null -> Text(
                                "${target.sections.size} ders, ${target.sections.sumOf { it.questionIds.size }} soru",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                val canRead = !busy && (mode == OcrWorkspaceMode.DOCUMENT_LAYOUT || target != null)
                ProductSettingsSection(
                    title = "Belge",
                    description = "Fotoğraf çek veya galeriden seç; sayfa kendiliğinden düzeltilir."
                ) {
                    OcrDocumentScannerButton(
                        enabled = canRead,
                        pageLimit = if (mode == OcrWorkspaceMode.ANSWER_KEY) 1 else 10,
                        onPagesReady = ::processPages,
                        onStatus = { status = it }
                    )
                    if (status.isNotBlank()) {
                        val failed = status.startsWith("OCR başarısız") || status.startsWith("Akıllı belge tarayıcı açılamadı")
                        ProductNotice(status, tone = if (failed) ProductBadgeTone.RED else ProductBadgeTone.NEUTRAL)
                    }
                }
            }

            recognition?.let { currentRecognition ->
                item {
                    ProductSettingsSection(
                        title = "Okunan belge",
                        description = "Yeşil çerçeveler okunan yerleri gösterir."
                    ) {
                        OcrLayoutPreview(currentRecognition)
                    }
                }
            }

            val parsed = extraction
            val currentTarget = target
            val review = tableReview
            if (mode == OcrWorkspaceMode.ANSWER_KEY && review != null && currentTarget != null) {
                ocrTableReviewItems(
                    state = review,
                    sections = currentTarget.sections,
                    bookletChoices = currentTarget.bookletChoices,
                    onSave = { drafts ->
                        runCatching {
                            val expected = currentTarget.sections.flatMap { it.questionIds }
                            drafts.forEach { draft ->
                                val variant = draft.booklet?.takeIf { currentTarget.bookletGridId != null && it.isNotBlank() }
                                StoredAnswerKey(
                                    answerKey = AnswerKey(
                                        currentTarget.template.id,
                                        currentTarget.template.version,
                                        expected.associateWith { draft.answers.getValue(it) }
                                    ),
                                    variantGridId = if (variant == null) null else currentTarget.bookletGridId,
                                    variantValue = variant,
                                    source = AnswerKeySource.CAMERA,
                                    examId = currentTarget.exam.id
                                ).also(keyRepository::save)
                            }
                            drafts
                        }.onSuccess { saved ->
                            val names = saved.mapNotNull { it.booklet }.joinToString(", ")
                            status = "${saved.size} cevap anahtarı sınava kaydedildi" + if (names.isNotEmpty()) " ($names)" else ""
                        }.onFailure { error ->
                            status = "Cevap anahtarı kaydedilemedi: ${error.message ?: error.javaClass.simpleName}"
                        }
                    }
                )
            } else if (mode == OcrWorkspaceMode.ANSWER_KEY && parsed != null && currentTarget != null) {
                if (parsed.warnings.isNotEmpty()) {
                    item {
                        ProductSettingsSection("Kontrol et") {
                            parsed.warnings.forEach { warning ->
                                ProductNotice(warning, tone = ProductBadgeTone.ORANGE)
                            }
                        }
                    }
                }

                if (currentTarget.bookletChoices.isNotEmpty()) {
                    item {
                        ProductSettingsSection("Kitapçık", "Görseldeki kitapçıkla aynı olsun.") {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                ProductSelectField("Kitapçık", selectedBooklet ?: "Seç") { bookletMenuOpen = true }
                                DropdownMenu(expanded = bookletMenuOpen, onDismissRequest = { bookletMenuOpen = false }) {
                                    currentTarget.bookletChoices.forEach { value ->
                                        DropdownMenuItem(
                                            text = { Text("Kitapçık $value") },
                                            onClick = {
                                                selectedBooklet = value
                                                bookletMenuOpen = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                currentTarget.sections.forEach { section ->
                    item(key = "ocr-${section.id}") {
                        OcrAnswerSection(section, editedAnswers) { questionId, choice ->
                            editedAnswers = editedAnswers.toMutableMap().apply { put(questionId, choice) }
                        }
                    }
                }

                item {
                    val expected = currentTarget.sections.flatMap { it.questionIds }
                    val sectionByQuestion = buildMap<String, ManualAnswerSection> {
                        currentTarget.sections.forEach { section ->
                            section.questionIds.forEach { questionId -> put(questionId, section) }
                        }
                    }
                    val missing = expected.count { questionId ->
                        val answer = editedAnswers[questionId]
                        answer == null || answer !in sectionByQuestion.getValue(questionId).allowedChoices
                    }
                    val bookletReady = currentTarget.bookletGridId == null || !selectedBooklet.isNullOrBlank()
                    ProductSettingsSection(
                        "Anahtarı kaydet",
                        if (missing == 0) "Bütün soruların cevabı var." else "$missing sorunun cevabı eksik."
                    ) {
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = missing == 0 && bookletReady,
                            onClick = {
                                runCatching {
                                    val variant = selectedBooklet?.takeIf(String::isNotBlank)
                                    StoredAnswerKey(
                                        answerKey = AnswerKey(
                                            currentTarget.template.id,
                                            currentTarget.template.version,
                                            expected.associateWith { editedAnswers.getValue(it) }
                                        ),
                                        variantGridId = if (variant == null) null else currentTarget.bookletGridId,
                                        variantValue = variant,
                                        source = AnswerKeySource.CAMERA,
                                        examId = currentTarget.exam.id
                                    ).also(keyRepository::save)
                                }.onSuccess {
                                    status = "${expected.size} soruluk cevap anahtarı sınava kaydedildi"
                                }.onFailure { error ->
                                    status = "Cevap anahtarı kaydedilemedi: ${error.message ?: error.javaClass.simpleName}"
                                }
                            },
                            shape = OptikShape.md
                        ) { Text("Cevap Anahtarına Kaydet") }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun OcrAnswerSection(
    section: ManualAnswerSection,
    answers: Map<String, String>,
    onAnswerChange: (String, String) -> Unit
) {
    ProductSettingsSection(section.label, "${section.questionIds.size} soru") {
        section.questionIds.forEachIndexed { index, questionId ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${index + 1}", modifier = Modifier.width(32.dp), style = numeralStyle(OptikTextSize.title))
                section.allowedChoices.sorted().forEach { choice ->
                    AnswerBubble(choice, selected = answers[questionId] == choice, onClick = { onAnswerChange(questionId, choice) })
                }
                Spacer(Modifier.weight(1f))
                if (answers[questionId] == null) {
                    Icon(Icons.Rounded.PriorityHigh, contentDescription = "Cevap yok", tint = OptikTheme.result.warning)
                }
            }
        }
    }
}

private fun loadOcrExamTarget(context: Context, exam: Exam): OcrExamTarget? = runCatching {
    val documentRepository = FileDesignerDocumentRepository(context.applicationContext)
    val savedDocuments = documentRepository.list()
    val starterDocuments = DesignerStarterTemplates.all()
    val resolved = requireNotNull(
        ActiveOmrTemplateResolver.resolve(
            selection = exam.templateSelection,
            savedDocuments = savedDocuments,
            starterDocuments = starterDocuments
        )
    ) { "Sınavın optik formu bulunamadı." }
    val document = if (exam.templateSelection.source == ActiveTemplateSource.DESIGNER_DOCUMENT) {
        savedDocuments.firstOrNull {
            it.id == exam.templateSelection.templateId && it.version == exam.templateSelection.templateVersion
        } ?: starterDocuments.firstOrNull {
            it.id == exam.templateSelection.templateId && it.version == exam.templateSelection.templateVersion
        }
    } else null
    val sections = ManualAnswerKeyBuilder.sections(document, resolved.template)
    val bindings = OmrRecognitionBindingsResolver.fromTemplate(resolved.template)
    val bookletGridId = bindings.bookletGridId
    val bookletChoices = bookletGridId
        ?.let { gridId -> resolved.template.markGrids.firstOrNull { it.id == gridId } }
        ?.columns
        ?.flatMap { column -> column.marks.map { it.id } }
        ?.distinct()
        .orEmpty()

    OcrExamTarget(exam, resolved.template, sections, bookletGridId, bookletChoices)
}.getOrNull()

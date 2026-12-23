package com.okulyonetim.optikokuyucu.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.okulyonetim.optikokuyucu.R
import com.okulyonetim.optikokuyucu.exam.ExamPaperLink
import com.okulyonetim.optikokuyucu.exam.ExamPaperMetadataEditor
import com.okulyonetim.optikokuyucu.exam.ExamPaperMetrics
import com.okulyonetim.optikokuyucu.exam.ExamPaperRemoval
import com.okulyonetim.optikokuyucu.exam.ExamPaperResolution
import com.okulyonetim.optikokuyucu.exam.ExamReportBuilder
import com.okulyonetim.optikokuyucu.exam.ExamScoringPolicyResolver
import com.okulyonetim.optikokuyucu.exam.ExamStorageCleaner
import com.okulyonetim.optikokuyucu.exam.FileExamRepository
import com.okulyonetim.optikokuyucu.exam.StudentResultPdfExporter
import com.okulyonetim.optikokuyucu.exam.StudentResultPresentationBuilder
import com.okulyonetim.optikokuyucu.exam.questionDisplayNumber
import com.okulyonetim.optikokuyucu.exam.questionLessonPrefix
import com.okulyonetim.optikokuyucu.omr.results.FileScanRecordRepository
import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswer
import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswerState
import com.okulyonetim.optikokuyucu.omr.scoring.OmrScorer
import com.okulyonetim.optikokuyucu.omr.scoring.QuestionEvaluation
import com.okulyonetim.optikokuyucu.omr.scoring.QuestionEvaluationState
import com.okulyonetim.optikokuyucu.omr.template.OmrRecognitionBindingsResolver
import com.okulyonetim.optikokuyucu.student.FileStudentRosterRepository
import com.okulyonetim.optikokuyucu.text.TurkishText
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import com.okulyonetim.optikokuyucu.ui.theme.OptikTheme

private enum class StudentPaperTab { CONTENT, IMAGE }


@Composable
fun StudentPaperDetailScreen(
    examId: String,
    scanRecordId: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val workspaceState = rememberExamWorkspace(examId)
    val workspace = workspaceState.workspace
    val record = workspace?.recordsById?.get(scanRecordId)
    val link = workspace?.exam?.paperForScan(scanRecordId)

    when {
        !workspaceState.loaded -> Column(modifier = Modifier.fillMaxSize()) {
            ProductTopBar(title = "Öğrenci Sonucu", leadingText = "×", onLeadingClick = onBack)
            ProductLoadingState("Kağıt açılıyor…")
        }
        workspace == null || record == null || link == null -> Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Öğrenci kağıdı bulunamadı.", color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = onBack) { Text("Sınava dön") }
        }
        else -> StudentPaperContent(workspace, scanRecordId, onBack)
    }
}

/** Works on the data loaded once above; typing in a field must not read the disk again. */
@Composable
private fun StudentPaperContent(workspace: ExamWorkspace, scanRecordId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val examId = workspace.exam.id
    val keys = workspace.keys
    val examRepository = remember(context) { FileExamRepository(appContext) }
    val scanRepository = remember(context) { FileScanRecordRepository(appContext) }
    val studentRepository = remember(context) { FileStudentRosterRepository(appContext) }

    var currentExam by remember(workspace) { mutableStateOf(workspace.exam) }
    var records by remember(workspace) { mutableStateOf(workspace.records) }
    var correctedQuestions by remember(scanRecordId) { mutableStateOf(scanRepository.manualAnswers(scanRecordId).keys) }
    val record = records.first { it.id == scanRecordId }
    val link = requireNotNull(currentExam.paperForScan(scanRecordId))

    val recognitionBindings = remember(record.id) { OmrRecognitionBindingsResolver.fromRecord(record) }
    val detectedStudentNumber = link.studentNumber.ifBlank {
        recognitionBindings.studentNumber(record).orEmpty()
    }
    val rosterStudent = remember(examId, scanRecordId, detectedStudentNumber) {
        studentRepository.findByNumber(detectedStudentNumber)
    }

    var tab by remember { mutableStateOf(StudentPaperTab.CONTENT) }
    var studentName by remember(examId, scanRecordId) {
        mutableStateOf(link.studentName.ifBlank { rosterStudent?.fullName.orEmpty() })
    }
    var className by remember(examId, scanRecordId) {
        mutableStateOf(
            link.className.ifBlank {
                rosterStudent?.className ?: recognitionBindings.classCode(record).orEmpty()
            }
        )
    }
    var studentNumber by remember(examId, scanRecordId) {
        mutableStateOf(rosterStudent?.studentNumber ?: detectedStudentNumber)
    }
    var bookletCode by remember(examId, scanRecordId) {
        mutableStateOf(link.bookletCode.ifBlank { recognitionBindings.booklet(record).orEmpty() })
    }
    var status by remember { mutableStateOf("") }
    var deleteDialogOpen by remember { mutableStateOf(false) }
    var conflictingPapers by remember { mutableStateOf<List<ExamPaperLink>>(emptyList()) }
    var lookedUpStudent by remember(examId, scanRecordId) { mutableStateOf(rosterStudent) }
    var onlyReview by remember(scanRecordId) { mutableStateOf(false) }
    var pendingStudentPdf by remember { mutableStateOf<ByteArray?>(null) }

    val studentPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(StudentResultPdfExporter.MIME_TYPE)
    ) { uri ->
        val bytes = pendingStudentPdf
        pendingStudentPdf = null
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openOutputStream(uri, "w").use { output ->
                requireNotNull(output) { "PDF çıktı akışı açılamadı." }
                output.write(bytes)
                output.flush()
            }
        }.onSuccess {
            status = "Öğrenci sonuç PDF'i kaydedildi."
        }.onFailure { error ->
            status = "PDF kaydedilemedi: ${error.message ?: error.javaClass.simpleName}"
        }
    }

    val displayLink = remember(link, bookletCode, studentName, className, studentNumber) {
        link.copy(
            studentName = studentName.trim(),
            className = className.trim(),
            studentNumber = studentNumber.trim(),
            bookletCode = bookletCode.trim()
        )
    }
    val matchingKey = remember(record, keys, displayLink.bookletCode, currentExam.id) {
        ExamPaperResolution.answerKey(currentExam.id, displayLink, record, keys)
    }
    val score = remember(
        record,
        matchingKey,
        currentExam.wrongAnswerPolicy,
        currentExam.scoringConfiguration
    ) {
        matchingKey?.let { stored ->
            runCatching {
                OmrScorer.score(
                    record = record,
                    answerKey = stored.answerKey,
                    policy = ExamScoringPolicyResolver.resolve(currentExam)
                )
            }.getOrNull()
        }
    }
    // Only booklet and class change scores and ranks; the whole exam is not rescored while a name is typed.
    val previewExam = remember(currentExam, link, displayLink.bookletCode, displayLink.className) {
        currentExam.withPaper(
            link.copy(bookletCode = displayLink.bookletCode, className = displayLink.className)
        )
    }
    val calculatedReport = remember(previewExam, keys, records) {
        ExamReportBuilder.build(
            exam = previewExam,
            records = records,
            answerKeys = keys,
            lessonNames = workspace.lessonNames
        )
    }
    val presentation = remember(calculatedReport, displayLink) {
        StudentResultPresentationBuilder.build(calculatedReport, scanRecordId)
            ?.copy(studentName = displayLink.studentName, studentNumber = displayLink.studentNumber)
    }
    val metrics = score?.let(ExamPaperMetrics::from)
    val evaluations = score?.evaluations?.associateBy { it.questionId }.orEmpty()
    val lessonPrefixes = remember(record) {
        record.answers.mapNotNull { questionLessonPrefix(it.questionId) }.distinct()
    }
    var selectedLesson by remember(record.id) { mutableStateOf(lessonPrefixes.firstOrNull()) }
    var lessonMenuOpen by remember { mutableStateOf(false) }
    val reviewAnswers = record.answers.filter {
        it.state == RecordedAnswerState.SUSPICIOUS || it.state == RecordedAnswerState.DOUBLE_MARK
    }
    val showOnlyReview = onlyReview && reviewAnswers.isNotEmpty()
    val visibleAnswers = if (showOnlyReview) reviewAnswers else record.answers.filter { answer ->
        selectedLesson == null || questionLessonPrefix(answer.questionId) == selectedLesson
    }
    val title = studentName.ifBlank {
        studentNumber.takeIf { it.isNotBlank() }?.let { "Öğrenci $it" } ?: "Öğrenci Sonucu"
    }

    fun reloadAnswers() {
        val updated = scanRepository.load(scanRecordId) ?: return
        records = records.map { if (it.id == scanRecordId) updated else it }
        correctedQuestions = scanRepository.manualAnswers(scanRecordId).keys
    }

    fun setManualAnswer(questionId: String, selectedChoice: String?) {
        runCatching {
            scanRepository.setManualAnswer(scanRecordId, questionId, selectedChoice)
        }.onSuccess {
            reloadAnswers()
            status = if (selectedChoice == null) {
                "${questionDisplayNumber(questionId)}. soru manuel olarak boş yapıldı."
            } else {
                "${questionDisplayNumber(questionId)}. soru manuel olarak $selectedChoice işaretlendi."
            }
        }.onFailure { error ->
            status = "Cevap düzeltilemedi: ${error.message ?: error.javaClass.simpleName}"
        }
    }

    fun restoreOriginalAnswer(questionId: String) {
        runCatching {
            scanRepository.clearManualAnswer(scanRecordId, questionId)
        }.onSuccess {
            reloadAnswers()
            status = "${questionDisplayNumber(questionId)}. soru taramadaki orijinal cevaba döndürüldü."
        }.onFailure { error ->
            status = "Orijinal cevaba dönülemedi: ${error.message ?: error.javaClass.simpleName}"
        }
    }

    /**
     * Runs on every typed digit. While 412 is being typed, student 4 and student 41 match first; if
     * the finished number is unknown, the name filled in for 41 must disappear again.
     */
    fun lookupStudent(number: String) {
        val student = studentRepository.findByNumber(number)
        val previous = lookedUpStudent
        lookedUpStudent = student
        if (student != null) {
            studentNumber = student.studentNumber
            studentName = student.fullName
            className = student.className
            status = "Öğrenci bulundu · ${student.fullName} · ${student.className}"
        } else if (previous != null && studentName == previous.fullName) {
            studentName = ""
            className = ""
            status = ""
        }
    }

    fun saveMetadata(replaced: List<ExamPaperLink> = emptyList()) {
        val replacedIds = replaced.map { it.scanRecordId }
        val conflicts = ExamPaperMetadataEditor
            .conflictingPapers(currentExam, scanRecordId, studentName, className, studentNumber)
            .filterNot { it.scanRecordId in replacedIds }
        if (conflicts.isNotEmpty()) {
            conflictingPapers = conflicts
            return
        }
        runCatching {
            examRepository.update(examId) { exam ->
                ExamPaperMetadataEditor.update(
                    exam = exam,
                    scanRecordId = scanRecordId,
                    studentName = studentName,
                    className = className,
                    studentNumber = studentNumber,
                    bookletCode = bookletCode,
                    replaceScanRecordIds = replacedIds
                )
            }.also { ExamStorageCleaner(appContext).deleteScans(replacedIds) }
        }.onSuccess { updated ->
            currentExam = updated
            records = records.filterNot { it.id in replacedIds }
            status = "Öğrenci bilgileri kaydedildi"
        }.onFailure { error ->
            status = "Kaydedilemedi: ${error.message ?: error.javaClass.simpleName}"
        }
    }

    fun createStudentPdf() {
        val currentPresentation = presentation ?: return
        runCatching {
            StudentResultPdfExporter.exportBytes(
                presentation = currentPresentation,
                typeface = ResourcesCompat.getFont(context, R.font.noto_sans)
            )
        }.onSuccess { bytes ->
            pendingStudentPdf = bytes
            studentPdfLauncher.launch(studentResultFileName(currentExam.name, studentName, studentNumber))
        }.onFailure { error ->
            status = "PDF hazırlanamadı: ${error.message ?: error.javaClass.simpleName}"
        }
    }

    fun deletePaper() {
        runCatching {
            examRepository.update(examId) { ExamPaperRemoval.unlink(it, scanRecordId) }
            ExamStorageCleaner(appContext).deleteScans(listOf(scanRecordId))
        }.onSuccess {
            deleteDialogOpen = false
            onBack()
        }.onFailure { error ->
            deleteDialogOpen = false
            status = "Silinemedi: ${error.message ?: error.javaClass.simpleName}"
        }
    }

    if (deleteDialogOpen) {
        AlertDialog(
            onDismissRequest = { deleteDialogOpen = false },
            title = { Text("Kağıt silinsin mi?") },
            text = {
                Text(
                    "Bu kağıt sınavdan kaldırılacak. Tarama başka bir sınava bağlı değilse " +
                        "ham OMR kaydı ve saklanan görüntü de cihazdan silinecek. Bu işlem geri alınamaz."
                )
            },
            confirmButton = {
                TextButton(onClick = ::deletePaper) {
                    Text("Sil", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteDialogOpen = false }) { Text("Vazgeç") }
            }
        )
    }

    conflictingPapers.firstOrNull()?.let { other ->
        val name = other.studentName.ifBlank { "Öğrenci" }
        AlertDialog(
            onDismissRequest = { conflictingPapers = emptyList() },
            title = { Text("Bu öğrencinin başka kağıdı var") },
            text = {
                Text(
                    "$name (${listOf(other.className, "No ${other.studentNumber}").filter(String::isNotBlank).joinToString(" · ")}) " +
                        "için bu sınavda zaten bir kağıt kayıtlı. Bir öğrencinin tek sonucu olabilir. Numaradan emin " +
                        "değilseniz vazgeçip iki kağıdın görüntüsüne bakın."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val replaced = conflictingPapers
                    conflictingPapers = emptyList()
                    saveMetadata(replaced)
                }) { Text("Diğer kağıdı sil, bunu kullan", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { conflictingPapers = emptyList() }) { Text("Vazgeç") }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ProductTopBar(
                title = title,
                leadingText = "×",
                onLeadingClick = onBack,
                actionText = "Kaydet",
                onActionClick = { saveMetadata() }
            )
        },
        bottomBar = { StudentResultSummaryBar(metrics) }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding).padding(top = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProductFilterPill(
                    label = "İçerik",
                    selected = tab == StudentPaperTab.CONTENT,
                    onClick = { tab = StudentPaperTab.CONTENT }
                )
                ProductFilterPill(
                    label = "Resim",
                    selected = tab == StudentPaperTab.IMAGE,
                    onClick = { tab = StudentPaperTab.IMAGE }
                )
            }

            if (tab == StudentPaperTab.CONTENT) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    item {
                        StudentResultHero(result = presentation, hasKey = matchingKey != null)
                    }
                    presentation?.takeIf { it.lessons.isNotEmpty() }?.let { result ->
                        item { StudentResultLessonDashboard(result) }
                    }
                    item {
                        MetadataEditor(
                            studentNumber = studentNumber,
                            className = className,
                            studentName = studentName,
                            bookletCode = bookletCode,
                            selectedLesson = selectedLesson,
                            lessonPrefixes = lessonPrefixes,
                            lessonName = workspace.lessonNames::nameOf,
                            lessonMenuOpen = lessonMenuOpen,
                            status = status,
                            pdfEnabled = presentation != null,
                            onNumberChanged = { value ->
                                studentNumber = value.filter(Char::isDigit)
                                lookupStudent(studentNumber)
                            },
                            onClassChanged = { className = it },
                            onNameChanged = { studentName = it },
                            onBookletChanged = { bookletCode = it.uppercase(TurkishText.LOCALE).take(2) },
                            onLessonMenuChanged = { lessonMenuOpen = it },
                            onLessonSelected = { selectedLesson = it; lessonMenuOpen = false; onlyReview = false },
                            onPdf = ::createStudentPdf,
                            onDelete = { deleteDialogOpen = true }
                        )
                    }
                    if (reviewAnswers.isNotEmpty()) {
                        item {
                            ReviewQuestionsCard(
                                count = reviewAnswers.size,
                                onlyReview = showOnlyReview,
                                onToggle = { onlyReview = !showOnlyReview }
                            )
                        }
                    }
                    if (visibleAnswers.isEmpty()) {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                shape = OptikShape.lg,
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Text("Bu ders için soru kaydı bulunamadı.", modifier = Modifier.padding(14.dp))
                            }
                        }
                    } else {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                                shape = OptikShape.md,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            ) {
                                Text(
                                    "Cevabı düzeltmek için şıkkın üzerine dokunun. Seçili şıkkın üzerine tekrar dokunursanız soru boş yapılır. Değişiklikler puan, net ve raporlara anında yansır.",
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontSize = OptikTextSize.micro,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                        items(visibleAnswers, key = { it.questionId }) { answer ->
                            QuestionAnswerRow(
                                answer = answer,
                                lessonName = questionLessonPrefix(answer.questionId)
                                    ?.takeIf { showOnlyReview && lessonPrefixes.size > 1 }
                                    ?.let(workspace.lessonNames::nameOf),
                                evaluation = evaluations[answer.questionId],
                                manuallyEdited = answer.questionId in correctedQuestions,
                                onChoiceClick = { choice ->
                                    setManualAnswer(
                                        answer.questionId,
                                        if (answer.selectedChoice == choice) null else choice
                                    )
                                },
                                onRestoreOriginal = { restoreOriginalAnswer(answer.questionId) }
                            )
                        }
                    }
                    item { Spacer(Modifier.height(14.dp)) }
                }
            } else {
                Column(modifier = Modifier.weight(1f)) {
                    StudentResultHero(result = presentation, hasKey = matchingKey != null)
                    Box(modifier = Modifier.weight(1f)) {
                        StudentPaperImagePanel(
                            scanRecordId = scanRecordId,
                            record = record,
                            evaluations = evaluations,
                            templateSelection = currentExam.templateSelection
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetadataEditor(
    studentNumber: String,
    className: String,
    studentName: String,
    bookletCode: String,
    selectedLesson: String?,
    lessonPrefixes: List<String>,
    lessonName: (String) -> String,
    lessonMenuOpen: Boolean,
    status: String,
    pdfEnabled: Boolean,
    onNumberChanged: (String) -> Unit,
    onClassChanged: (String) -> Unit,
    onNameChanged: (String) -> Unit,
    onBookletChanged: (String) -> Unit,
    onLessonMenuChanged: (Boolean) -> Unit,
    onLessonSelected: (String?) -> Unit,
    onPdf: () -> Unit,
    onDelete: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                modifier = Modifier.weight(1f),
                value = studentNumber,
                onValueChange = onNumberChanged,
                label = { Text("Numara") },
                singleLine = true,
                shape = OptikShape.md
            )
            OutlinedTextField(
                modifier = Modifier.weight(1f),
                value = className,
                onValueChange = onClassChanged,
                label = { Text("Sınıf") },
                singleLine = true,
                shape = OptikShape.md
            )
        }
        OutlinedTextField(
            modifier = Modifier.fillMaxWidth(),
            value = studentName,
            onValueChange = onNameChanged,
            label = { Text("Ad Soyad") },
            singleLine = true,
            shape = OptikShape.md
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(modifier = Modifier.weight(1f)) {
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onLessonMenuChanged(true) },
                    shape = OptikShape.md
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text("Ders", fontSize = OptikTextSize.micro, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(selectedLesson?.let(lessonName) ?: "Tümü", fontSize = OptikTextSize.micro)
                    }
                }
                DropdownMenu(
                    expanded = lessonMenuOpen,
                    onDismissRequest = { onLessonMenuChanged(false) }
                ) {
                    DropdownMenuItem(text = { Text("Tümü") }, onClick = { onLessonSelected(null) })
                    lessonPrefixes.forEach { prefix ->
                        DropdownMenuItem(
                            text = { Text(lessonName(prefix)) },
                            onClick = { onLessonSelected(prefix) }
                        )
                    }
                }
            }
            OutlinedTextField(
                modifier = Modifier.weight(1f),
                value = bookletCode,
                onValueChange = onBookletChanged,
                label = { Text("Kitapçık") },
                singleLine = true,
                shape = OptikShape.md
            )
        }
        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            enabled = pdfEnabled,
            onClick = onPdf,
            shape = OptikShape.md
        ) {
            Text("Öğrenci PDF Raporu")
        }
        if (status.isNotBlank()) {
            Text(
                status,
                fontSize = OptikTextSize.micro,
                color = if (
                    status.startsWith("Kaydedilemedi") ||
                    status.startsWith("Silinemedi") ||
                    status.startsWith("PDF hazırlanamadı") ||
                    status.startsWith("PDF kaydedilemedi") ||
                    status.startsWith("Cevap düzeltilemedi") ||
                    status.startsWith("Orijinal cevaba dönülemedi")
                ) MaterialTheme.colorScheme.error else OptikTheme.result.correct
            )
        }
        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = onDelete,
            shape = OptikShape.md
        ) {
            Text("Kağıdı Sınavdan Sil", color = MaterialTheme.colorScheme.error)
        }
    }
}

/** Takes the teacher straight to the marks the camera could not decide. */
@Composable
private fun ReviewQuestionsCard(count: Int, onlyReview: Boolean, onToggle: () -> Unit) {
    val warning = OptikTheme.status.warning
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).clickable(onClick = onToggle),
        shape = OptikShape.md,
        color = warning.container,
        contentColor = warning.content
    ) {
        Text(
            if (onlyReview) "Kontrol gereken $count soru gösteriliyor · tümünü göster"
            else "! $count soru kontrol gerektiriyor · yalnız bunları göster",
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            fontSize = OptikTextSize.small,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun QuestionAnswerRow(
    answer: RecordedAnswer,
    lessonName: String?,
    evaluation: QuestionEvaluation?,
    manuallyEdited: Boolean,
    onChoiceClick: (String) -> Unit,
    onRestoreOriginal: () -> Unit
) {
    val choices = answer.choiceScores.keys.toList().ifEmpty {
        listOfNotNull(answer.selectedChoice, evaluation?.expectedChoice).distinct()
    }
    val stateColor = when (evaluation?.state) {
        QuestionEvaluationState.CORRECT -> OptikTheme.result.correct
        QuestionEvaluationState.WRONG -> OptikTheme.result.wrong
        QuestionEvaluationState.BLANK -> MaterialTheme.colorScheme.onSurfaceVariant
        QuestionEvaluationState.DOUBLE_MARK,
        QuestionEvaluationState.SUSPICIOUS -> OptikTheme.result.warning
        QuestionEvaluationState.NO_KEY,
        null -> when (answer.state) {
            RecordedAnswerState.MARKED -> MaterialTheme.colorScheme.primary
            RecordedAnswerState.BLANK -> MaterialTheme.colorScheme.onSurfaceVariant
            RecordedAnswerState.DOUBLE_MARK,
            RecordedAnswerState.SUSPICIOUS -> OptikTheme.result.warning
        }
    }

    if (lessonName != null) {
        Text(
            lessonName,
            modifier = Modifier.padding(start = 18.dp, top = 8.dp),
            fontSize = OptikTextSize.small,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            modifier = Modifier.size(width = 36.dp, height = 40.dp),
            text = "${questionDisplayNumber(answer.questionId)})",
            color = stateColor,
            fontWeight = FontWeight.Bold,
            fontSize = OptikTextSize.title,
            textAlign = TextAlign.Center
        )
        choices.forEach { choice ->
            ChoiceBubble(
                choice = choice,
                selected = answer.selectedChoice == choice,
                expected = evaluation?.expectedChoice?.split('|')?.contains(choice) == true,
                evaluationState = evaluation?.state,
                onClick = { onChoiceClick(choice) }
            )
        }
        Spacer(Modifier.weight(1f))
        if (manuallyEdited) {
            TextButton(
                onClick = onRestoreOriginal,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) {
                Text(
                    "Orijinale dön",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = OptikTextSize.micro,
                    fontWeight = FontWeight.SemiBold
                )
            }
        } else {
            Text(
                questionStateLabel(answer, evaluation),
                style = MaterialTheme.typography.labelSmall,
                color = stateColor
            )
        }
    }
}

@Composable
private fun ChoiceBubble(
    choice: String,
    selected: Boolean,
    expected: Boolean,
    evaluationState: QuestionEvaluationState?,
    onClick: () -> Unit
) {
    val background = when {
        selected && evaluationState == QuestionEvaluationState.CORRECT -> OptikTheme.result.correct
        selected && evaluationState == QuestionEvaluationState.WRONG -> OptikTheme.result.wrong
        selected && evaluationState == QuestionEvaluationState.SUSPICIOUS -> OptikTheme.result.warning
        selected && evaluationState == null -> MaterialTheme.colorScheme.primaryContainer
        else -> Color.Transparent
    }
    val borderColor = when {
        expected && !(selected && evaluationState == QuestionEvaluationState.CORRECT) -> OptikTheme.result.correct
        selected && evaluationState == QuestionEvaluationState.WRONG -> OptikTheme.result.wrong
        else -> MaterialTheme.colorScheme.outline
    }
    val textColor = when {
        selected && (evaluationState == QuestionEvaluationState.CORRECT ||
            evaluationState == QuestionEvaluationState.WRONG ||
            evaluationState == QuestionEvaluationState.SUSPICIOUS) -> OptikTheme.result.onFill
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        modifier = Modifier.size(40.dp).clickable(onClick = onClick),
        shape = CircleShape,
        color = background,
        border = BorderStroke(if (expected) 2.dp else 1.dp, borderColor)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(choice, color = textColor, fontSize = OptikTextSize.bodyLarge)
        }
    }
}

@Composable
private fun StudentResultSummaryBar(metrics: ExamPaperMetrics?) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("D ${metrics?.correct ?: 0}", color = OptikTheme.result.correct, fontSize = OptikTextSize.body, fontWeight = FontWeight.SemiBold)
            Text("Y ${metrics?.wrong ?: 0}", color = OptikTheme.result.wrong, fontSize = OptikTextSize.body, fontWeight = FontWeight.SemiBold)
            Text("B ${metrics?.blank ?: 0}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = OptikTextSize.body)
            Text(
                "N ${metrics?.let { formatNet(it.net) } ?: "—"}",
                color = OptikTheme.result.correct,
                fontWeight = FontWeight.Bold,
                fontSize = OptikTextSize.body
            )
        }
    }
}

private fun questionStateLabel(answer: RecordedAnswer, evaluation: QuestionEvaluation?): String =
    if (evaluation?.doubleMarked == true) "Çift işaret" else when (evaluation?.state) {
        QuestionEvaluationState.CORRECT -> "Doğru"
        QuestionEvaluationState.WRONG -> "Yanlış"
        QuestionEvaluationState.BLANK -> "Boş"
        QuestionEvaluationState.DOUBLE_MARK -> "Çift"
        QuestionEvaluationState.SUSPICIOUS -> "Şüpheli"
        QuestionEvaluationState.NO_KEY -> "Anahtar yok"
        null -> when (answer.state) {
            RecordedAnswerState.MARKED -> "İşaretli"
            RecordedAnswerState.BLANK -> "Boş"
            RecordedAnswerState.DOUBLE_MARK -> "Çift"
            RecordedAnswerState.SUSPICIOUS -> "Şüpheli"
        }
    }

private fun studentResultFileName(examName: String, studentName: String, studentNumber: String): String {
    fun safe(value: String): String = value.trim()
        .replace(Regex("[^\\p{L}\\p{N}]+"), "-")
        .trim('-')
        .take(38)
    val exam = safe(examName).ifBlank { "sinav" }
    val student = safe(studentName).ifBlank { safe(studentNumber).ifBlank { "ogrenci" } }
    return "$exam-$student-sonuc.pdf"
}

private fun formatNet(value: Double): String = String.format(TurkishText.LOCALE, "%.2f", value)

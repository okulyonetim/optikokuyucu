package com.okulyonetim.optikokuyucu.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import com.okulyonetim.optikokuyucu.R
import com.okulyonetim.optikokuyucu.exam.Exam
import com.okulyonetim.optikokuyucu.exam.ExamPaperDeduplication
import com.okulyonetim.optikokuyucu.exam.ExamPaperLink
import com.okulyonetim.optikokuyucu.exam.ExamPaperMetadataEditor
import com.okulyonetim.optikokuyucu.exam.ExamPaperMetrics
import com.okulyonetim.optikokuyucu.exam.ExamPaperRemoval
import com.okulyonetim.optikokuyucu.exam.ExamPaperResolution
import com.okulyonetim.optikokuyucu.exam.ExamParticipant
import com.okulyonetim.optikokuyucu.exam.ExamReportBuilder
import com.okulyonetim.optikokuyucu.exam.ExamScoringInference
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
import com.okulyonetim.optikokuyucu.omr.template.TemplateRect
import com.okulyonetim.optikokuyucu.student.FileStudentRosterRepository
import com.okulyonetim.optikokuyucu.student.StudentNumber
import com.okulyonetim.optikokuyucu.text.TurkishText
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import com.okulyonetim.optikokuyucu.ui.theme.OptikTheme

private enum class StudentPaperTab { RESULT, ANSWERS, INFO, IMAGE }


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
            ProductTopBar(
                title = "Öğrenci Sonucu",
                onBack = onBack,
                closes = true
            )
            ProductLoadingState("Kağıt açılıyor…")
        }
        workspace == null || record == null || link == null -> Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Öğrenci kağıdı bulunamadı.", color = MaterialTheme.colorScheme.error)
            ProductSecondaryButton(onClick = onBack) { Text("Sınava dön") }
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

    // Numarası okunamayan kağıtta ilk iş öğrenciyi bulmaktır.
    val sheet = rememberSheetPicture(scanRecordId, currentExam.templateSelection)
    var tab by rememberSaveable(scanRecordId) {
        mutableStateOf(if (detectedStudentNumber.isBlank()) StudentPaperTab.INFO else StudentPaperTab.RESULT)
    }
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
    val feedback = LocalAppFeedback.current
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
            feedback.success("Öğrenci sonuç PDF'i kaydedildi.")
        }.onFailure { error ->
            feedback.error("PDF kaydedilemedi: ${error.message ?: error.javaClass.simpleName}")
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
        keys,
        currentExam.wrongAnswerPolicy,
        currentExam.scoringConfiguration
    ) {
        // The same scoring as in the report, which may count the exam as LGS.
        val scoredExam = ExamScoringInference.resolve(currentExam, listOf(record), workspace.lessonNames, keys)
        matchingKey?.let { stored ->
            runCatching {
                OmrScorer.score(
                    record = record,
                    answerKey = stored.answerKey,
                    policy = ExamScoringPolicyResolver.resolve(scoredExam)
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
    // Rows of the form that this exam did not use are no questions of the student.
    val askedAnswers = remember(record, matchingKey) {
        val notAsked = matchingKey?.answerKey?.questionsNotAsked(record.answers.map { it.questionId }).orEmpty()
        record.answers.filter { it.questionId !in notAsked }
    }
    val lessonPrefixes = remember(askedAnswers) {
        askedAnswers.mapNotNull { questionLessonPrefix(it.questionId) }.distinct()
    }
    var selectedLesson by remember(record.id) { mutableStateOf(lessonPrefixes.firstOrNull()) }
    val reviewAnswers = askedAnswers.filter {
        it.state == RecordedAnswerState.SUSPICIOUS || it.state == RecordedAnswerState.DOUBLE_MARK
    }
    val showOnlyReview = onlyReview && reviewAnswers.isNotEmpty()
    val visibleAnswers = if (showOnlyReview) reviewAnswers else askedAnswers.filter { answer ->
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
        }.onFailure { error ->
            feedback.error("Cevap düzeltilemedi: ${error.message ?: error.javaClass.simpleName}")
        }
    }

    fun restoreOriginalAnswer(questionId: String) {
        runCatching {
            scanRepository.clearManualAnswer(scanRecordId, questionId)
        }.onSuccess {
            reloadAnswers()
        }.onFailure { error ->
            feedback.error("Orijinal cevaba dönülemedi: ${error.message ?: error.javaClass.simpleName}")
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
        } else if (previous != null && studentName == previous.fullName) {
            studentName = ""
            className = ""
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
            feedback.success("Öğrenci bilgileri kaydedildi")
        }.onFailure { error ->
            feedback.error("Kaydedilemedi: ${error.message ?: error.javaClass.simpleName}")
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
            feedback.error("PDF hazırlanamadı: ${error.message ?: error.javaClass.simpleName}")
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
            feedback.error("Silinemedi: ${error.message ?: error.javaClass.simpleName}")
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

    val marks = askedAnswers.map { bubbleMark(it, evaluations[it.questionId]) }
    val marksByLesson = askedAnswers.groupBy({ calculatedReport.lessonIdOf(it.questionId) }, { bubbleMark(it, evaluations[it.questionId]) })

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ProductTopBar(
                title = title,
                subtitle = listOf(className, currentExam.name).filter(String::isNotBlank).joinToString(", "),
                onBack = onBack,
                actions = {
                    ProductBarAction(
                        Icons.Outlined.PictureAsPdf, "Öğrenci PDF raporu", enabled = presentation != null, onClick = ::createStudentPdf
                    )
                    ProductBarAction(Icons.Rounded.DeleteOutline, "Kağıdı sınavdan sil", onClick = { deleteDialogOpen = true })
                }
            )
        },
        bottomBar = { if (tab == StudentPaperTab.ANSWERS) StudentResultSummaryBar(metrics) }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            ProductTabs(
                items = listOf(
                    ProductTabItem(StudentPaperTab.RESULT, "Sonuç"),
                    ProductTabItem(StudentPaperTab.ANSWERS, "Cevaplar", reviewAnswers.size.takeIf { it > 0 }?.toString()),
                    ProductTabItem(StudentPaperTab.INFO, "Bilgiler", "!".takeIf { studentNumber.isBlank() }),
                    ProductTabItem(StudentPaperTab.IMAGE, "Kağıt")
                ),
                selected = tab,
                onSelect = { tab = it }
            )
            when (tab) {
                StudentPaperTab.RESULT -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(OptikSpacing.page),
                    verticalArrangement = Arrangement.spacedBy(OptikSpacing.lg)
                ) {
                    item { StudentResultHero(result = presentation, hasKey = matchingKey != null, marks = marks) }
                    if (reviewAnswers.isNotEmpty()) {
                        item {
                            ProductNotice(
                                "${reviewAnswers.size} soruda işaret net okunamadı.",
                                tone = ProductBadgeTone.ORANGE,
                                action = {
                                    TextButton(onClick = {
                                        onlyReview = true
                                        tab = StudentPaperTab.ANSWERS
                                    }) { Text("Göster", color = OptikTheme.status.warning.content) }
                                }
                            )
                        }
                    }
                    presentation?.let { result ->
                        item { StudentResultLessonDashboard(result, marksOf = { marksByLesson[it].orEmpty() }) }
                    }
                }

                StudentPaperTab.ANSWERS -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = OptikSpacing.lg, bottom = OptikSpacing.xl),
                    verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)
                ) {
                    item {
                        Column(
                            modifier = Modifier.padding(bottom = OptikSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
                        ) {
                            if (lessonPrefixes.size > 1 || reviewAnswers.isNotEmpty()) {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = OptikSpacing.page),
                                    horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
                                ) {
                                    if (reviewAnswers.isNotEmpty()) {
                                        item {
                                            ProductFilterPill("Kontrol", reviewAnswers.size, showOnlyReview) { onlyReview = true }
                                        }
                                    }
                                    item {
                                        ProductFilterPill("Tümü", askedAnswers.size, !showOnlyReview && selectedLesson == null) {
                                            onlyReview = false
                                            selectedLesson = null
                                        }
                                    }
                                    if (lessonPrefixes.size > 1) {
                                        items(lessonPrefixes, key = { it }) { prefix ->
                                            ProductFilterPill(
                                                workspace.lessonNames.nameOf(prefix),
                                                selected = !showOnlyReview && selectedLesson == prefix
                                            ) {
                                                onlyReview = false
                                                selectedLesson = prefix
                                            }
                                        }
                                    }
                                }
                            }
                            Text(
                                "Düzeltmek için doğru şıkka dokun. Seçili şıkka yeniden dokunursan soru boş kalır.",
                                modifier = Modifier.padding(horizontal = 20.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (visibleAnswers.isEmpty()) {
                        item { ProductEmptyState("Soru bulunamadı", "Bu derse ait okunmuş soru yok.") }
                    }
                    itemsIndexed(visibleAnswers, key = { _, answer -> answer.questionId }) { index, answer ->
                        QuestionAnswerRow(
                            answer = answer,
                            shape = OptikShape.segment(index, visibleAnswers.size),
                            lessonName = questionLessonPrefix(answer.questionId)
                                ?.takeIf { lessonPrefixes.size > 1 && (showOnlyReview || selectedLesson == null) }
                                ?.let(workspace.lessonNames::nameOf),
                            evaluation = evaluations[answer.questionId],
                            manuallyEdited = answer.questionId in correctedQuestions,
                            cutout = sheet?.takeIf { bubbleMark(answer, evaluations[answer.questionId]) == BubbleMark.REVIEW }
                                ?.let { it.template?.questionArea(answer.questionId)?.let { area -> it to area } },
                            onChoiceClick = { choice ->
                                setManualAnswer(answer.questionId, if (answer.selectedChoice == choice) null else choice)
                            },
                            onRestoreOriginal = { restoreOriginalAnswer(answer.questionId) }
                        )
                    }
                }

                StudentPaperTab.INFO -> StudentInfoForm(
                    studentNumber = studentNumber,
                    className = className,
                    studentName = studentName,
                    bookletCode = bookletCode,
                    known = lookedUpStudent != null,
                    sheet = sheet,
                    unreadableGrid = when {
                        lookedUpStudent == null && link.studentName.isBlank() -> recognitionBindings.studentNumberGridId
                        bookletCode.isBlank() -> recognitionBindings.bookletGridId
                        else -> null
                    },
                    // Her öğrencinin kağıdı varsa bu kağıt başkasınındır; liste boş kalır.
                    candidates = if (lookedUpStudent == null && link.studentName.isBlank()) unreadStudents(currentExam, studentNumber, studentName) else emptyList(),
                    onCandidate = { participant ->
                        studentNumber = participant.studentNumber
                        studentName = participant.studentName
                        className = participant.className
                        lookedUpStudent = studentRepository.findByNumber(participant.studentNumber)
                        saveMetadata()
                    },
                    onNumberChanged = { value ->
                        studentNumber = value.filter(Char::isDigit)
                        lookupStudent(studentNumber)
                    },
                    onClassChanged = { className = it },
                    onNameChanged = { studentName = it },
                    onBookletChanged = { bookletCode = it.uppercase(TurkishText.LOCALE).take(2) },
                    onSave = { saveMetadata() }
                )

                StudentPaperTab.IMAGE -> StudentPaperImagePanel(sheet, record, evaluations)
            }
        }
    }
}

@Composable
private fun StudentInfoForm(
    studentNumber: String,
    className: String,
    studentName: String,
    bookletCode: String,
    known: Boolean,
    sheet: SheetPicture?,
    /** Okunamayan alan; kağıttaki hâli formun üstünde gösterilir. */
    unreadableGrid: String?,
    candidates: List<ExamParticipant>,
    onCandidate: (ExamParticipant) -> Unit,
    onNumberChanged: (String) -> Unit,
    onClassChanged: (String) -> Unit,
    onNameChanged: (String) -> Unit,
    onBookletChanged: (String) -> Unit,
    onSave: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(OptikSpacing.page),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
    ) {
        val picture = sheet?.image
        val area = unreadableGrid?.let { sheet?.template?.gridArea(it) }
        if (picture != null && area != null) {
            ProductPanel(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(OptikSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(OptikSpacing.md),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Kağıtta böyle işaretlenmiş", modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleSmall)
                    val wide = area.width > area.height * 1.6
                    SheetCutout(
                        picture, requireNotNull(sheet.template), area, "Kağıtta okunamayan alan",
                        if (wide) Modifier.height(72.dp) else Modifier.height(210.dp)
                    )
                }
            }
        }
        ProductTextField(
            modifier = Modifier.fillMaxWidth(),
            value = studentNumber,
            onValueChange = onNumberChanged,
            label = { Text("Öğrenci numarası") },
            supportingText = {
                Text(
                    when {
                        known -> "Öğrenci listende kayıtlı."
                        studentNumber.isBlank() -> "Numarayı yaz; ad ve sınıf listeden gelir."
                        else -> "Bu numara öğrenci listesinde yok."
                    }
                )
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true
        )
        ProductTextField(
            modifier = Modifier.fillMaxWidth(),
            value = studentName,
            onValueChange = onNameChanged,
            label = { Text("Ad soyad") },
            singleLine = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md)) {
            ProductTextField(
                modifier = Modifier.weight(1f),
                value = className,
                onValueChange = onClassChanged,
                label = { Text("Sınıf") },
                singleLine = true
            )
            ProductTextField(
                modifier = Modifier.weight(1f),
                value = bookletCode,
                onValueChange = onBookletChanged,
                label = { Text("Kitapçık") },
                singleLine = true
            )
        }
        ProductPrimaryButton("Kaydet", onSave, Modifier.fillMaxWidth())
        if (candidates.isNotEmpty()) {
            ProductSectionTitle("Kağıdı okunmayan öğrenciler", supporting = "Dokununca bu kağıt o öğrenciye kaydedilir.")
            Column(verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)) {
                candidates.forEachIndexed { index, participant ->
                    ProductListRow(
                        title = participant.studentName,
                        supporting = "${participant.className}  ${participant.studentNumber}",
                        shape = OptikShape.segment(index, candidates.size),
                        onClick = { onCandidate(participant) }
                    )
                }
            }
        }
    }
}

/** Sınavda kağıdı olmayan öğrenciler; yazılmaya başlanan numara veya ad listeyi daraltır. */
private fun unreadStudents(exam: Exam, number: String, name: String): List<ExamParticipant> {
    val left = ExamPaperDeduplication.participantsWithoutPaper(exam)
    val typed = StudentNumber.normalize(number)
    val narrowed = left.filter {
        (typed.isBlank() || it.studentNumber.startsWith(typed)) && (name.isBlank() || TurkishText.matches(it.studentName, name))
    }
    return narrowed.ifEmpty { left }.take(MAX_CANDIDATES)
}

private val CUTOUT_HEIGHT = 40.dp
private const val MAX_CANDIDATES = 30

@Composable
private fun QuestionAnswerRow(
    answer: RecordedAnswer,
    shape: Shape,
    lessonName: String?,
    evaluation: QuestionEvaluation?,
    manuallyEdited: Boolean,
    /** Kağıttan kesilen satır; yalnız kontrol isteyen sorularda gösterilir. */
    cutout: Pair<SheetPicture, TemplateRect>?,
    onChoiceClick: (String) -> Unit,
    onRestoreOriginal: () -> Unit
) {
    val choices = answer.choiceScores.keys.toList().ifEmpty {
        listOfNotNull(answer.selectedChoice, evaluation?.expectedChoice).distinct()
    }
    val mark = bubbleMark(answer, evaluation)
    ProductPanel(modifier = Modifier.fillMaxWidth().padding(horizontal = OptikSpacing.page), shape = shape) {
        Column(modifier = Modifier.padding(start = 14.dp, end = OptikSpacing.sm, top = 6.dp, bottom = 6.dp)) {
            if (lessonName != null) {
                Text(
                    lessonName,
                    modifier = Modifier.padding(top = OptikSpacing.xs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            cutout?.let { (sheet, area) ->
                val picture = sheet.image ?: return@let
                val template = sheet.template ?: return@let
                SheetCutout(
                    picture, template, area, "Öğrencinin kağıttaki işareti",
                    Modifier.padding(top = OptikSpacing.sm).height(CUTOUT_HEIGHT)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    modifier = Modifier.width(32.dp),
                    text = questionDisplayNumber(answer.questionId),
                    style = numeralStyle(OptikTextSize.title)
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
                QuestionStateIcon(mark, questionStateLabel(answer, evaluation))
                if (manuallyEdited) {
                    IconButton(onClick = onRestoreOriginal, modifier = Modifier.size(40.dp)) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Undo,
                            contentDescription = "Kağıttan okunan cevaba dön",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                } else {
                    Spacer(Modifier.width(6.dp))
                }
            }
        }
    }
}

@Composable
private fun QuestionStateIcon(mark: BubbleMark, label: String) {
    val icon = when (mark) {
        BubbleMark.CORRECT -> Icons.Rounded.Check
        BubbleMark.WRONG -> Icons.Rounded.Close
        BubbleMark.REVIEW -> Icons.Rounded.PriorityHigh
        BubbleMark.EMPTY, BubbleMark.READ -> null
    }
    if (icon == null) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    } else {
        Icon(
            icon,
            contentDescription = label,
            modifier = Modifier.size(22.dp),
            tint = when (mark) {
                BubbleMark.CORRECT -> OptikTheme.result.correct
                BubbleMark.WRONG -> OptikTheme.result.wrong
                else -> OptikTheme.result.warning
            }
        )
    }
}

/** Formdaki şık baloncuğu: seçilen dolu, doğru şık kalın halkalı. */
@Composable
private fun ChoiceBubble(
    choice: String,
    selected: Boolean,
    expected: Boolean,
    evaluationState: QuestionEvaluationState?,
    onClick: () -> Unit
) {
    val result = OptikTheme.result
    val scheme = MaterialTheme.colorScheme
    val fill = when (evaluationState) {
        QuestionEvaluationState.CORRECT -> result.correct
        QuestionEvaluationState.WRONG -> result.wrong
        QuestionEvaluationState.SUSPICIOUS -> result.warning
        else -> scheme.primary
    }
    val onFill = when (evaluationState) {
        QuestionEvaluationState.CORRECT,
        QuestionEvaluationState.WRONG,
        QuestionEvaluationState.SUSPICIOUS -> result.onFill
        else -> scheme.onPrimary
    }
    AnswerBubble(
        choice = choice,
        selected = selected,
        onClick = onClick,
        modifier = Modifier.semantics { if (expected) stateDescription = "doğru şık" },
        fill = fill,
        onFill = onFill,
        ring = if (expected) result.correct else null
    )
}

/** Cevap düzeltilirken değişen toplamlar. */
@Composable
private fun StudentResultSummaryBar(metrics: ExamPaperMetrics?) {
    Surface(modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface) {
        Row(
            modifier = Modifier.navigationBarsPadding().fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(OptikSpacing.lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val counts = MaterialTheme.typography.titleSmall
            Text("${metrics?.correct ?: 0} doğru", color = OptikTheme.result.correct, style = counts)
            Text("${metrics?.wrong ?: 0} yanlış", color = OptikTheme.result.wrong, style = counts)
            Text("${metrics?.blank ?: 0} boş", color = MaterialTheme.colorScheme.onSurfaceVariant, style = counts)
            Text(
                "${metrics?.let { formatNet(it.net) } ?: "–"} net",
                modifier = Modifier.weight(1f),
                style = numeralStyle(OptikTextSize.title),
                textAlign = TextAlign.End,
                maxLines = 1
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

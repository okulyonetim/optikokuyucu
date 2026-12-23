package com.okulyonetim.optikokuyucu.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PersonAddAlt1
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.okulyonetim.optikokuyucu.R
import com.okulyonetim.optikokuyucu.exam.ConfiguredExamReport
import com.okulyonetim.optikokuyucu.exam.ConfiguredExamReportExporter
import com.okulyonetim.optikokuyucu.exam.Exam
import com.okulyonetim.optikokuyucu.exam.ExamPaperLink
import com.okulyonetim.optikokuyucu.exam.ExamReport
import com.okulyonetim.optikokuyucu.exam.ExamReportRow
import com.okulyonetim.optikokuyucu.exam.FileExamRepository
import com.okulyonetim.optikokuyucu.exam.ReportColumn
import com.okulyonetim.optikokuyucu.exam.ReportPageOrientation
import com.okulyonetim.optikokuyucu.exam.StudentProgress
import com.okulyonetim.optikokuyucu.student.EschoolPdfImportPreview
import com.okulyonetim.optikokuyucu.student.EschoolPdfImporter
import com.okulyonetim.optikokuyucu.student.FileStudentClassRepository
import com.okulyonetim.optikokuyucu.student.FileStudentRosterRepository
import com.okulyonetim.optikokuyucu.student.StudentClassEntry
import com.okulyonetim.optikokuyucu.student.StudentGender
import com.okulyonetim.optikokuyucu.student.StudentNumber
import com.okulyonetim.optikokuyucu.student.StudentRosterEntry
import com.okulyonetim.optikokuyucu.student.StudentSchoolIdentity
import com.okulyonetim.optikokuyucu.text.TurkishText
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class StudentRosterOverview(
    val key: String,
    val roster: StudentRosterEntry?,
    val name: String,
    val number: String,
    val className: String,
    val schoolName: String,
    val guardianName: String,
    val guardianPhone: String,
    val scanCount: Int,
    val latestExamId: String?,
    val latestScanRecordId: String?
)

private data class StudentExamResult(
    val exam: Exam,
    val report: ExamReport,
    val row: ExamReportRow
)

private fun matchesRosterStudent(
    entry: StudentRosterEntry,
    link: ExamPaperLink,
    rosterCountByNumber: Map<String, Int>
): Boolean {
    val number = StudentNumber.normalize(link.studentNumber)
    if (number != entry.studentNumber) return false
    val linkedGrade = StudentSchoolIdentity.gradeLevelFromClassName(link.className)
    return when {
        linkedGrade != null -> StudentSchoolIdentity.sameInstitution(entry.gradeLevel, linkedGrade)
        rosterCountByNumber[entry.studentNumber] == 1 -> true
        else -> false
    }
}

private fun buildStudentRosterOverviews(
    roster: List<StudentRosterEntry>,
    exams: List<Exam>
): List<StudentRosterOverview> {
    val linkedPapers = exams.flatMap { exam -> exam.papers.map { exam.id to it } }
    val rosterCountByNumber = roster.groupingBy { it.studentNumber }.eachCount()
    val consumedScanIds = mutableSetOf<String>()
    val overviews = mutableListOf<StudentRosterOverview>()

    roster.forEach { entry ->
        val matches = linkedPapers.filter { (_, link) ->
            matchesRosterStudent(entry, link, rosterCountByNumber)
        }
        matches.forEach { consumedScanIds += it.second.scanRecordId }
        val latest = matches.maxByOrNull { it.second.linkedAtEpochMs }
        overviews += StudentRosterOverview(
            key = "roster:${entry.identityKey}",
            roster = entry,
            name = entry.fullName,
            number = entry.studentNumber,
            className = entry.className,
            schoolName = entry.schoolName,
            guardianName = entry.guardianName,
            guardianPhone = entry.guardianPhone,
            scanCount = matches.size,
            latestExamId = latest?.first,
            latestScanRecordId = latest?.second?.scanRecordId
        )
    }

    linkedPapers
        .filterNot { it.second.scanRecordId in consumedScanIds }
        .groupBy { (_, link) ->
            val number = StudentNumber.normalize(link.studentNumber)
            val grade = StudentSchoolIdentity.gradeLevelFromClassName(link.className)
            when {
                number.isNotBlank() && grade != null ->
                    "identity:${StudentSchoolIdentity.identityKey(number, grade)}"
                number.isNotBlank() -> "number:$number"
                link.studentName.isNotBlank() -> "name:${TurkishText.searchKey(link.studentName)}|${TurkishText.searchKey(link.className)}"
                else -> "scan:${link.scanRecordId}"
            }
        }
        .forEach { (key, papers) ->
            val latest = papers.maxByOrNull { it.second.linkedAtEpochMs } ?: return@forEach
            val link = latest.second
            val grade = StudentSchoolIdentity.gradeLevelFromClassName(link.className)
            overviews += StudentRosterOverview(
                key = "orphan:$key",
                roster = null,
                name = link.studentName.trim(),
                number = StudentNumber.normalize(link.studentNumber),
                className = link.className.trim(),
                schoolName = grade?.let(StudentSchoolIdentity::schoolNameForGrade).orEmpty(),
                guardianName = "",
                guardianPhone = "",
                scanCount = papers.size,
                latestExamId = latest.first,
                latestScanRecordId = link.scanRecordId
            )
        }

    return overviews.sortedWith(
        compareBy<StudentRosterOverview> { it.className.isBlank() }
            .thenBy(TurkishText.CLASS_ORDER) { it.className }
            .thenBy { it.name.isBlank() }
            .thenBy(TurkishText.ORDER) { it.name }
            .thenBy { it.number }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentRosterScreen(
    onOpenPaper: (String, String) -> Unit
) {
    val context = LocalContext.current
    val feedback = LocalAppFeedback.current
    val appContext = context.applicationContext
    val rosterRepository = remember(context) { FileStudentRosterRepository(appContext) }
    val classRepository = remember(context) { FileStudentClassRepository(appContext) }
    val examRepository = remember(context) { FileExamRepository(appContext) }
    val reportTypeface = remember(context) { ResourcesCompat.getFont(context, R.font.noto_sans) }
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val worker = remember { Executors.newSingleThreadExecutor() }
    val active = remember { AtomicBoolean(true) }

    val scope = rememberCoroutineScope()
    var roster by remember { mutableStateOf<List<StudentRosterEntry>>(emptyList()) }
    var storedClasses by remember { mutableStateOf<List<StudentClassEntry>>(emptyList()) }
    var exams by remember { mutableStateOf<List<Exam>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var selectedClass by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var importPreview by remember { mutableStateOf<EschoolPdfImportPreview?>(null) }
    var importSourceLabel by remember { mutableStateOf("e-Okul PDF") }
    var editing by remember { mutableStateOf<StudentRosterOverview?>(null) }
    var pendingDeleteStudent by remember { mutableStateOf<StudentRosterEntry?>(null) }
    var pendingStudentPdfBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingStudentPdfName by remember { mutableStateOf("ogrenci-raporu.pdf") }
    var guardianName by remember { mutableStateOf("") }
    var guardianPhone by remember { mutableStateOf("") }
    var optionsExpanded by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    var manualStudentOpen by remember { mutableStateOf(false) }
    var studentNumberText by remember { mutableStateOf("") }
    var studentNameText by remember { mutableStateOf("") }
    var studentGradeText by remember { mutableStateOf("") }
    var studentBranchText by remember { mutableStateOf("") }
    var studentGuardianText by remember { mutableStateOf("") }
    var studentPhoneText by remember { mutableStateOf("") }
    var studentGender by remember { mutableStateOf(StudentGender.UNKNOWN) }

    var classManagerOpen by remember { mutableStateOf(false) }
    var classEditorOpen by remember { mutableStateOf(false) }
    var editingClass by remember { mutableStateOf<StudentClassEntry?>(null) }
    var classGradeText by remember { mutableStateOf("") }
    var classBranchText by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose {
            active.set(false)
            worker.shutdownNow()
        }
    }

    fun refreshRoster() {
        scope.launch {
            val (students, classes, storedExams) = withContext(Dispatchers.IO) {
                Triple(rosterRepository.list(), classRepository.list(), examRepository.list())
            }
            roster = students
            storedClasses = classes
            exams = storedExams
            loaded = true
        }
    }

    LaunchedEffect(Unit) { refreshRoster() }

    val studentPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ConfiguredExamReportExporter.PDF_MIME_TYPE)
    ) { uri ->
        val bytes = pendingStudentPdfBytes
        pendingStudentPdfBytes = null
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openOutputStream(uri, "w").use { output ->
                requireNotNull(output) { "PDF çıktı akışı açılamadı." }
                output.write(bytes)
                output.flush()
            }
        }.onSuccess {
            feedback.success("Öğrenci raporu PDF olarak kaydedildi.")
        }.onFailure { error ->
            feedback.error("PDF kaydedilemedi: ${error.message ?: error.javaClass.simpleName}")
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && !busy) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            busy = true
            status = "$importSourceLabel okunuyor…"
            feedback.info(status)
            worker.execute {
                val outcome = runCatching { EschoolPdfImporter.read(appContext, uri) }
                mainExecutor.execute {
                    if (active.get()) {
                        busy = false
                        outcome.onSuccess { preview ->
                            importPreview = preview
                            status = "${preview.students.size} öğrenci bulundu. Önizlemeyi kontrol edin."
                            feedback.info(status)
                        }.onFailure { error ->
                            status = "PDF içe aktarılamadı: ${error.message ?: error.javaClass.simpleName}"
                            feedback.error(status)
                        }
                    }
                }
            }
        }
    }

    val overviews = remember(roster, exams) { buildStudentRosterOverviews(roster, exams) }
    val classEntries = remember(roster, storedClasses) {
        (storedClasses + roster.map { StudentClassEntry(it.gradeLevel, it.branch).normalized() })
            .distinctBy { it.className }
            .sortedWith(compareBy<StudentClassEntry> { it.gradeLevel }.thenBy(TurkishText.ORDER) { it.branch })
    }
    val classes = remember(classEntries) { classEntries.map { it.className } }
    val filtered = overviews.filter { student ->
        val matchesClass = selectedClass == null || student.className == selectedClass
        val matchesQuery = listOf(
            student.name, student.number, student.className, student.schoolName, student.guardianName, student.guardianPhone
        ).any { TurkishText.matches(it, query) }
        matchesClass && matchesQuery
    }

    importPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = { importPreview = null },
            title = { Text("Bulunan öğrenciler") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("${preview.classCounts.size} sınıfta ${preview.students.size} öğrenci", style = MaterialTheme.typography.titleSmall)
                    preview.classCounts.forEach { (className, count) -> Text("$className: $count öğrenci") }
                    Spacer(Modifier.height(4.dp))
                    Text("Öğrenciler", style = MaterialTheme.typography.titleSmall)
                    preview.students.forEach { student ->
                        val school = student.schoolName.takeIf(String::isNotBlank)?.let { "$it, " }.orEmpty()
                        Text("$school${student.className}  ${student.studentNumber}  ${student.fullName}", style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        "PDF veli adı veya telefon içermiyorsa mevcut veli bilgileri korunur; yeni öğrencilerde boş bırakılır.",
                        fontSize = OptikTextSize.micro,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        runCatching {
                            val summary = rosterRepository.upsertImported(preview.students)
                            preview.students
                                .map { StudentClassEntry(it.gradeLevel, it.branch).normalized() }
                                .distinctBy { it.className }
                                .forEach(classRepository::save)
                            summary
                        }.onSuccess { summary ->
                            refreshRoster()
                            importPreview = null
                            status = "İçe aktarma tamamlandı, ${summary.inserted} yeni, ${summary.updated} güncellendi, ${summary.unchanged} değişmedi"
                            feedback.success("Öğrenciler içe aktarıldı, ${summary.inserted} yeni, ${summary.updated} güncellendi")
                        }.onFailure { error ->
                            status = "Kaydedilemedi: ${error.message ?: error.javaClass.simpleName}"
                            feedback.error(status)
                        }
                    }
                ) { Text("İçe Aktar") }
            },
            dismissButton = { TextButton(onClick = { importPreview = null }) { Text("Vazgeç") } }
        )
    }

    if (manualStudentOpen) {
        AlertDialog(
            onDismissRequest = { manualStudentOpen = false },
            title = { Text("Öğrenci ekle") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProductTextField(
                        modifier = Modifier.fillMaxWidth(),
                        value = studentNumberText,
                        onValueChange = { studentNumberText = it.filter(Char::isDigit).take(12) },
                        label = { Text("Öğrenci numarası") },
                        singleLine = true
                    )
                    ProductTextField(
                        modifier = Modifier.fillMaxWidth(),
                        value = studentNameText,
                        onValueChange = { studentNameText = it },
                        label = { Text("Ad soyad") },
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProductTextField(
                            modifier = Modifier.weight(1f),
                            value = studentGradeText,
                            onValueChange = { studentGradeText = it.filter(Char::isDigit).take(2) },
                            label = { Text("Sınıf") },
                            singleLine = true
                        )
                        ProductTextField(
                            modifier = Modifier.weight(1f),
                            value = studentBranchText,
                            onValueChange = { studentBranchText = it.take(20) },
                            label = { Text("Şube") },
                            singleLine = true
                        )
                    }
                    Text("Cinsiyet", fontSize = OptikTextSize.micro, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ProductSegmentedChoice(
                        options = listOf(
                            StudentGender.GIRL to "Kız",
                            StudentGender.BOY to "Erkek",
                            StudentGender.UNKNOWN to "Belirsiz"
                        ),
                        selected = studentGender,
                        onSelect = { studentGender = it }
                    )
                    ProductTextField(
                        modifier = Modifier.fillMaxWidth(),
                        value = studentGuardianText,
                        onValueChange = { studentGuardianText = it },
                        label = { Text("Veli adı soyadı") },
                        singleLine = true
                    )
                    ProductTextField(
                        modifier = Modifier.fillMaxWidth(),
                        value = studentPhoneText,
                        onValueChange = { studentPhoneText = it },
                        label = { Text("Veli telefonu") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        runCatching {
                            val normalizedNumber = StudentNumber.normalize(studentNumberText)
                            require(normalizedNumber.isNotBlank()) { "Öğrenci numarası zorunludur." }
                            val grade = studentGradeText.toIntOrNull() ?: error("Sınıf seviyesi girilmelidir.")
                            val school = StudentSchoolIdentity.schoolNameForGrade(grade).ifBlank { "bu sınıf grubu" }
                            require(rosterRepository.findByNumberAndGrade(normalizedNumber, grade) == null) {
                                "$school içinde bu öğrenci numarası zaten kayıtlı."
                            }
                            val entry = StudentRosterEntry(
                                studentNumber = normalizedNumber,
                                fullName = studentNameText,
                                gender = studentGender,
                                gradeLevel = grade,
                                branch = studentBranchText,
                                guardianName = studentGuardianText,
                                guardianPhone = studentPhoneText
                            ).normalized()
                            rosterRepository.save(entry)
                            classRepository.save(StudentClassEntry(entry.gradeLevel, entry.branch))
                        }.onSuccess {
                            refreshRoster()
                            manualStudentOpen = false
                            studentNumberText = ""
                            studentNameText = ""
                            studentGradeText = ""
                            studentBranchText = ""
                            studentGuardianText = ""
                            studentPhoneText = ""
                            studentGender = StudentGender.UNKNOWN
                            feedback.success("Öğrenci eklendi.")
                        }.onFailure { error -> feedback.warning(error.message ?: "Öğrenci eklenemedi.") }
                    }
                ) { Text("Ekle") }
            },
            dismissButton = { TextButton(onClick = { manualStudentOpen = false }) { Text("Vazgeç") } }
        )
    }

    if (classManagerOpen) {
        AlertDialog(
            onDismissRequest = { classManagerOpen = false },
            title = { Text("Sınıflar") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    if (classEntries.isEmpty()) Text("Henüz sınıf eklenmedi.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    classEntries.forEach { entry ->
                        ProductSecondaryButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                editingClass = entry
                                classGradeText = entry.gradeLevel.toString()
                                classBranchText = entry.branch
                                classManagerOpen = false
                                classEditorOpen = true
                            }
                        ) {
                            Text("${entry.className}, ${roster.count { it.className == entry.className }} öğrenci")
                        }
                    }
                    ProductSecondaryButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            editingClass = null
                            classGradeText = ""
                            classBranchText = ""
                            classManagerOpen = false
                            classEditorOpen = true
                        }
                    ) { Text("Yeni sınıf ekle") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { classManagerOpen = false }) { Text("Kapat") } }
        )
    }

    if (classEditorOpen) {
        AlertDialog(
            onDismissRequest = { classEditorOpen = false; classManagerOpen = true },
            title = { Text(if (editingClass == null) "Sınıf ekle" else "Sınıfı düzenle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProductTextField(
                        modifier = Modifier.fillMaxWidth(),
                        value = classGradeText,
                        onValueChange = { classGradeText = it.filter(Char::isDigit).take(2) },
                        label = { Text("Sınıf seviyesi") },
                        singleLine = true
                    )
                    ProductTextField(
                        modifier = Modifier.fillMaxWidth(),
                        value = classBranchText,
                        onValueChange = { classBranchText = it.take(20) },
                        label = { Text("Şube") },
                        singleLine = true
                    )
                    editingClass?.let { old ->
                        val affected = roster.count { it.className == old.className }
                        if (affected > 0) {
                            Text(
                                "$affected öğrencinin sınıf bilgisi de güncellenecek.",
                                fontSize = OptikTextSize.micro,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        runCatching {
                            val grade = classGradeText.toIntOrNull() ?: error("Sınıf seviyesi girilmelidir.")
                            val updatedClass = StudentClassEntry(grade, classBranchText).normalized()
                            val old = editingClass
                            if (old != null && old.className != updatedClass.className) {
                                roster.filter { it.className == old.className }.forEach { student ->
                                    rosterRepository.replace(
                                        student,
                                        student.copy(
                                            gradeLevel = updatedClass.gradeLevel,
                                            branch = updatedClass.branch,
                                            updatedAtEpochMs = System.currentTimeMillis()
                                        )
                                    )
                                }
                                classRepository.delete(old)
                                if (selectedClass == old.className) selectedClass = updatedClass.className
                            }
                            classRepository.save(updatedClass)
                        }.onSuccess {
                            refreshRoster()
                            classEditorOpen = false
                            classManagerOpen = true
                            feedback.success(if (editingClass == null) "Sınıf eklendi." else "Sınıf güncellendi.")
                            editingClass = null
                        }.onFailure { error -> feedback.warning(error.message ?: "Sınıf kaydedilemedi.") }
                    }
                ) { Text("Kaydet") }
            },
            dismissButton = {
                TextButton(onClick = { classEditorOpen = false; classManagerOpen = true }) { Text("Vazgeç") }
            }
        )
    }

    editing?.roster?.let { original ->
        val rosterCountByNumber = remember(roster) { roster.groupingBy { it.studentNumber }.eachCount() }
        val loadedResults by produceState<List<StudentExamResult>?>(null, original, roster, exams) {
            value = withContext(Dispatchers.IO) {
                exams.mapNotNull { exam ->
                    val matchingScanIds = exam.papers
                        .filter { link -> matchesRosterStudent(original, link, rosterCountByNumber) }
                        .mapTo(hashSetOf()) { it.scanRecordId }
                    if (matchingScanIds.isEmpty()) return@mapNotNull null
                    val report = ExamWorkspace.load(appContext, exam.id)?.report ?: return@mapNotNull null
                    val row = report.rows
                        .filter { it.scanRecordId in matchingScanIds }
                        .maxByOrNull { it.capturedAtEpochMs ?: Long.MIN_VALUE }
                        ?: return@mapNotNull null
                    StudentExamResult(exam, report, row)
                }.sortedByDescending { it.exam.examDateEpochDay }
            }
        }
        val studentResults = loadedResults.orEmpty()
        val progressPoints = remember(studentResults) {
            StudentProgress.build(studentResults.map { it.exam to (it.report to it.row) })
        }

        BackHandler { editing = null }
        val saveGuardian: () -> Unit = {
            runCatching {
                rosterRepository.save(
                    original.copy(
                        guardianName = guardianName,
                        guardianPhone = guardianPhone,
                        updatedAtEpochMs = System.currentTimeMillis()
                    )
                )
            }.onSuccess {
                refreshRoster()
                editing = null
                status = "Veli bilgileri kaydedildi."
                feedback.success(status)
            }.onFailure { error ->
                status = "Veli bilgileri kaydedilemedi: ${error.message ?: error.javaClass.simpleName}"
                feedback.error(status)
            }
        }
        fun exportResult(result: StudentExamResult) {
            val config = ConfiguredExamReport(
                report = result.report,
                rows = listOf(result.row),
                columns = listOf(
                    ReportColumn.STUDENT,
                    ReportColumn.CLASS,
                    ReportColumn.NUMBER,
                    ReportColumn.SCORE,
                    ReportColumn.NET,
                    ReportColumn.CORRECT,
                    ReportColumn.WRONG,
                    ReportColumn.BLANK,
                    ReportColumn.OVERALL_RANK,
                    ReportColumn.CLASS_RANK,
                    ReportColumn.LESSONS
                ),
                orientation = ReportPageOrientation.LANDSCAPE,
                titleSuffix = "Öğrenci Raporu"
            )
            runCatching {
                ConfiguredExamReportExporter.exportPdfBytes(config, reportTypeface)
            }.onSuccess { bytes ->
                pendingStudentPdfBytes = bytes
                pendingStudentPdfName = studentReportFileName(original.fullName, result.exam.name)
                studentPdfLauncher.launch(pendingStudentPdfName)
            }.onFailure { error ->
                feedback.error("PDF hazırlanamadı: ${error.message ?: error.javaClass.simpleName}")
            }
        }

        Column(modifier = Modifier.fillMaxSize()) {
            ProductTopBar(
                title = original.fullName,
                subtitle = listOf(original.className, original.studentNumber, original.schoolName).filter(String::isNotBlank).joinToString(", "),
                onBack = { editing = null },
                actions = {
                    ProductBarAction(
                        Icons.Rounded.PersonRemove,
                        "Bu cihazdan kaldır",
                        onClick = {
                            pendingDeleteStudent = original
                            editing = null
                        }
                    )
                }
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(OptikSpacing.page),
                verticalArrangement = Arrangement.spacedBy(OptikSpacing.lg)
            ) {
                if (progressPoints.size >= 2) {
                    item {
                        ProductPanel(modifier = Modifier.fillMaxWidth()) {
                            StudentProgressChart(progressPoints, Modifier.padding(OptikSpacing.lg))
                        }
                    }
                }
                item {
                    when {
                        loadedResults == null -> ProductLoadingState("Sınav sonuçları yükleniyor…", Modifier.height(160.dp))
                        studentResults.isEmpty() -> ProductEmptyState(
                            title = "Henüz sınav sonucu yok",
                            body = "Bu öğrencinin kağıdı okununca sonucu burada görünür."
                        )
                        else -> Column(verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)) {
                            ProductSectionTitle("Sınavları", modifier = Modifier.padding(bottom = OptikSpacing.sm))
                            studentResults.forEachIndexed { index, result ->
                                StudentExamResultRow(
                                    result = result,
                                    shape = OptikShape.segment(index, studentResults.size),
                                    onOpen = {
                                        editing = null
                                        onOpenPaper(result.exam.id, result.row.scanRecordId)
                                    },
                                    onPdf = { exportResult(result) }
                                )
                            }
                        }
                    }
                }
                item {
                    ProductSettingsSection(title = "Veli") {
                        ProductTextField(
                            modifier = Modifier.fillMaxWidth(),
                            value = guardianName,
                            onValueChange = { guardianName = it },
                            label = { Text("Ad soyad") },
                            singleLine = true
                        )
                        ProductTextField(
                            modifier = Modifier.fillMaxWidth(),
                            value = guardianPhone,
                            onValueChange = { guardianPhone = it },
                            label = { Text("Telefon") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true
                        )
                        ProductPrimaryButton(
                            "Kaydet",
                            saveGuardian,
                            Modifier.fillMaxWidth(),
                            enabled = guardianName != original.guardianName || guardianPhone != original.guardianPhone
                        )
                    }
                }
            }
        }
        return
    }

    pendingDeleteStudent?.let { student ->
        AlertDialog(
            onDismissRequest = { pendingDeleteStudent = null },
            title = { Text("Öğrenci bu cihazdan kaldırılsın mı?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        buildString {
                            if (student.schoolName.isNotBlank()) append(student.schoolName).append(" · ")
                            append(student.fullName).append(" · ").append(student.className)
                                .append(" · No ").append(student.studentNumber)
                        }
                    )
                    Text(
                        "Öğrenci yalnız Optik Okuyucu'nun bu cihazdaki listesinden kaldırılacak. Okul Yönetim'deki öğrenci kaydı silinmeyecek ve değiştirilmeyecek.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Sonraki Okul Yönetim senkronunda bu öğrenci otomatik olarak yeniden eklenmeyecek. Aynı numaralı diğer kurum öğrencisi etkilenmeyecek.",
                        fontSize = OptikTextSize.micro,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        runCatching {
                            check(rosterRepository.delete(student.studentNumber, student.gradeLevel)) {
                                "Öğrenci cihazdan kaldırılamadı."
                            }
                        }.onSuccess {
                            pendingDeleteStudent = null
                            refreshRoster()
                            status = "${student.fullName} yalnız bu cihazdan kaldırıldı. Okul Yönetim kaydı korundu."
                            feedback.success("Öğrenci bu cihazdan kaldırıldı.")
                        }.onFailure { error ->
                            status = error.message ?: "Öğrenci cihazdan kaldırılamadı."
                            feedback.error(status)
                        }
                    }
                ) { Text("Kaldır", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteStudent = null }) { Text("Vazgeç") }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ProductTopBar(
            title = "Öğrenciler",
            actions = {
                ProductBarAction(Icons.Rounded.PersonAddAlt1, "Öğrenci ekle", onClick = { optionsExpanded = true })
                ProductThemeToggle()
            }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(bottom = OptikSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)
        ) {
            item {
                Column(
                    modifier = Modifier.padding(bottom = OptikSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
                ) {
                    ProductSearchField(
                        modifier = Modifier.padding(horizontal = OptikSpacing.page),
                        value = query,
                        onValueChange = { query = it },
                        placeholder = "Öğrenci, numara, sınıf veya veli ara"
                    )
                    if (classes.isNotEmpty()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = OptikSpacing.page),
                            horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
                        ) {
                            item {
                                ProductFilterPill("Tümü", overviews.size, selectedClass == null) { selectedClass = null }
                            }
                            items(classes, key = { it }) { className ->
                                ProductFilterPill(
                                    className,
                                    overviews.count { it.className == className },
                                    selectedClass == className
                                ) { selectedClass = className }
                            }
                        }
                    }
                    if (busy) {
                        ProductNotice("$importSourceLabel okunuyor…", Modifier.padding(horizontal = OptikSpacing.page))
                    }
                }
            }
            if (!loaded) {
                item { ProductLoadingState("Öğrenciler yükleniyor…", Modifier.fillParentMaxHeight(0.5f)) }
            } else if (filtered.isEmpty()) {
                item {
                    ProductEmptyState(
                        title = if (overviews.isEmpty()) "Henüz öğrenci yok" else "Öğrenci bulunamadı",
                        body = if (overviews.isEmpty()) "Listeyi e-Okul PDF'inden aktar ya da öğrencileri tek tek ekle."
                        else "Aramayı veya sınıf seçimini değiştir.",
                        action = if (overviews.isNotEmpty()) null else ({
                            ProductPrimaryButton("Öğrenci ekle", onClick = { optionsExpanded = true })
                        })
                    )
                }
            } else {
                itemsIndexed(filtered, key = { _, student -> student.key }) { index, student ->
                    StudentRosterRow(
                        student = student,
                        shape = OptikShape.segment(index, filtered.size),
                        onClick = {
                            val entry = student.roster
                            if (entry != null) {
                                guardianName = entry.guardianName
                                guardianPhone = entry.guardianPhone
                                editing = student
                            } else {
                                val examId = student.latestExamId
                                val scanId = student.latestScanRecordId
                                if (examId != null && scanId != null) onOpenPaper(examId, scanId)
                            }
                        }
                    )
                }
            }
        }
    }

    if (optionsExpanded) {
        ProductActionSheet(title = "Öğrenci ekle", onDismiss = { optionsExpanded = false }) {
            fun run(action: () -> Unit): () -> Unit = {
                optionsExpanded = false
                action()
            }
            ProductSheetAction(
                Icons.Rounded.UploadFile, "e-Okul PDF'inden aktar",
                supporting = "Sınıf listesinin tamamını ekler veya günceller",
                enabled = !busy,
                onClick = run {
                    importSourceLabel = "e-Okul PDF"
                    pdfPicker.launch(arrayOf("application/pdf"))
                }
            )
            ProductSheetAction(
                Icons.Outlined.PictureAsPdf, "Başka bir PDF'ten ekle",
                enabled = !busy,
                onClick = run {
                    importSourceLabel = "Öğrenci PDF"
                    pdfPicker.launch(arrayOf("application/pdf"))
                }
            )
            ProductSheetAction(Icons.Rounded.PersonAddAlt1, "Tek öğrenci ekle", onClick = run { manualStudentOpen = true })
            ProductSheetAction(Icons.Rounded.Groups, "Sınıfları yönet", onClick = run { classManagerOpen = true })
        }
    }
}

@Composable
private fun StudentRosterRow(student: StudentRosterOverview, shape: Shape, onClick: () -> Unit) {
    ProductListRow(
        modifier = Modifier.padding(horizontal = OptikSpacing.page),
        title = student.name.ifBlank { "Adı bilinmiyor" },
        supporting = listOfNotNull(
            student.className.takeIf(String::isNotBlank),
            student.number.takeIf(String::isNotBlank),
            "listede yok".takeIf { student.roster == null }
        ).joinToString("  ").ifBlank { "Sınıfı ve numarası yok" },
        shape = shape,
        onClick = onClick,
        leading = { ProductInitialBadge(studentInitials(student.name)) },
        trailing = {
            if (student.scanCount > 0) {
                Text(
                    "${student.scanCount} kağıt",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}

@Composable
private fun StudentExamResultRow(result: StudentExamResult, shape: Shape, onOpen: () -> Unit, onPdf: () -> Unit) {
    val row = result.row
    ProductPanel(modifier = Modifier.fillMaxWidth(), shape = shape, onClick = onOpen) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = OptikSpacing.lg, end = OptikSpacing.xs).padding(vertical = OptikSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)) {
                Text(result.exam.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    formatLongDate(result.exam.examDateEpochDay),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "${row.correct ?: "–"} doğru, ${row.wrong ?: "–"} yanlış, ${row.blank ?: "–"} boş",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (row.classRank != null || row.overallRank != null) {
                    Text(
                        "Sınıfta ${row.classRank ?: "–"}., sınavda ${row.overallRank ?: "–"}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)) {
                Text(formatStudentResultNumber(row.points ?: row.net), style = numeralStyle(OptikTextSize.titleLarge))
                Text(
                    if (row.points != null) "${formatStudentResultNumber(row.net)} net" else "net",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            ProductBarAction(Icons.Outlined.PictureAsPdf, "PDF raporu", onClick = onPdf)
        }
    }
}

private fun studentInitials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter(String::isNotBlank)
    return when {
        words.isEmpty() -> "?"
        words.size == 1 -> words.first().take(1).uppercase(TurkishText.LOCALE)
        else -> "${words.first().first()}${words.last().first()}".uppercase(TurkishText.LOCALE)
    }
}

private fun formatStudentResultNumber(value: Double?): String =
    value?.let { String.format(Locale("tr", "TR"), "%.2f", it) } ?: "—"

private fun studentReportFileName(studentName: String, examName: String): String {
    fun safe(value: String): String = value
        .trim()
        .replace(Regex("[^\\p{L}\\p{N}]+"), "-")
        .trim('-')
        .take(36)
        .ifBlank { "rapor" }
    return "${safe(studentName)}-${safe(examName)}-rapor.pdf"
}

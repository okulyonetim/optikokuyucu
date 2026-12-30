package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.exam.ExamFactory
import com.okulyonetim.optikokuyucu.exam.ExamParticipant
import com.okulyonetim.optikokuyucu.exam.ExamScoreMode
import com.okulyonetim.optikokuyucu.exam.ExamScoringConfiguration
import com.okulyonetim.optikokuyucu.exam.ExamScoringType
import com.okulyonetim.optikokuyucu.exam.FileExamRepository
import com.okulyonetim.optikokuyucu.exam.OfficialTests
import com.okulyonetim.optikokuyucu.exam.WrongAnswerPolicy
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerExamMode
import com.okulyonetim.optikokuyucu.omr.designer.DesignerExamPreset
import com.okulyonetim.optikokuyucu.omr.designer.DesignerStarterTemplates
import com.okulyonetim.optikokuyucu.omr.designer.FileDesignerDocumentRepository
import com.okulyonetim.optikokuyucu.omr.designer.QuestionGroupComponent
import com.okulyonetim.optikokuyucu.omr.designer.isBought
import com.okulyonetim.optikokuyucu.omr.template.ActiveOmrTemplateDefaults
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSelection
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSource
import com.okulyonetim.optikokuyucu.omr.template.FileActiveTemplateSelectionRepository
import com.okulyonetim.optikokuyucu.settings.AppSettingsRepository
import com.okulyonetim.optikokuyucu.settings.ReadyTemplateVisibilityRepository
import com.okulyonetim.optikokuyucu.student.FileStudentRosterRepository
import com.okulyonetim.optikokuyucu.student.StudentSchoolIdentity
import com.okulyonetim.optikokuyucu.text.TurkishText
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

private data class ExamTemplateOption(
    val name: String,
    val selection: ActiveTemplateSelection,
    val examMode: DesignerExamMode = DesignerExamMode.UNSPECIFIED,
    val examPreset: DesignerExamPreset = DesignerExamPreset.CUSTOM,
    /** Bought ready-made: read, but never printed by the app. */
    val printed: Boolean = false,
    /** The six LGS lessons, also with the question counts of grades 5-7. */
    val lgsLessons: Boolean = false
)

private data class ScoringLessonOption(
    val id: String,
    val name: String
)

private enum class ExamStructureMode(val title: String, val description: String) {
    SINGLE("Tek Ders", "Bir derse ait soru ve sonuçlar"),
    MULTI("Çoklu Ders", "Birden fazla ders / deneme sınavı")
}

@Composable
fun NewExamScreen(
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
    examId: String? = null
) {
    val context = LocalContext.current
    val feedback = LocalAppFeedback.current
    val appContext = context.applicationContext
    val repository = remember(context) { FileExamRepository(appContext) }
    val settingsRepository = remember(context) { AppSettingsRepository(appContext) }
    val roster = remember(context) { FileStudentRosterRepository(appContext).list() }
    val classNames = remember(roster) { roster.map { it.className }.distinct().sortedWith(TurkishText.CLASS_ORDER) }
    val existingExam = remember(examId) { examId?.let(repository::load) }
    val configuredSchoolName = remember(settingsRepository) { settingsRepository.load().schoolName }
    val schoolOptions = remember(configuredSchoolName, existingExam?.schoolName) {
        ExamSchoolSelection.options(configuredSchoolName, existingExam?.schoolName)
    }
    val subjectOptions = remember(settingsRepository, existingExam?.subjectName) {
        buildList {
            addAll(settingsRepository.load().subjects)
            existingExam?.subjectName?.trim()?.takeIf(String::isNotBlank)?.let(::add)
        }
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter(String::isNotBlank)
            .distinctBy { it.lowercase(Locale.forLanguageTag("tr-TR")) }
            .sortedBy { it.lowercase(Locale.forLanguageTag("tr-TR")) }
    }
    var options by remember(context) { mutableStateOf(loadExamTemplateOptions(appContext, existingExam?.templateSelection)) }
    val activeSelection = remember(context) { FileActiveTemplateSelectionRepository(appContext).load() }

    val initialTemplate = remember(existingExam, options, activeSelection) {
        existingExam?.let { exam ->
            options.firstOrNull { it.selection == exam.templateSelection }
                ?: options.firstOrNull {
                    it.selection.source == exam.templateSelection.source &&
                        it.selection.templateId == exam.templateSelection.templateId
                }
        } ?: options.firstOrNull { it.selection == activeSelection }
            ?: options.firstOrNull {
                it.selection.source == activeSelection.source &&
                    it.selection.templateId == activeSelection.templateId
            }
            ?: options.first()
    }
    val initialMode = remember(existingExam, initialTemplate) {
        when {
            existingExam?.scoringConfiguration?.type == ExamScoringType.SINGLE_SUBJECT -> ExamStructureMode.SINGLE
            existingExam?.subjectName?.isNotBlank() == true -> ExamStructureMode.SINGLE
            initialTemplate.examMode == DesignerExamMode.SINGLE_LESSON -> ExamStructureMode.SINGLE
            else -> ExamStructureMode.MULTI
        }
    }

    var structureMode by remember { mutableStateOf(initialMode) }
    var examName by remember { mutableStateOf(existingExam?.name.orEmpty()) }
    var schoolName by remember {
        mutableStateOf(
            ExamSchoolSelection.canonicalName(existingExam?.schoolName ?: configuredSchoolName)
                .ifBlank { StudentSchoolIdentity.MIDDLE_SCHOOL_NAME }
        )
    }
    var subjectName by remember { mutableStateOf(existingExam?.subjectName.orEmpty()) }
    var folderName by remember { mutableStateOf(existingExam?.folderName.orEmpty()) }
    var dateText by remember { mutableStateOf(existingExam?.let { formatExamEditorDate(it.examDateEpochDay) } ?: todayText()) }
    var selectedTemplate by remember { mutableStateOf(initialTemplate) }

    val initialScoringType = existingExam?.scoringConfiguration?.type ?: defaultScoringTypeFor(initialTemplate, initialMode)
    var scoringType by remember { mutableStateOf(initialScoringType) }
    var scoreMode by remember { mutableStateOf(existingExam?.scoringConfiguration?.scoreMode ?: ExamScoreMode.SCALED) }
    var minimumScoreText by remember {
        mutableStateOf(
            existingExam?.scoringConfiguration?.minimumScore?.let(::editableNumber)
                ?: if (isOfficialMebType(initialScoringType)) "100" else "0"
        )
    }
    var maximumScoreText by remember {
        mutableStateOf(
            existingExam?.scoringConfiguration?.maximumScore?.let(::editableNumber)
                ?: if (isOfficialMebType(initialScoringType)) "500" else "100"
        )
    }
    var customWrongDivisorText by remember {
        mutableStateOf(existingExam?.scoringConfiguration?.customWrongAnswerDivisor?.let(::editableNumber).orEmpty())
    }
    var customLessonWeightTexts by remember {
        mutableStateOf(existingExam?.scoringConfiguration?.lessonWeights?.mapValues { editableNumber(it.value) }.orEmpty())
    }
    var wrongPolicy by remember {
        mutableStateOf(
            existingExam?.wrongAnswerPolicy
                ?: if (isOfficialMebType(initialScoringType)) WrongAnswerPolicy.THREE_WRONG_ONE_CORRECT
                else WrongAnswerPolicy.KEEP_AS_IS
        )
    }
    var selectedClasses by remember { mutableStateOf(emptySet<String>()) }
    var selectedStudentKeys by remember {
        mutableStateOf(
            existingExam?.participants
                ?.map { it.identityKey }
                ?.toSet()
                .orEmpty()
        )
    }
    var bookletCount by remember { mutableStateOf(existingExam?.bookletCount ?: 1) }
    var personalizedFormsEnabled by remember { mutableStateOf(existingExam?.personalizedFormsEnabled ?: false) }

    var templateMenuOpen by remember { mutableStateOf(false) }
    var schoolMenuOpen by remember { mutableStateOf(false) }
    var subjectMenuOpen by remember { mutableStateOf(false) }
    var scoringTypeMenuOpen by remember { mutableStateOf(false) }
    var scoreModeMenuOpen by remember { mutableStateOf(false) }
    var wrongMenuOpen by remember { mutableStateOf(false) }
    var classMenuOpen by remember { mutableStateOf(false) }
    var studentMenuOpen by remember { mutableStateOf(false) }
    var bookletMenuOpen by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

    val templateLocked = existingExam?.papers?.isNotEmpty() == true
    val compatibleOptions = remember(options, structureMode) {
        options.filter { option -> templateCompatible(option.examMode, structureMode) }
    }.ifEmpty { options.filter { it.examMode == DesignerExamMode.UNSPECIFIED }.ifEmpty { options } }

    fun applyScoringType(nextType: ExamScoringType) {
        val previousWasOfficial = isOfficialMebType(scoringType)
        scoringType = nextType
        if (isOfficialMebType(nextType)) {
            scoreMode = ExamScoreMode.SCALED
            minimumScoreText = "100"
            maximumScoreText = "500"
            wrongPolicy = WrongAnswerPolicy.THREE_WRONG_ONE_CORRECT
            customWrongDivisorText = ""
        } else {
            if (previousWasOfficial) {
                scoreMode = ExamScoreMode.SCALED
                minimumScoreText = "0"
                maximumScoreText = "100"
                wrongPolicy = WrongAnswerPolicy.KEEP_AS_IS
            }
            if (nextType != ExamScoringType.CUSTOM) customWrongDivisorText = ""
        }
    }

    fun setStructureMode(next: ExamStructureMode) {
        if (templateLocked || structureMode == next) return
        structureMode = next
        if (next == ExamStructureMode.MULTI) subjectName = ""
        val nextCompatible = options.filter { templateCompatible(it.examMode, next) }
        if (selectedTemplate !in nextCompatible && nextCompatible.isNotEmpty()) {
            selectedTemplate = nextCompatible.first()
        }
        val suggested = defaultScoringTypeFor(selectedTemplate, next)
        if (next == ExamStructureMode.SINGLE) {
            applyScoringType(if (suggested == ExamScoringType.CUSTOM) suggested else ExamScoringType.SINGLE_SUBJECT)
        } else if (scoringType == ExamScoringType.SINGLE_SUBJECT) {
            applyScoringType(suggested.takeUnless { it == ExamScoringType.SINGLE_SUBJECT } ?: ExamScoringType.NORMAL)
        }
        personalizedFormsEnabled = personalizedFormsEnabled && !selectedTemplate.printed &&
            selectedTemplate.selection.source == ActiveTemplateSource.DESIGNER_DOCUMENT
    }

    fun refreshTemplateOptions() {
        val refreshed = loadExamTemplateOptions(appContext, existingExam?.templateSelection)
        if (refreshed.isEmpty()) return
        options = refreshed
        val allowed = refreshed.filter { templateCompatible(it.examMode, structureMode) }.ifEmpty { refreshed }
        selectedTemplate = allowed.firstOrNull { it.selection == selectedTemplate.selection }
            ?: allowed.firstOrNull {
                it.selection.source == selectedTemplate.selection.source &&
                    it.selection.templateId == selectedTemplate.selection.templateId
            }
            ?: allowed.first()
    }

    fun applyAutomaticSchool(nextClasses: Set<String>, nextStudentKeys: Set<String>) {
        val grades = buildList {
            nextClasses.forEach { className ->
                StudentSchoolIdentity.gradeLevelFromClassName(className)?.let { add(it) }
            }
            roster.forEach { student ->
                if (student.identityKey in nextStudentKeys) add(student.gradeLevel)
            }
        }
        ExamSchoolSelection.schoolForGrades(grades)?.let { schoolName = it }
    }

    fun openDatePicker() {
        val currentDate = parseExamDate(dateText) ?: LocalDate.now()
        android.app.DatePickerDialog(
            context,
            { _, year, month, dayOfMonth ->
                dateText = LocalDate.of(year, month + 1, dayOfMonth).format(ExamDateFormatter)
            },
            currentDate.year,
            currentDate.monthValue - 1,
            currentDate.dayOfMonth
        ).show()
    }

    // Students who left the school are no longer in the roster but did sit this exam; editing the
    // exam's name must not remove them from it.
    val formerParticipants = remember(existingExam, roster) {
        val rosterKeys = roster.mapTo(hashSetOf()) { it.identityKey }
        existingExam?.participants.orEmpty().filterNot { it.identityKey in rosterKeys }
    }
    val selectedParticipants = roster
        .filter { student -> student.className in selectedClasses || student.identityKey in selectedStudentKeys }
        .map { student -> ExamParticipant(student.studentNumber, student.fullName, student.className) } +
        formerParticipants
    val designerBackedForm = selectedTemplate.selection.source == ActiveTemplateSource.DESIGNER_DOCUMENT && !selectedTemplate.printed
    val singleSubjectExam = structureMode == ExamStructureMode.SINGLE
    val officialMebScoring = isOfficialMebType(scoringType)
    val customLessonOptions = remember(selectedTemplate.selection) {
        loadScoringLessonOptions(appContext, selectedTemplate.selection)
    }
    // After the first sheet the form is fixed, so a missing test has to be seen here.
    val missingTests = remember(selectedTemplate.selection, scoringType) {
        loadDesignerForm(appContext, selectedTemplate.selection)?.let { OfficialTests.missingOnForm(scoringType, it) }.orEmpty()
    }
    val allowedScoringTypes = if (singleSubjectExam) {
        listOf(ExamScoringType.SINGLE_SUBJECT, ExamScoringType.NORMAL, ExamScoringType.CUSTOM)
    } else {
        listOf(ExamScoringType.NORMAL, ExamScoringType.LGS, ExamScoringType.IOKBS, ExamScoringType.CUSTOM)
    }

    fun warn(message: String) {
        status = message
        feedback.warning(message)
    }

    val saveExam = {
        val parsedDate = parseExamDate(dateText)
        val minimumScore = if (officialMebScoring) 100.0 else parseScoreNumber(minimumScoreText)
        val maximumScore = if (officialMebScoring) 500.0 else parseScoreNumber(maximumScoreText)
        val customDivisor = customWrongDivisorText.takeIf { it.isNotBlank() }?.let(::parseScoreNumber)
        val scaledScore = scoreMode == ExamScoreMode.SCALED
        val parsedLessonWeights = if (scoringType == ExamScoringType.CUSTOM && scaledScore) {
            customLessonOptions.map { option ->
                option.id to parseScoreNumber(customLessonWeightTexts[option.id] ?: "1")
            }
        } else emptyList()
        val invalidLessonWeight = parsedLessonWeights.any { (_, weight) -> weight == null || weight <= 0.0 }

        when {
            examName.isBlank() -> warn("Sınav adı zorunludur.")
            schoolName.isBlank() -> warn("Okul alanı zorunludur.")
            singleSubjectExam && subjectName.isBlank() -> warn("Tek ders sınavı için ders seçimi zorunludur.")
            parsedDate == null -> warn("Geçerli bir sınav tarihi seçin.")
            scaledScore && !officialMebScoring && minimumScore == null -> warn("Taban puan geçerli bir sayı olmalıdır.")
            scaledScore && !officialMebScoring && maximumScore == null -> warn("Tavan puan geçerli bir sayı olmalıdır.")
            scaledScore && !officialMebScoring && minimumScore != null && maximumScore != null && maximumScore <= minimumScore ->
                warn("Tavan puan taban puandan büyük olmalıdır.")
            scoringType == ExamScoringType.CUSTOM && customWrongDivisorText.isNotBlank() &&
                (customDivisor == null || customDivisor <= 0.0) -> warn("Özel yanlış oranı sıfırdan büyük olmalıdır.")
            invalidLessonWeight -> warn("Ders ağırlıkları sıfırdan büyük geçerli sayılar olmalıdır.")
            personalizedFormsEnabled && selectedParticipants.isEmpty() ->
                warn("Öğrenciye özel form için en az bir sınıf veya öğrenci seçin.")
            personalizedFormsEnabled && !designerBackedForm ->
                warn("Öğrenciye özel form için Form Editörü ile oluşturulmuş bir optik form seçin.")
            else -> {
                runCatching {
                    val scoringConfiguration = if (officialMebScoring) {
                        ExamScoringConfiguration.forType(scoringType)
                    } else {
                        ExamScoringConfiguration(
                            type = scoringType,
                            scoreMode = scoreMode,
                            minimumScore = if (scaledScore) requireNotNull(minimumScore) else 0.0,
                            maximumScore = if (scaledScore) requireNotNull(maximumScore) else 100.0,
                            customWrongAnswerDivisor = if (scoringType == ExamScoringType.CUSTOM) customDivisor else null,
                            lessonWeights = if (scoringType == ExamScoringType.CUSTOM && scaledScore) {
                                parsedLessonWeights.associate { (id, weight) -> id to requireNotNull(weight) }
                            } else emptyMap()
                        )
                    }
                    val participants = selectedParticipants
                    if (existingExam != null) {
                        // Applied to the stored exam, so papers added since this page was opened stay.
                        repository.update(existingExam.id) { current ->
                            current.copy(
                                name = examName.trim(),
                                schoolName = schoolName.trim(),
                                templateSelection = selectedTemplate.selection,
                                subjectName = if (singleSubjectExam) subjectName.trim() else "",
                                wrongAnswerPolicy = if (officialMebScoring) WrongAnswerPolicy.THREE_WRONG_ONE_CORRECT else wrongPolicy,
                                folderName = folderName.trim(),
                                examDateEpochDay = requireNotNull(parsedDate).toEpochDay(),
                                participants = participants,
                                bookletCount = bookletCount,
                                personalizedFormsEnabled = personalizedFormsEnabled,
                                scoringConfiguration = scoringConfiguration
                            )
                        }
                    } else ExamFactory.create(
                        name = examName,
                        schoolName = schoolName,
                        templateSelection = selectedTemplate.selection,
                        examDateEpochDay = requireNotNull(parsedDate).toEpochDay(),
                        subjectName = if (singleSubjectExam) subjectName else "",
                        wrongAnswerPolicy = if (officialMebScoring) WrongAnswerPolicy.THREE_WRONG_ONE_CORRECT else wrongPolicy,
                        folderName = folderName,
                        participants = participants,
                        bookletCount = bookletCount,
                        personalizedFormsEnabled = personalizedFormsEnabled,
                        scoringConfiguration = scoringConfiguration
                    ).also(repository::save)
                }.onSuccess { exam ->
                    // The next exam starts with the form of this one.
                    runCatching { FileActiveTemplateSelectionRepository(appContext).save(exam.templateSelection) }
                    feedback.success(if (existingExam == null) "Sınav kaydedildi." else "Sınav güncellendi.")
                    onSaved(exam.id)
                }.onFailure { error ->
                    status = "Sınav kaydedilemedi: ${error.message ?: error.javaClass.simpleName}"
                    feedback.error(status)
                }
            }
        }
        Unit
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ProductTopBar(
                title = if (existingExam == null) "Yeni sınav" else "Sınavı düzenle",
                onBack = onBack,
                actions = { ProductBarButton("Kaydet", onClick = saveExam) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = OptikSpacing.page).padding(bottom = OptikSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
        ) {
            ProductSettingsSection(
                title = "Sınav"
            ) {
                ExamField(examName, { examName = it }, "Sınav adı")
                ExamField(folderName, { folderName = it }, "Klasör (isteğe bağlı)")
                Box(modifier = Modifier.fillMaxWidth()) {
                    ProductSelectField(
                        label = "Okul",
                        value = schoolName.ifBlank { "Okul seç" },
                        onClick = { schoolMenuOpen = true }
                    )
                    DropdownMenu(
                        expanded = schoolMenuOpen,
                        onDismissRequest = { schoolMenuOpen = false }
                    ) {
                        schoolOptions.forEach { school ->
                            DropdownMenuItem(
                                text = { Text(school, style = MaterialTheme.typography.bodySmall) },
                                onClick = {
                                    schoolName = school
                                    schoolMenuOpen = false
                                }
                            )
                        }
                    }
                }
                Text(
                    "Katılımcı sınıfları seçince okul kendiliğinden belirlenir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ProductSelectField(
                    label = "Tarih",
                    value = dateText,
                    onClick = ::openDatePicker
                )
            }

            ProductSettingsSection(
                title = "Form"
            ) {
                ProductSegmentedChoice(
                    options = ExamStructureMode.entries.map { it to it.title },
                    selected = structureMode,
                    enabled = !templateLocked,
                    onSelect = ::setStructureMode
                )

                if (templateLocked) {
                    Text(
                        "Kağıt okunduğu için form artık değiştirilemez.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    ProductSelectField(
                        label = "Optik form, ${compatibleOptions.size} uygun seçenek",
                        value = selectedTemplate.name,
                        enabled = !templateLocked,
                        onClick = {
                            refreshTemplateOptions()
                            templateMenuOpen = true
                        }
                    )
                    DropdownMenu(
                        modifier = Modifier.heightIn(max = 340.dp),
                        expanded = templateMenuOpen,
                        onDismissRequest = { templateMenuOpen = false }
                    ) {
                        compatibleOptions.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(option.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            templateMeta(option),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                onClick = {
                                    selectedTemplate = option
                                    val suggested = defaultScoringTypeFor(option, structureMode)
                                    if (suggested in allowedScoringTypes) applyScoringType(suggested)
                                    if (option.printed || option.selection.source != ActiveTemplateSource.DESIGNER_DOCUMENT) personalizedFormsEnabled = false
                                    templateMenuOpen = false
                                }
                            )
                        }
                    }
                }

                if (singleSubjectExam) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        ProductSelectField(
                            label = "Ders",
                            value = subjectName.ifBlank { "Ders seç" },
                            onClick = { subjectMenuOpen = true }
                        )
                        DropdownMenu(
                            modifier = Modifier.heightIn(max = 320.dp),
                            expanded = subjectMenuOpen,
                            onDismissRequest = { subjectMenuOpen = false }
                        ) {
                            if (subjectOptions.isEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Ayarlar > Dersler bölümünden ders ekleyin") },
                                    enabled = false,
                                    onClick = {}
                                )
                            } else {
                                subjectOptions.forEach { subject ->
                                    DropdownMenuItem(
                                        text = { Text(subject, style = MaterialTheme.typography.bodySmall) },
                                        onClick = {
                                            subjectName = subject
                                            subjectMenuOpen = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        "Dersler, seçtiğin formdaki soru gruplarından gelir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    ProductSelectField("Kitapçık sayısı", "$bookletCount kitapçık") { bookletMenuOpen = true }
                    DropdownMenu(
                        expanded = bookletMenuOpen,
                        onDismissRequest = { bookletMenuOpen = false }
                    ) {
                        (1..8).forEach { count ->
                            DropdownMenuItem(
                                text = { Text("$count kitapçık") },
                                onClick = { bookletCount = count; bookletMenuOpen = false }
                            )
                        }
                    }
                }
            }

            ProductSettingsSection(
                title = "Puanlama"
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    ProductSelectField("Puanlama türü", scoringTypeLabel(scoringType)) { scoringTypeMenuOpen = true }
                    DropdownMenu(
                        expanded = scoringTypeMenuOpen,
                        onDismissRequest = { scoringTypeMenuOpen = false }
                    ) {
                        allowedScoringTypes.forEach { type ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(scoringTypeLabel(type), style = MaterialTheme.typography.bodySmall)
                                        Text(scoringTypeDescription(type), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                },
                                onClick = { applyScoringType(type); scoringTypeMenuOpen = false }
                            )
                        }
                    }
                }

                if (officialMebScoring) {
                    ProductNotice("MEB 2026 kuralı uygulanır: 3 yanlış 1 doğruyu götürür, puan ders katsayılarıyla 100–500 arasında hesaplanır.")
                    if (missingTests.isNotEmpty()) {
                        ProductNotice(
                            "Formda bu dersler bulunamadı: ${missingTests.joinToString(", ")}. Puan hesaplanmaz, yalnız netler görünür. " +
                                if (templateLocked) "Başka bir puanlama türü seçebilirsin." else "Formdaki ders adlarını düzelt veya başka bir puanlama türü seç.",
                            tone = ProductBadgeTone.ORANGE
                        )
                    }
                } else {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        ProductSelectField("Sonuç gösterimi", scoreModeLabel(scoreMode)) { scoreModeMenuOpen = true }
                        DropdownMenu(expanded = scoreModeMenuOpen, onDismissRequest = { scoreModeMenuOpen = false }) {
                            ExamScoreMode.entries.forEach { mode ->
                                DropdownMenuItem(text = { Text(scoreModeLabel(mode)) }, onClick = { scoreMode = mode; scoreModeMenuOpen = false })
                            }
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth()) {
                        ProductSelectField("Yanlış cevaplar", wrongPolicyLabel(wrongPolicy)) { wrongMenuOpen = true }
                        DropdownMenu(expanded = wrongMenuOpen, onDismissRequest = { wrongMenuOpen = false }) {
                            WrongAnswerPolicy.entries.forEach { policy ->
                                DropdownMenuItem(text = { Text(wrongPolicyLabel(policy)) }, onClick = { wrongPolicy = policy; wrongMenuOpen = false })
                            }
                        }
                    }

                    if (scoringType == ExamScoringType.CUSTOM) {
                        ExamField(customWrongDivisorText, { customWrongDivisorText = it }, "Kaç yanlış bir doğruyu götürür?")
                        if (scoreMode == ExamScoreMode.SCALED && customLessonOptions.size > 1) {
                            ProductPanel(modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Ders ağırlıkları", style = MaterialTheme.typography.titleSmall)
                                    customLessonOptions.forEach { lesson ->
                                        ExamField(
                                            customLessonWeightTexts[lesson.id] ?: "1",
                                            { value -> customLessonWeightTexts = customLessonWeightTexts + (lesson.id to value) },
                                            "${lesson.name} ağırlığı"
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (scoreMode == ExamScoreMode.SCALED) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.weight(1f)) { ExamField(minimumScoreText, { minimumScoreText = it }, "Taban puan") }
                            Box(Modifier.weight(1f)) { ExamField(maximumScoreText, { maximumScoreText = it }, "Tavan puan") }
                        }
                    }
                }
            }

            ProductSettingsSection(
                title = "Katılımcılar",
                description = "Seçersen kağıdı okunmayan öğrencileri de görürsün. Boş bırakabilirsin."
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    ProductSelectField(
                        "Sınıflar",
                        if (selectedClasses.isEmpty()) "Sınıf seç" else selectedClasses.sortedWith(TurkishText.CLASS_ORDER).joinToString(", ")
                    ) { classMenuOpen = true }
                    DropdownMenu(
                        modifier = Modifier.heightIn(max = 320.dp),
                        expanded = classMenuOpen,
                        onDismissRequest = { classMenuOpen = false }
                    ) {
                        if (classNames.isEmpty()) {
                            DropdownMenuItem(text = { Text("Önce öğrenci içe aktarın") }, enabled = false, onClick = {})
                        } else {
                            classNames.forEach { className ->
                                val count = roster.count { it.className == className }
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(checked = className in selectedClasses, onCheckedChange = null)
                                            Text("$className, $count öğrenci", style = MaterialTheme.typography.bodySmall)
                                        }
                                    },
                                    onClick = {
                                        val nextClasses = if (className in selectedClasses) selectedClasses - className else selectedClasses + className
                                        selectedClasses = nextClasses
                                        applyAutomaticSchool(nextClasses, selectedStudentKeys)
                                    }
                                )
                            }
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    ProductSelectField(
                        "Tek tek öğrenciler",
                        if (selectedStudentKeys.isEmpty()) "Öğrenci seç" else "${selectedStudentKeys.size} öğrenci seçildi"
                    ) { studentMenuOpen = true }
                    DropdownMenu(
                        modifier = Modifier.heightIn(max = 360.dp),
                        expanded = studentMenuOpen,
                        onDismissRequest = { studentMenuOpen = false }
                    ) {
                        if (roster.isEmpty()) {
                            DropdownMenuItem(text = { Text("Önce öğrenci içe aktarın") }, enabled = false, onClick = {})
                        } else {
                            roster.forEach { student ->
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(checked = student.identityKey in selectedStudentKeys, onCheckedChange = null)
                                            Column {
                                                Text(student.fullName, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(
                                                    "${student.className}  ${student.studentNumber}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        val nextStudentKeys = if (student.identityKey in selectedStudentKeys) {
                                            selectedStudentKeys - student.identityKey
                                        } else selectedStudentKeys + student.identityKey
                                        selectedStudentKeys = nextStudentKeys
                                        applyAutomaticSchool(selectedClasses, nextStudentKeys)
                                    }
                                )
                            }
                        }
                    }
                }

                if (selectedParticipants.isNotEmpty()) {
                    Text("Sınava ${selectedParticipants.size} öğrenci girecek", style = MaterialTheme.typography.titleSmall)
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text("Öğrenciye özel form", style = MaterialTheme.typography.titleSmall)
                        Text(
                            when {
                                selectedTemplate.printed -> "Bu form hazır basılı gelir, üzerine ad basılmaz."
                                !designerBackedForm -> "Form editöründe hazırlanmış bir form seç."
                                selectedParticipants.isEmpty() -> "Önce sınıf veya öğrenci seç."
                                else -> "Ad, sınıf ve numara forma basılır."
                            },
                            fontSize = OptikTextSize.micro,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = personalizedFormsEnabled,
                        onCheckedChange = { personalizedFormsEnabled = it },
                        enabled = designerBackedForm && selectedParticipants.isNotEmpty()
                    )
                }
            }

            if (status.isNotBlank()) ProductNotice(status, tone = ProductBadgeTone.RED)
        }
    }
}

@Composable
private fun ExamField(value: String, onValueChange: (String) -> Unit, label: String) {
    ProductTextField(
        modifier = Modifier.fillMaxWidth(),
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true
    )
}

private fun templateCompatible(templateMode: DesignerExamMode, selected: ExamStructureMode): Boolean = when (templateMode) {
    DesignerExamMode.UNSPECIFIED -> true
    DesignerExamMode.SINGLE_LESSON -> selected == ExamStructureMode.SINGLE
    DesignerExamMode.MULTI_LESSON -> selected == ExamStructureMode.MULTI
}

private fun templateMeta(option: ExamTemplateOption): String {
    val mode = when (option.examMode) {
        DesignerExamMode.SINGLE_LESSON -> "Tek ders"
        DesignerExamMode.MULTI_LESSON -> "Çoklu ders"
        DesignerExamMode.UNSPECIFIED -> "Her iki yapıyla uyumlu"
    }
    val preset = option.examPreset.takeUnless { it == DesignerExamPreset.CUSTOM }?.displayName
    return listOfNotNull("Hazır basılı".takeIf { option.printed }, mode, preset).joinToString(", ")
}

/** [required] is the form an existing exam already uses; it is offered even when a newer version exists. */
private fun loadExamTemplateOptions(
    context: android.content.Context,
    required: ActiveTemplateSelection?
): List<ExamTemplateOption> {
    val hiddenReadyKeys = ReadyTemplateVisibilityRepository(context).hiddenKeys()
    val visibleStarters = DesignerStarterTemplates.all().filterNot { document ->
        ReadyTemplateVisibilityRepository.starterKey(document.id, document.version) in hiddenReadyKeys
    }
    val savedDocuments = FileDesignerDocumentRepository(context).list()
    val latestDesignerDocuments = (visibleStarters + savedDocuments)
        .groupBy { it.id }
        .values
        .mapNotNull { versions -> versions.maxByOrNull { it.version } }
        .sortedBy { it.name.lowercase(Locale.forLanguageTag("tr-TR")) }

    val designerOptions = latestDesignerDocuments.map { document ->
        ExamTemplateOption(
            name = document.name,
            selection = ActiveTemplateSelection(
                source = ActiveTemplateSource.DESIGNER_DOCUMENT,
                templateId = document.id,
                templateVersion = document.version
            ),
            examMode = document.formSpec.examMode,
            examPreset = document.formSpec.examPreset,
            printed = document.isBought,
            lgsLessons = OfficialTests.hasLgsTests(document)
        )
    }

    val defaultKey = ReadyTemplateVisibilityRepository.defaultKey(
        ActiveOmrTemplateDefaults.selection.templateId,
        ActiveOmrTemplateDefaults.selection.templateVersion
    )
    val defaultOptions = if (defaultKey !in hiddenReadyKeys) {
        listOf(ExamTemplateOption(ActiveOmrTemplateDefaults.displayName, ActiveOmrTemplateDefaults.selection))
    } else emptyList()

    val available = (defaultOptions + designerOptions).ifEmpty {
        listOf(ExamTemplateOption(ActiveOmrTemplateDefaults.displayName, ActiveOmrTemplateDefaults.selection))
    }
    if (required == null || available.any { it.selection == required }) return available
    val document = (savedDocuments + DesignerStarterTemplates.all()).firstOrNull {
        it.id == required.templateId && it.version == required.templateVersion
    }
    return listOf(
        ExamTemplateOption(
            name = "${document?.name ?: required.templateId} · bu sınavın formu (v${required.templateVersion})",
            selection = required,
            examMode = document?.formSpec?.examMode ?: DesignerExamMode.UNSPECIFIED,
            examPreset = document?.formSpec?.examPreset ?: DesignerExamPreset.CUSTOM,
            printed = document?.isBought == true,
            lgsLessons = document?.let(OfficialTests::hasLgsTests) == true
        )
    ) + available
}

private fun loadDesignerForm(context: android.content.Context, selection: ActiveTemplateSelection): DesignerDocument? {
    if (selection.source != ActiveTemplateSource.DESIGNER_DOCUMENT) return null
    return FileDesignerDocumentRepository(context).load(selection.templateId, selection.templateVersion)
        ?: DesignerStarterTemplates.all().firstOrNull {
            it.id == selection.templateId && it.version == selection.templateVersion
        }
}

private fun loadScoringLessonOptions(
    context: android.content.Context,
    selection: ActiveTemplateSelection
): List<ScoringLessonOption> {
    val document = loadDesignerForm(context, selection) ?: return emptyList()
    val options = linkedMapOf<String, ScoringLessonOption>()
    document.components.filterIsInstance<QuestionGroupComponent>().forEach { component ->
        val id = component.questionIdPrefix.trim().ifBlank { "genel" }
        val rawLabel = component.label.trim()
        val generic = rawLabel.isBlank() || rawLabel.equals("Ders", ignoreCase = true) ||
            Regex("^Ders\\s+\\d+$", RegexOption.IGNORE_CASE).matches(rawLabel)
        val name = when {
            id == "genel" && generic -> "Genel"
            !generic -> rawLabel
            else -> humanizeScoringLessonId(id)
        }
        options.putIfAbsent(id, ScoringLessonOption(id, name))
    }
    return options.values.toList()
}

private fun humanizeScoringLessonId(id: String): String = id
    .replace('-', ' ')
    .replace('_', ' ')
    .split(' ')
    .filter { it.isNotBlank() }
    .joinToString(" ") { word -> word.replaceFirstChar { it.titlecase(Locale.forLanguageTag("tr-TR")) } }
    .ifBlank { id }

private fun defaultScoringTypeFor(option: ExamTemplateOption, structure: ExamStructureMode): ExamScoringType {
    if (structure == ExamStructureMode.SINGLE) return ExamScoringType.SINGLE_SUBJECT
    return when (option.examPreset) {
        DesignerExamPreset.LGS -> ExamScoringType.LGS
        DesignerExamPreset.SCHOLARSHIP -> ExamScoringType.IOKBS
        else -> if (option.lgsLessons) ExamScoringType.LGS else ExamScoringType.NORMAL
    }
}

private fun isOfficialMebType(type: ExamScoringType): Boolean =
    type == ExamScoringType.LGS || type == ExamScoringType.IOKBS

private fun scoringTypeLabel(type: ExamScoringType): String = when (type) {
    ExamScoringType.NORMAL -> "Normal"
    ExamScoringType.SINGLE_SUBJECT -> "Tek Ders"
    ExamScoringType.LGS -> "LGS"
    ExamScoringType.IOKBS -> "İOKBS / Bursluluk"
    ExamScoringType.CUSTOM -> "Özel Puanlama"
}

private fun scoringTypeDescription(type: ExamScoringType): String = when (type) {
    ExamScoringType.NORMAL -> "Net veya seçilen puan aralığı"
    ExamScoringType.SINGLE_SUBJECT -> "Tek ders için net / puan"
    ExamScoringType.LGS -> "MEB yöntemi · 3 yanlış · 100–500"
    ExamScoringType.IOKBS -> "MEB yöntemi · 100–500"
    ExamScoringType.CUSTOM -> "Özel yanlış oranı, puan aralığı ve ders ağırlıkları"
}

private fun scoreModeLabel(mode: ExamScoreMode): String = when (mode) {
    ExamScoreMode.RAW_NET -> "Net olarak göster"
    ExamScoreMode.SCALED -> "Puan aralığına dönüştür"
}

private val ExamDateFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.forLanguageTag("tr-TR"))

private fun todayText(): String = LocalDate.now().format(ExamDateFormatter)

private fun formatExamEditorDate(epochDay: Long): String =
    runCatching { LocalDate.ofEpochDay(epochDay).format(ExamDateFormatter) }.getOrDefault(todayText())

private fun parseExamDate(value: String): LocalDate? = try {
    LocalDate.parse(value.trim(), ExamDateFormatter)
} catch (_: DateTimeParseException) {
    null
}

private fun parseScoreNumber(value: String): Double? =
    value.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

private fun editableNumber(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else value.toString().replace('.', ',')

private fun wrongPolicyLabel(policy: WrongAnswerPolicy): String = when (policy) {
    WrongAnswerPolicy.KEEP_AS_IS -> "Olduğu gibi bırak"
    WrongAnswerPolicy.FOUR_WRONG_ONE_CORRECT -> "4 yanlış 1 doğruyu götürsün"
    WrongAnswerPolicy.THREE_WRONG_ONE_CORRECT -> "3 yanlış 1 doğruyu götürsün"
}

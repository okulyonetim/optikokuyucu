package com.okulyonetim.optikokuyucu.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.okulyonetim.optikokuyucu.omr.diagnostics.OmrSelfTestResult
import com.okulyonetim.optikokuyucu.school.SchoolPortalManager
import com.okulyonetim.optikokuyucu.settings.AppSettingsRepository
import com.okulyonetim.optikokuyucu.settings.AppThemeMode
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing

private enum class RootDestination {
    HOME,
    EXAMS,
    NEW_EXAM,
    EXAM_DETAIL,
    EXAM_SCANNER,
    EXAM_GALLERY_BATCH,
    STUDENT_PAPER,
    REPORT_BUILDER,
    PARENT_RESULT_SHARE,
    MINI_ANSWER_KEY,
    STUDENTS,
    SETTINGS,
    OCR,
    ACTIVE_TEMPLATE,
    DESIGNER
}

@Composable
fun OmrRootScreen(
    openCvReady: Boolean,
    selfTest: OmrSelfTestResult
) {
    var destination by rememberSaveable { mutableStateOf(RootDestination.HOME) }
    var selectedExamId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedScanRecordId by rememberSaveable { mutableStateOf<String?>(null) }
    // "Geri" her zaman gelinen sayfaya döner.
    var examReturnDestination by rememberSaveable { mutableStateOf(RootDestination.EXAMS) }
    var paperReturnDestination by rememberSaveable { mutableStateOf(RootDestination.EXAM_DETAIL) }
    var reportReturnDestination by rememberSaveable { mutableStateOf(RootDestination.HOME) }
    var refreshGeneration by rememberSaveable { mutableIntStateOf(0) }
    val portalContext = LocalContext.current.applicationContext
    val refreshPage: () -> Unit = {
        SchoolPortalManager.get(portalContext).expireLists()
        refreshGeneration++
    }

    fun openExam(examId: String, returnTo: RootDestination) {
        selectedExamId = examId
        selectedScanRecordId = null
        examReturnDestination = returnTo
        destination = RootDestination.EXAM_DETAIL
    }

    fun openPaper(scanRecordId: String, returnTo: RootDestination) {
        selectedScanRecordId = scanRecordId
        paperReturnDestination = returnTo
        destination = RootDestination.STUDENT_PAPER
    }

    val pages = rememberSaveableStateHolder()
    // Sınavdan çıkınca aynı sınav bir dahaki sefere yine ilk sekmesinden açılır.
    LaunchedEffect(destination) {
        if (destination.toProductTabOrNull() != null) selectedExamId?.let { pages.removeState(examPageKey(it)) }
    }

    if (destination != RootDestination.HOME) {
        BackHandler {
            destination = when (destination) {
                RootDestination.NEW_EXAM -> RootDestination.EXAMS
                RootDestination.EXAM_DETAIL -> examReturnDestination
                RootDestination.STUDENT_PAPER -> paperReturnDestination
                RootDestination.EXAM_SCANNER,
                RootDestination.EXAM_GALLERY_BATCH -> RootDestination.EXAM_DETAIL

                RootDestination.REPORT_BUILDER -> reportReturnDestination
                RootDestination.PARENT_RESULT_SHARE -> RootDestination.REPORT_BUILDER
                RootDestination.DESIGNER -> RootDestination.ACTIVE_TEMPLATE

                RootDestination.EXAMS,
                RootDestination.STUDENTS,
                RootDestination.SETTINGS,
                RootDestination.MINI_ANSWER_KEY,
                RootDestination.OCR,
                RootDestination.ACTIVE_TEMPLATE,
                RootDestination.HOME -> RootDestination.HOME
            }
        }
    }

    OptikProductTheme {
        val rootTab = destination.toProductTabOrNull()
        if (rootTab != null) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    ProductBottomBar(
                        selected = rootTab,
                        onSelect = { tab -> destination = tab.toRootDestination() }
                    )
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                        .imePadding()
                ) {
                    AppPullToRefresh(
                        enabled = destination.supportsPullRefresh(),
                        onRefresh = refreshPage
                    ) {
                        KeptPage(pages, destination.name, refreshGeneration) {
                            when (destination) {
                                RootDestination.HOME -> ProductHomeScreen(
                                    onNewExam = { destination = RootDestination.NEW_EXAM },
                                    onOpenReportBuilder = {
                                        selectedExamId = null
                                        reportReturnDestination = RootDestination.HOME
                                        destination = RootDestination.REPORT_BUILDER
                                    },
                                    onOpenMiniAnswerKey = { destination = RootDestination.MINI_ANSWER_KEY },
                                    onOpenOcr = { destination = RootDestination.OCR },
                                    onOpenExams = { destination = RootDestination.EXAMS },
                                    onOpenExam = { openExam(it, returnTo = RootDestination.HOME) },
                                    onScanExam = {
                                        openExam(it, returnTo = RootDestination.HOME)
                                        destination = RootDestination.EXAM_SCANNER
                                    }
                                )

                                RootDestination.EXAMS -> ExamListScreen(
                                    onNewExam = { destination = RootDestination.NEW_EXAM },
                                    onOpenExam = { openExam(it, returnTo = RootDestination.EXAMS) }
                                )

                                RootDestination.STUDENTS -> StudentRosterScreen(
                                    onOpenPaper = { examId, scanRecordId ->
                                        selectedExamId = examId
                                        openPaper(scanRecordId, returnTo = RootDestination.STUDENTS)
                                    }
                                )

                                RootDestination.ACTIVE_TEMPLATE -> ActiveTemplateScreen(
                                    onCreateForm = { destination = RootDestination.DESIGNER }
                                )

                                RootDestination.SETTINGS -> RootSettingsScreen()

                                else -> Unit
                            }
                        }
                    }
                }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize().then(destination.bottomInsets())) {
                AppPullToRefresh(
                    enabled = destination.supportsPullRefresh(),
                    onRefresh = refreshPage
                ) {
                    val examId = selectedExamId
                    // The exam page reloads itself; the open tab and the search stay as they are.
                    val generation = if (destination == RootDestination.EXAM_DETAIL) 0 else refreshGeneration
                    KeptPage(
                        pages = pages.takeIf { destination == RootDestination.EXAM_DETAIL },
                        name = if (destination == RootDestination.EXAM_DETAIL && examId != null) examPageKey(examId) else destination.name,
                        generation = generation
                    ) {
                        when (destination) {
                            RootDestination.NEW_EXAM -> NewExamScreen(
                                onBack = { destination = RootDestination.EXAMS },
                                onSaved = { openExam(it, returnTo = RootDestination.EXAMS) }
                            )

                            RootDestination.EXAM_DETAIL -> {
                                if (examId == null) {
                                    destination = RootDestination.EXAMS
                                } else {
                                    ExamDetailScreen(
                                        examId = examId,
                                        refreshGeneration = refreshGeneration,
                                        onBack = {
                                            selectedScanRecordId = null
                                            destination = examReturnDestination
                                        },
                                        onScan = { destination = RootDestination.EXAM_SCANNER },
                                        onOpenPaper = { openPaper(it, returnTo = RootDestination.EXAM_DETAIL) },
                                        onOpenReports = {
                                            reportReturnDestination = RootDestination.EXAM_DETAIL
                                            destination = RootDestination.REPORT_BUILDER
                                        }
                                    )
                                }
                            }

                            RootDestination.EXAM_SCANNER -> {
                                if (examId == null) {
                                    destination = RootDestination.EXAMS
                                } else {
                                    ExamScannerScreen(
                                        examId = examId,
                                        openCvReady = openCvReady,
                                        selfTest = selfTest,
                                        onBack = { destination = RootDestination.EXAM_DETAIL },
                                        onOpenGalleryBatch = { destination = RootDestination.EXAM_GALLERY_BATCH }
                                    )
                                }
                            }

                            RootDestination.EXAM_GALLERY_BATCH -> {
                                if (examId == null) {
                                    destination = RootDestination.EXAMS
                                } else {
                                    ExamGalleryBatchScreen(
                                        examId = examId,
                                        openCvReady = openCvReady,
                                        onBack = { destination = RootDestination.EXAM_DETAIL }
                                    )
                                }
                            }

                            RootDestination.STUDENT_PAPER -> {
                                val scanRecordId = selectedScanRecordId
                                if (examId == null || scanRecordId == null) {
                                    destination = RootDestination.EXAM_DETAIL
                                } else {
                                    StudentPaperDetailScreen(
                                        examId = examId,
                                        scanRecordId = scanRecordId,
                                        onBack = { destination = paperReturnDestination }
                                    )
                                }
                            }

                            RootDestination.REPORT_BUILDER -> ReportBuilderScreen(
                                initialExamId = selectedExamId,
                                onBack = { destination = reportReturnDestination },
                                onExamChanged = { selectedExamId = it },
                                onShareParents = { examId ->
                                    selectedExamId = examId
                                    destination = RootDestination.PARENT_RESULT_SHARE
                                }
                            )

                            RootDestination.PARENT_RESULT_SHARE -> {
                                if (examId == null) {
                                    destination = RootDestination.REPORT_BUILDER
                                } else {
                                    ParentResultShareScreen(
                                        examId = examId,
                                        onBack = { destination = RootDestination.REPORT_BUILDER }
                                    )
                                }
                            }

                            RootDestination.MINI_ANSWER_KEY -> MiniAnswerKeyScreen(
                                onBack = { destination = RootDestination.HOME }
                            )

                            RootDestination.OCR -> OcrWorkspaceScreen(
                                onBack = { destination = RootDestination.HOME }
                            )

                            RootDestination.DESIGNER -> StructuredOmrDesignerScreen(
                                openCvReady = openCvReady,
                                onBack = { destination = RootDestination.ACTIVE_TEMPLATE }
                            )

                            RootDestination.ACTIVE_TEMPLATE,
                            RootDestination.HOME,
                            RootDestination.EXAMS,
                            RootDestination.STUDENTS,
                            RootDestination.SETTINGS -> Unit
                        }
                    }
                }
            }
        }
    }
}

private fun examPageKey(examId: String) = "sinav-$examId"

/**
 * A page that remembers its tab, search and place in the list while another page is open in front of
 * it. Without [pages] it starts afresh each time. Pulling down to refresh builds it anew.
 */
@Composable
private fun KeptPage(pages: SaveableStateHolder?, name: String, generation: Int, content: @Composable () -> Unit) {
    if (pages == null) key(name, generation) { content() }
    else pages.SaveableStateProvider(name) { key(generation) { content() } }
}

/**
 * Kaydırılan sayfaların son düğmesi telefonun gezinme çubuğunun altında kalmasın. Scaffold kullanan
 * sayfalar ve form editörü bu boşluğu kendileri verir, kamera ise ekranı kaplar.
 */
@Composable
private fun RootDestination.bottomInsets(): Modifier = when (this) {
    RootDestination.REPORT_BUILDER,
    RootDestination.PARENT_RESULT_SHARE,
    RootDestination.MINI_ANSWER_KEY,
    RootDestination.OCR -> Modifier.navigationBarsPadding().imePadding()

    RootDestination.NEW_EXAM,
    RootDestination.EXAM_DETAIL,
    RootDestination.STUDENT_PAPER -> Modifier.imePadding()

    else -> Modifier
}

private fun RootDestination.supportsPullRefresh(): Boolean = when (this) {
    RootDestination.HOME,
    RootDestination.EXAMS,
    RootDestination.EXAM_DETAIL,
    RootDestination.STUDENT_PAPER,
    RootDestination.REPORT_BUILDER,
    RootDestination.PARENT_RESULT_SHARE,
    RootDestination.MINI_ANSWER_KEY,
    RootDestination.STUDENTS,
    RootDestination.SETTINGS,
    RootDestination.OCR,
    RootDestination.ACTIVE_TEMPLATE -> true

    RootDestination.NEW_EXAM,
    RootDestination.EXAM_SCANNER,
    RootDestination.EXAM_GALLERY_BATCH,
    RootDestination.DESIGNER -> false
}

private fun RootDestination.toProductTabOrNull(): ProductTab? = when (this) {
    RootDestination.HOME -> ProductTab.HOME
    RootDestination.EXAMS -> ProductTab.EXAMS
    RootDestination.STUDENTS -> ProductTab.STUDENTS
    RootDestination.ACTIVE_TEMPLATE -> ProductTab.FORMS
    RootDestination.SETTINGS -> ProductTab.SETTINGS
    else -> null
}

private fun ProductTab.toRootDestination(): RootDestination = when (this) {
    ProductTab.HOME -> RootDestination.HOME
    ProductTab.EXAMS -> RootDestination.EXAMS
    ProductTab.STUDENTS -> RootDestination.STUDENTS
    ProductTab.FORMS -> RootDestination.ACTIVE_TEMPLATE
    ProductTab.SETTINGS -> RootDestination.SETTINGS
}

@Composable
private fun RootSettingsScreen() {
    val context = LocalContext.current
    val settingsRepository = remember(context) { AppSettingsRepository(context.applicationContext) }
    val schoolName = settingsRepository.load().schoolName
    val linkedAccount = LocalSchoolAccount.current

    Column(modifier = Modifier.fillMaxSize()) {
        ProductTopBar(title = "Ayarlar")
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = OptikSpacing.page, end = OptikSpacing.page, bottom = OptikSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
        ) {
            item { AppearanceSettingsCard() }
            item { SchoolAccountSettingsCard() }
            item {
                ProductSettingsSection(title = "Okul") {
                    Text(schoolName.ifBlank { "Okul adı henüz gelmedi" }, style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (linkedAccount != null) "Okul adı, bağlı Okul Yönetim hesabından gelir."
                        else "Okul Yönetim hesabını bağlayınca okul adı kendiliğinden gelir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item { SettingsSubjectsCard(settingsRepository) }
            item { BackupSettingsCard() }
            item { AppUpdateSettingsCard() }
        }
    }
}

@Composable
private fun AppearanceSettingsCard() {
    val controller = LocalProductThemeController.current ?: return
    ProductSettingsSection(title = "Görünüm") {
        ProductSegmentedChoice(
            options = listOf(AppThemeMode.SYSTEM to "Telefonla aynı", AppThemeMode.LIGHT to "Açık", AppThemeMode.DARK to "Koyu"),
            selected = controller.mode,
            onSelect = controller::setMode
        )
    }
}

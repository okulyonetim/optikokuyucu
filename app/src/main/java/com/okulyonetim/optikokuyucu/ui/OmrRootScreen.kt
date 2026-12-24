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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.okulyonetim.optikokuyucu.omr.diagnostics.OmrSelfTestResult
import com.okulyonetim.optikokuyucu.school.SchoolPortalManager
import com.okulyonetim.optikokuyucu.settings.AppSettingsRepository
import com.okulyonetim.optikokuyucu.settings.AppThemeMode
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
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
    TOOLS,
    SCANNER,
    RESULTS,
    ANSWER_KEYS,
    OCR,
    ACTIVE_TEMPLATE,
    DESIGNER,
    ADVANCED_DESIGNER
}

@Composable
fun OmrRootScreen(
    openCvReady: Boolean,
    selfTest: OmrSelfTestResult
) {
    var destination by rememberSaveable { mutableStateOf(RootDestination.HOME) }
    var selectedExamId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedScanRecordId by rememberSaveable { mutableStateOf<String?>(null) }
    var formsReturnDestination by rememberSaveable { mutableStateOf(RootDestination.HOME) }
    var designerReturnDestination by rememberSaveable { mutableStateOf(RootDestination.ACTIVE_TEMPLATE) }
    var reportReturnDestination by rememberSaveable { mutableStateOf(RootDestination.HOME) }
    var ocrReturnDestination by rememberSaveable { mutableStateOf(RootDestination.TOOLS) }
    var refreshGeneration by rememberSaveable { mutableStateOf(0) }
    val portalContext = LocalContext.current.applicationContext
    val refreshPage: () -> Unit = {
        SchoolPortalManager.get(portalContext).expireLists()
        refreshGeneration++
    }

    fun openForms(returnTo: RootDestination) {
        formsReturnDestination = returnTo
        destination = RootDestination.ACTIVE_TEMPLATE
    }

    fun openDesigner(returnTo: RootDestination) {
        designerReturnDestination = returnTo
        destination = RootDestination.DESIGNER
    }

    fun openOcr(returnTo: RootDestination) {
        ocrReturnDestination = returnTo
        destination = RootDestination.OCR
    }

    if (destination != RootDestination.HOME) {
        BackHandler {
            destination = when (destination) {
                RootDestination.NEW_EXAM -> RootDestination.EXAMS
                RootDestination.EXAMS,
                RootDestination.SCANNER,
                RootDestination.RESULTS,
                RootDestination.STUDENTS,
                RootDestination.SETTINGS,
                RootDestination.MINI_ANSWER_KEY -> RootDestination.HOME

                RootDestination.EXAM_DETAIL,
                RootDestination.TOOLS -> RootDestination.EXAMS

                RootDestination.EXAM_SCANNER,
                RootDestination.EXAM_GALLERY_BATCH,
                RootDestination.STUDENT_PAPER -> RootDestination.EXAM_DETAIL

                RootDestination.REPORT_BUILDER -> reportReturnDestination
                RootDestination.PARENT_RESULT_SHARE -> RootDestination.REPORT_BUILDER

                RootDestination.ANSWER_KEYS -> RootDestination.TOOLS

                RootDestination.OCR -> ocrReturnDestination
                RootDestination.ACTIVE_TEMPLATE -> formsReturnDestination
                RootDestination.DESIGNER -> designerReturnDestination
                RootDestination.ADVANCED_DESIGNER -> RootDestination.DESIGNER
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
                        onSelect = { tab ->
                            if (tab == ProductTab.FORMS) formsReturnDestination = RootDestination.HOME
                            destination = tab.toRootDestination()
                        }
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
                        key(destination, refreshGeneration) {
                            when (destination) {
                                RootDestination.HOME -> ProductHomeScreen(
                                    onNewExam = { destination = RootDestination.NEW_EXAM },
                                    onOpenReportBuilder = {
                                        selectedExamId = null
                                        reportReturnDestination = RootDestination.HOME
                                        destination = RootDestination.REPORT_BUILDER
                                    },
                                    onOpenMiniAnswerKey = { destination = RootDestination.MINI_ANSWER_KEY },
                                    onOpenOcr = { openOcr(RootDestination.HOME) },
                                    onOpenExams = { destination = RootDestination.EXAMS },
                                    onOpenExam = { examId ->
                                        selectedExamId = examId
                                        selectedScanRecordId = null
                                        destination = RootDestination.EXAM_DETAIL
                                    },
                                    onScanExam = { examId ->
                                        selectedExamId = examId
                                        selectedScanRecordId = null
                                        destination = RootDestination.EXAM_SCANNER
                                    }
                                )

                                RootDestination.EXAMS -> ExamListScreen(
                                    onNewExam = { destination = RootDestination.NEW_EXAM },
                                    onOpenExam = { examId ->
                                        selectedExamId = examId
                                        selectedScanRecordId = null
                                        destination = RootDestination.EXAM_DETAIL
                                    },
                                    onOpenTools = { destination = RootDestination.TOOLS }
                                )

                                RootDestination.STUDENTS -> StudentRosterScreen(
                                    onOpenPaper = { examId, scanRecordId ->
                                        selectedExamId = examId
                                        selectedScanRecordId = scanRecordId
                                        destination = RootDestination.STUDENT_PAPER
                                    }
                                )

                                RootDestination.ACTIVE_TEMPLATE -> ActiveTemplateScreen(
                                    onBack = { destination = formsReturnDestination },
                                    onCreateForm = { openDesigner(RootDestination.ACTIVE_TEMPLATE) },
                                    rootTab = true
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
                    key(destination, refreshGeneration) {
                        when (destination) {
                            RootDestination.NEW_EXAM -> NewExamScreen(
                                onBack = { destination = RootDestination.EXAMS },
                                onSaved = { examId ->
                                    selectedExamId = examId
                                    selectedScanRecordId = null
                                    destination = RootDestination.EXAM_DETAIL
                                }
                            )

                            RootDestination.EXAM_DETAIL -> {
                                val examId = selectedExamId
                                if (examId == null) {
                                    destination = RootDestination.EXAMS
                                } else {
                                    ExamDetailScreen(
                                        examId = examId,
                                        onBack = {
                                            selectedScanRecordId = null
                                            destination = RootDestination.EXAMS
                                        },
                                        onScan = { destination = RootDestination.EXAM_SCANNER },
                                        onOpenPaper = { scanRecordId ->
                                            selectedScanRecordId = scanRecordId
                                            destination = RootDestination.STUDENT_PAPER
                                        },
                                        onOpenReports = {
                                            reportReturnDestination = RootDestination.EXAM_DETAIL
                                            destination = RootDestination.REPORT_BUILDER
                                        }
                                    )
                                }
                            }

                            RootDestination.EXAM_SCANNER -> {
                                val examId = selectedExamId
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
                                val examId = selectedExamId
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
                                val examId = selectedExamId
                                val scanRecordId = selectedScanRecordId
                                if (examId == null || scanRecordId == null) {
                                    destination = RootDestination.EXAM_DETAIL
                                } else {
                                    StudentPaperDetailScreen(
                                        examId = examId,
                                        scanRecordId = scanRecordId,
                                        onBack = { destination = RootDestination.EXAM_DETAIL }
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
                                val examId = selectedExamId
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

                            RootDestination.TOOLS -> RootToolsScreen(
                                onBackToExams = { destination = RootDestination.EXAMS },
                                onOpenScanner = { destination = RootDestination.SCANNER },
                                onOpenResults = { destination = RootDestination.RESULTS },
                                onOpenAnswerKeys = { destination = RootDestination.ANSWER_KEYS },
                                onOpenOcr = { openOcr(RootDestination.TOOLS) },
                                onOpenActiveTemplate = { openForms(RootDestination.TOOLS) },
                                onOpenDesigner = { openDesigner(RootDestination.TOOLS) }
                            )

                            RootDestination.SCANNER -> OmrCameraScreen(
                                openCvReady = openCvReady,
                                selfTest = selfTest
                            )

                            RootDestination.RESULTS -> ScanSessionScreen(
                                onBack = { destination = RootDestination.HOME }
                            )

                            RootDestination.ANSWER_KEYS -> AnswerKeyScreen(
                                openCvReady = openCvReady,
                                onBack = { destination = RootDestination.TOOLS }
                            )

                            RootDestination.OCR -> OcrWorkspaceScreen(
                                onBack = { destination = ocrReturnDestination }
                            )

                            RootDestination.ACTIVE_TEMPLATE -> ActiveTemplateScreen(
                                onBack = { destination = formsReturnDestination },
                                onCreateForm = { openDesigner(RootDestination.ACTIVE_TEMPLATE) }
                            )

                            RootDestination.DESIGNER -> StructuredOmrDesignerScreen(
                                openCvReady = openCvReady,
                                onBack = { destination = designerReturnDestination },
                                onOpenAdvanced = { destination = RootDestination.ADVANCED_DESIGNER }
                            )

                            RootDestination.ADVANCED_DESIGNER -> OmrDesignerScreen(
                                openCvReady = openCvReady,
                                selfTest = selfTest,
                                onBack = { destination = RootDestination.DESIGNER }
                            )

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

/**
 * Kaydırılan sayfaların son düğmesi telefonun gezinme çubuğunun altında kalmasın. Scaffold kullanan
 * sayfalar ve form editörü bu boşluğu kendileri verir, kamera ise ekranı kaplar.
 */
@Composable
private fun RootDestination.bottomInsets(): Modifier = when (this) {
    RootDestination.REPORT_BUILDER,
    RootDestination.PARENT_RESULT_SHARE,
    RootDestination.MINI_ANSWER_KEY,
    RootDestination.TOOLS,
    RootDestination.RESULTS,
    RootDestination.ANSWER_KEYS,
    RootDestination.OCR,
    RootDestination.ACTIVE_TEMPLATE -> Modifier.navigationBarsPadding().imePadding()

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
    RootDestination.TOOLS,
    RootDestination.RESULTS,
    RootDestination.ANSWER_KEYS,
    RootDestination.OCR,
    RootDestination.ACTIVE_TEMPLATE -> true

    RootDestination.NEW_EXAM,
    RootDestination.EXAM_SCANNER,
    RootDestination.EXAM_GALLERY_BATCH,
    RootDestination.SCANNER,
    RootDestination.DESIGNER,
    RootDestination.ADVANCED_DESIGNER -> false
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

private class ToolEntry(val icon: ImageVector, val title: String, val description: String, val open: () -> Unit)

@Composable
private fun RootToolsScreen(
    onBackToExams: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenResults: () -> Unit,
    onOpenAnswerKeys: () -> Unit,
    onOpenOcr: () -> Unit,
    onOpenActiveTemplate: () -> Unit,
    onOpenDesigner: () -> Unit
) {
    val tools = listOf(
        ToolEntry(Icons.Rounded.PhotoCamera, "Kamera ile tara", "Aktif formla sınavdan bağımsız okuma", onOpenScanner),
        ToolEntry(Icons.Rounded.BarChart, "Sonuçlar", "Kaydedilen okumalar ve özetleri", onOpenResults),
        ToolEntry(Icons.Rounded.Key, "Cevap anahtarları", "Anahtarları oluştur ve düzenle", onOpenAnswerKeys),
        ToolEntry(Icons.Rounded.DocumentScanner, "Belge oku", "Yazıyı ve tabloyu görüntüden metne çevir", onOpenOcr),
        ToolEntry(Icons.Rounded.RadioButtonChecked, "Optik formlar", "Aktif formu seç, formları yönet", onOpenActiveTemplate),
        ToolEntry(Icons.Rounded.Edit, "Form editörü", "Yeni form oluştur veya yerleşimi düzenle", onOpenDesigner)
    )
    Column(modifier = Modifier.fillMaxSize()) {
        ProductTopBar(title = "Optik araçları", onBack = onBackToExams)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(OptikSpacing.page),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)
        ) {
            itemsIndexed(tools) { index, tool ->
                ProductListRow(
                    title = tool.title,
                    supporting = tool.description,
                    shape = OptikShape.segment(index, tools.size),
                    onClick = tool.open,
                    leading = { ProductIconBadge(tool.icon) }
                )
            }
        }
    }
}

package com.okulyonetim.optikokuyucu.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.okulyonetim.optikokuyucu.exam.BookletItemAnalysis
import com.okulyonetim.optikokuyucu.exam.Exam
import com.okulyonetim.optikokuyucu.exam.ExamPaperDeduplication
import com.okulyonetim.optikokuyucu.exam.ExamPaperLink
import com.okulyonetim.optikokuyucu.exam.ExamPaperResolution
import com.okulyonetim.optikokuyucu.exam.ExamPersonalizedForms
import com.okulyonetim.optikokuyucu.exam.ExamReport
import com.okulyonetim.optikokuyucu.exam.ExamReportRow
import com.okulyonetim.optikokuyucu.exam.ExamReportRowStatus
import com.okulyonetim.optikokuyucu.exam.ExamReviewConfirmationStore
import com.okulyonetim.optikokuyucu.exam.ExamScoringType
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerPdfExporter
import com.okulyonetim.optikokuyucu.omr.designer.DesignerStarterTemplates
import com.okulyonetim.optikokuyucu.omr.designer.FileDesignerDocumentRepository
import com.okulyonetim.optikokuyucu.omr.designer.isBought
import com.okulyonetim.optikokuyucu.omr.designer.pdfProfile
import com.okulyonetim.optikokuyucu.omr.results.ScanRecord
import com.okulyonetim.optikokuyucu.omr.scoring.StoredAnswerKey
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSource
import com.okulyonetim.optikokuyucu.school.CloudDeletion
import com.okulyonetim.optikokuyucu.school.ExamDeletionService
import com.okulyonetim.optikokuyucu.text.TurkishText
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import com.okulyonetim.optikokuyucu.ui.theme.OptikTheme
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ExamDetailTab { PAPERS, REVIEW, KEYS, REPORTS, OUTCOMES }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamDetailScreen(
    examId: String,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onOpenPaper: (String) -> Unit,
    onOpenReports: () -> Unit,
    /** Her artışta sınav yeniden okunur. */
    refreshGeneration: Int = 0
) {
    val context = LocalContext.current
    val feedback = LocalAppFeedback.current
    val appContext = context.applicationContext
    val designerRepository = remember(context) { FileDesignerDocumentRepository(appContext) }
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val worker = remember { Executors.newSingleThreadExecutor() }

    val scope = rememberCoroutineScope()
    val workspaceState = rememberExamWorkspace(examId)
    val confirmations = remember(context) { ExamReviewConfirmationStore(appContext) }
    // Coming back from a paper must return to the list it was opened from.
    var tab by rememberSaveable(examId) { mutableStateOf(ExamDetailTab.PAPERS) }
    var query by rememberSaveable(examId) { mutableStateOf("") }
    var classFilter by rememberSaveable(examId) { mutableStateOf<String?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var editing by rememberSaveable(examId) { mutableStateOf(false) }
    var confirmedRevision by remember { mutableIntStateOf(0) }
    var deleting by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var personalizedBusy by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { worker.shutdown() }
    }

    val personalizedPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val examAtStart = workspaceState.workspace?.exam
        if (uri == null || examAtStart == null) return@rememberLauncherForActivityResult
        val document = runCatching {
            resolveExamDesignerDocument(
                source = examAtStart.templateSelection.source,
                templateId = examAtStart.templateSelection.templateId,
                templateVersion = examAtStart.templateSelection.templateVersion,
                saved = designerRepository.list()
            )
        }.getOrNull()
        val profile = document?.formSpec?.pdfProfile()
        if (document == null || profile == null) {
            status = "Seçili form öğrenciye özel PDF üretimini desteklemiyor."
            return@rememberLauncherForActivityResult
        }

        personalizedBusy = true
        status = "${examAtStart.participants.size} öğrenci için optik formlar hazırlanıyor…"
        worker.execute {
            runCatching {
                context.contentResolver.openOutputStream(uri, "w").use { output ->
                    requireNotNull(output) { "Öğrenci formu PDF çıktı akışı açılamadı." }
                    DesignerPdfExporter.exportBatch(
                        document = document,
                        pages = ExamPersonalizedForms.pages(examAtStart, document),
                        output = output,
                        profile = profile
                    )
                }
            }.onSuccess {
                mainExecutor.execute {
                    personalizedBusy = false
                    status = "${examAtStart.participants.size} öğrenci için kişisel optik form PDF'i oluşturuldu."
                }
            }.onFailure { error ->
                mainExecutor.execute {
                    personalizedBusy = false
                    status = "Öğrenci formları oluşturulamadı: ${error.message ?: error.javaClass.simpleName}"
                }
            }
        }
    }

    val workspace = workspaceState.workspace
    if (workspace == null && !workspaceState.loaded) {
        Column(modifier = Modifier.fillMaxSize()) {
            ProductTopBar(
                title = "Sınav",
                onBack = onBack
            )
            ProductLoadingState("Sınav açılıyor…")
        }
        return
    }
    if (workspace == null) {
        Column(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ProductEmptyState(
                title = "Sınav kaydı bulunamadı",
                body = "Sınav silinmiş veya artık erişilebilir olmayabilir."
            )
            Spacer(Modifier.height(10.dp))
            ProductSecondaryButton(onClick = onBack) { Text("Geri dön") }
        }
        return
    }

    val current = workspace.exam
    val scans = workspace.recordsById
    val examReport = workspace.report

    if (editing) {
        BackHandler { editing = false }
        NewExamScreen(
            examId = examId,
            onBack = { editing = false },
            onSaved = {
                editing = false
                workspaceState.reload()
                status = "Sınav bilgileri güncellendi."
            }
        )
        return
    }

    val personalizedDocument = remember(current.templateSelection, designerRepository) {
        runCatching {
            resolveExamDesignerDocument(
                source = current.templateSelection.source,
                templateId = current.templateSelection.templateId,
                templateVersion = current.templateSelection.templateVersion,
                saved = designerRepository.list()
            )
        }.getOrNull()
    }
    val personalizedReady = current.personalizedFormsEnabled &&
        current.participants.isNotEmpty() &&
        personalizedDocument?.formSpec?.pdfProfile() != null &&
        !personalizedDocument.isBought

    val examRowsByScan = remember(examReport) { examReport.rows.associateBy { it.scanRecordId } }
    val classes = current.papers.map { paperClass(it, scans[it.scanRecordId]) }
        .filter { it.isNotBlank() }
        .distinct()
        .sortedWith(TurkishText.CLASS_ORDER)
    val visiblePapers = current.papers
        .filter { link ->
            val record = scans[link.scanRecordId]
            val name = link.studentName
            val number = paperNumber(link, record)
            val clazz = paperClass(link, record)
            (TurkishText.matches(name, query) ||
                TurkishText.matches(number, query) ||
                TurkishText.matches(clazz, query)) &&
                (classFilter == null || clazz == classFilter)
        }
        .sortedWith(
            compareByDescending<ExamPaperLink> {
                examRowsByScan[it.scanRecordId]?.points ?: Double.NEGATIVE_INFINITY
            }
                .thenByDescending { examRowsByScan[it.scanRecordId]?.net ?: Double.NEGATIVE_INFINITY }
                .thenByDescending { examRowsByScan[it.scanRecordId]?.correct ?: Int.MIN_VALUE }
                .thenBy(TurkishText.ORDER) { it.studentName }
        )
    val answerKeyCount = workspace.keys.count { keyMatchesExam(it, current) }
    val openReviewItems = remember(workspace.review, confirmedRevision) {
        workspace.review.filterNot(confirmations::isConfirmed)
    }
    val unreadParticipants = remember(current) { ExamPaperDeduplication.participantsWithoutPaper(current) }

    fun refresh(message: String = "Sınav yenilendi") {
        workspaceState.reload()
        status = message
    }

    fun deleteExam() {
        deleting = true
        scope.launch {
            // Deleting continues even if this page is closed meanwhile; it must not stop half way.
            val outcome = runCatching {
                withContext(Dispatchers.IO + NonCancellable) { ExamDeletionService(appContext).delete(examId) }
            }
            deleting = false
            outcome.onSuccess { cloud ->
                if (cloud == CloudDeletion.QUEUED) {
                    feedback.warning("Sınav telefondan silindi. Bulut kopyası internet gelince otomatik silinecek.")
                } else {
                    feedback.success("Sınav silindi.")
                }
                onBack()
            }.onFailure { status = "Sınav silinemedi: ${it.message ?: it.javaClass.simpleName}" }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ProductTopBar(
                title = current.name,
                subtitle = formatLongDate(current.examDateEpochDay),
                onBack = onBack,
                actions = { ProductBarAction(Icons.Rounded.MoreVert, "Diğer işlemler", onClick = { menuExpanded = true }) }
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            ProductTabs(
                items = listOf(
                    ProductTabItem(ExamDetailTab.PAPERS, "Kağıtlar"),
                    ProductTabItem(ExamDetailTab.REVIEW, "Kontrol", openReviewItems.size.takeIf { it > 0 }?.toString()),
                    ProductTabItem(ExamDetailTab.KEYS, "Anahtarlar", "!".takeIf { answerKeyCount == 0 }),
                    ProductTabItem(ExamDetailTab.REPORTS, "Raporlar"),
                    ProductTabItem(ExamDetailTab.OUTCOMES, "Kazanımlar")
                ),
                selected = tab,
                onSelect = { tab = it }
            )

            if (status.isNotBlank()) {
                ProductNotice(status, Modifier.padding(horizontal = OptikSpacing.page).padding(top = OptikSpacing.md))
            }

            when (tab) {
                ExamDetailTab.PAPERS -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = OptikSpacing.lg, bottom = OptikSpacing.xl),
                    verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)
                ) {
                    item(key = "durum") {
                        ProductSummaryPanel(Modifier.padding(horizontal = OptikSpacing.page).padding(bottom = OptikSpacing.md)) {
                            ExamReadingProgress(current)
                            ProductHighlightButton("Kağıt oku", onScan, Modifier.fillMaxWidth(), Icons.Rounded.PhotoCamera)
                        }
                    }
                    if (current.papers.isNotEmpty()) {
                        item(key = "arama") {
                            Column(
                                modifier = Modifier.padding(bottom = OptikSpacing.md),
                                verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
                            ) {
                                ProductSearchField(
                                    modifier = Modifier.padding(horizontal = OptikSpacing.page),
                                    value = query,
                                    onValueChange = { query = it },
                                    placeholder = "Öğrenci, numara veya sınıf ara"
                                )
                                if (classes.size > 1) {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = OptikSpacing.page),
                                        horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
                                    ) {
                                        item {
                                            ProductFilterPill("Tümü", current.papers.size, classFilter == null) { classFilter = null }
                                        }
                                        items(classes, key = { it }) { clazz ->
                                            ProductFilterPill(
                                                clazz,
                                                current.papers.count { paperClass(it, scans[it.scanRecordId]) == clazz },
                                                classFilter == clazz
                                            ) { classFilter = clazz }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (visiblePapers.isEmpty()) {
                        item(key = "boş") {
                            ProductEmptyState(
                                title = if (current.papers.isEmpty()) "Okunan kağıtlar burada sıralanır" else "Eşleşen öğrenci bulunamadı",
                                body = if (current.papers.isEmpty()) {
                                    "Kağıt okuya dokunup formları kameraya göster."
                                } else {
                                    "Aramayı veya sınıf seçimini değiştir."
                                }
                            )
                        }
                    } else {
                        itemsIndexed(visiblePapers, key = { _, link -> link.scanRecordId }) { index, link ->
                            ExamPaperRow(
                                link = link,
                                record = scans[link.scanRecordId],
                                reportRow = examRowsByScan[link.scanRecordId],
                                shape = OptikShape.segment(index, visiblePapers.size),
                                onClick = { onOpenPaper(link.scanRecordId) }
                            )
                        }
                    }
                }

                ExamDetailTab.REVIEW -> ExamReviewTab(
                    items = openReviewItems,
                    unread = unreadParticipants,
                    hasParticipants = current.participants.isNotEmpty(),
                    hasPapers = current.papers.isNotEmpty(),
                    onOpenPaper = onOpenPaper,
                    onConfirm = { item ->
                        confirmations.confirm(item)
                        confirmedRevision += 1
                    }
                )

                ExamDetailTab.KEYS -> ExamAnswerKeyEditor(
                    exam = current,
                    openCvReady = true,
                    onChanged = workspaceState::reload
                )

                ExamDetailTab.REPORTS -> ExamReportsTab(
                    report = examReport,
                    itemAnalysis = workspace.itemAnalysis,
                    onOpenReports = onOpenReports
                )

                ExamDetailTab.OUTCOMES -> ExamOutcomesTab(
                    workspace = workspace,
                    onChanged = workspaceState::reload
                )
            }
        }
    }

    if (menuExpanded) {
        ProductActionSheet(title = current.name, onDismiss = { menuExpanded = false }) {
            fun run(action: () -> Unit): () -> Unit = {
                menuExpanded = false
                action()
            }
            ProductSheetAction(Icons.Rounded.Refresh, "Yenile", onClick = run { refresh() })
            ProductSheetAction(
                icon = Icons.Rounded.Badge,
                title = if (personalizedBusy) "Öğrenci formları hazırlanıyor…" else "Öğrenciye özel formlar",
                supporting = if (personalizedDocument?.isBought == true) "Bu sınavın formu hazır basılı gelir."
                else if (current.participants.isEmpty()) "Önce katılımcı sınıfları seç."
                else "${current.participants.size} öğrencinin adı basılı PDF",
                enabled = personalizedReady && !personalizedBusy,
                onClick = run { personalizedPdfLauncher.launch(personalizedFormFileName(current.name)) }
            )
            ProductSheetAction(Icons.Rounded.Edit, "Sınavı düzenle", onClick = run { editing = true })
            ProductSheetAction(Icons.Rounded.DeleteOutline, "Sınavı sil", destructive = true, onClick = run { showDeleteDialog = true })
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Sınavı Sil") },
            text = {
                Text(
                    "${current.name} sınavı, ${current.papers.size} öğrenci kağıdı, kağıt görüntüleri ve cevap " +
                        "anahtarları kalıcı olarak silinecek. Bu işlem geri alınamaz."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !deleting,
                    onClick = {
                        showDeleteDialog = false
                        deleteExam()
                    }
                ) {
                    Text("Sil", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("İptal") }
            }
        )
    }
}

@Composable
private fun ExamPaperRow(
    link: ExamPaperLink,
    record: ScanRecord?,
    reportRow: ExamReportRow?,
    shape: Shape,
    onClick: () -> Unit
) {
    val number = paperNumber(link, record)
    val clazz = paperClass(link, record)
    val name = link.studentName.ifBlank {
        if (number.isBlank()) "İsimsiz öğrenci" else "Öğrenci $number"
    }
    ProductListRow(
        modifier = Modifier.padding(horizontal = OptikSpacing.page),
        title = name,
        supporting = listOf(clazz, number).filter { it.isNotBlank() }.joinToString("  ").ifBlank { "Numarası okunamadı" },
        shape = shape,
        onClick = onClick,
        leading = { ProductInitialBadge(initials(name)) },
        trailing = {
            when {
                record == null -> ProductStatusBadge("Kayıt yok", ProductBadgeTone.RED)
                reportRow == null || reportRow.status == ExamReportRowStatus.NO_ANSWER_KEY ->
                    ProductStatusBadge("Anahtar yok", ProductBadgeTone.ORANGE)
                else -> ExamRowScore(reportRow, confident = reportRow.status == ExamReportRowStatus.SCORED)
            }
        }
    )
}

/** Satır sonundaki sonuç: puan varsa puan ve altında net, yoksa yalnız net. */
@Composable
private fun ExamRowScore(row: ExamReportRow, confident: Boolean) {
    val net = row.net?.let(::formatScore)
    val points = row.points?.let(::formatScore)
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)) {
        Text(
            points ?: net ?: "–",
            style = numeralStyle(OptikTextSize.title),
            color = if (confident) MaterialTheme.colorScheme.onSurface else OptikTheme.status.warning.content
        )
        Text(
            if (points != null) "${net ?: "–"} net" else "net",
            style = MaterialTheme.typography.bodySmall,
            fontSize = OptikTextSize.micro,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ExamReportsTab(
    report: ExamReport,
    itemAnalysis: List<BookletItemAnalysis>,
    onOpenReports: () -> Unit
) {
    val scoreTitle = when (report.scoringType) {
        ExamScoringType.LGS -> "LGS Puanı"
        ExamScoringType.IOKBS -> "İOKBS Puanı"
        else -> "Puan"
    }
    val rankedRows = remember(report) {
        report.rows.sortedWith(
            compareBy<ExamReportRow> { it.points == null }
                .thenByDescending { it.points ?: Double.NEGATIVE_INFINITY }
                .thenByDescending { it.net ?: Double.NEGATIVE_INFINITY }
                .thenByDescending { it.correct ?: Int.MIN_VALUE }
                .thenBy(TurkishText.ORDER) { it.studentName }
        )
    }
    val scoredRows = rankedRows.filter { it.points != null }
    val averageNet = rankedRows.mapNotNull { it.net }.takeIf { it.isNotEmpty() }?.average()
    val averageScore = scoredRows.mapNotNull { it.points }.takeIf { it.isNotEmpty() }?.average()
    val scoreAverageLabel = if (report.scoringType == ExamScoringType.LGS) "Ortalama LGS" else "Ortalama puan"

    if (rankedRows.isEmpty()) {
        ProductEmptyState(
            title = "Henüz sonuç yok",
            body = "Kağıtlar okundukça sıralama, ortalamalar ve soru analizi burada oluşur."
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = OptikSpacing.page, top = OptikSpacing.lg, end = OptikSpacing.page, bottom = OptikSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)
    ) {
        item {
            Column(
                modifier = Modifier.padding(bottom = OptikSpacing.md),
                verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
            ) {
                ProductMetricStrip(
                    metrics = listOf(
                        "Öğrenci" to report.rows.size.toString(),
                        "Ortalama net" to (averageNet?.let(::formatScore) ?: "–"),
                        scoreAverageLabel to (averageScore?.let(::formatScore) ?: "–")
                    )
                )
                ProductPrimaryButton("Rapor oluştur", onOpenReports, Modifier.fillMaxWidth(), Icons.Rounded.BarChart)
                ExamItemAnalysisCard(analysis = itemAnalysis, lessonNames = report.lessonNames)
                ProductSectionTitle(
                    title = "Sıralama",
                    supporting = if (report.scoringType == ExamScoringType.LGS) "LGS puanına göre; eşitlikte net, sonra doğru sayısı"
                    else "Puana göre; eşitlikte net, sonra doğru sayısı"
                )
            }
        }
        itemsIndexed(rankedRows, key = { _, row -> row.scanRecordId }) { index, row ->
            ExamRankedRow(row = row, scoreTitle = scoreTitle, shape = OptikShape.segment(index, rankedRows.size))
        }
    }
}

@Composable
private fun ExamRankedRow(row: ExamReportRow, scoreTitle: String, shape: Shape) {
    val displayName = row.studentName.ifBlank {
        row.studentNumber.takeIf(String::isNotBlank)?.let { "Öğrenci $it" } ?: "İsimsiz öğrenci"
    }
    ProductPanel(modifier = Modifier.fillMaxWidth(), shape = shape) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = OptikSpacing.lg, vertical = OptikSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                row.overallRank?.toString() ?: "–",
                modifier = Modifier.width(30.dp),
                style = numeralStyle(OptikTextSize.titleLarge),
                color = MaterialTheme.colorScheme.primary
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)) {
                Text(displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (row.className.isNotBlank()) ResultCount(row.className, MaterialTheme.colorScheme.onSurfaceVariant)
                    ResultCount("${row.correct ?: "–"} doğru", OptikTheme.result.correct)
                    ResultCount("${row.wrong ?: "–"} yanlış", OptikTheme.result.wrong)
                }
                if (row.points == null && row.scoreNote.isNotBlank()) {
                    Text(row.scoreNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)) {
                Text((row.points ?: row.net)?.let(::formatScore) ?: "–", style = numeralStyle(OptikTextSize.title))
                Text(
                    if (row.points != null) "${row.net?.let(::formatScore) ?: "–"} net" else if (row.net != null) "net" else scoreTitle,
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = OptikTextSize.micro,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ResultCount(text: String, color: Color) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1)
}

private fun resolveExamDesignerDocument(
    source: ActiveTemplateSource,
    templateId: String,
    templateVersion: Int,
    saved: List<DesignerDocument>
): DesignerDocument? {
    if (source != ActiveTemplateSource.DESIGNER_DOCUMENT) return null
    return saved.firstOrNull { it.id == templateId && it.version == templateVersion }
        ?: DesignerStarterTemplates.all().firstOrNull { it.id == templateId && it.version == templateVersion }
}

private fun personalizedFormFileName(examName: String): String {
    val safe = examName.trim()
        .replace(Regex("[^\\p{L}\\p{N}]+"), "-")
        .trim('-')
        .take(48)
        .ifBlank { "sinav" }
    return "$safe-ogrenci-formlari.pdf"
}

private fun keyMatchesExam(key: StoredAnswerKey, exam: Exam): Boolean =
    key.examId == exam.id &&
        key.templateId == exam.templateSelection.templateId &&
        key.templateVersion == exam.templateSelection.templateVersion

private fun paperNumber(link: ExamPaperLink, record: ScanRecord?): String =
    if (record == null) link.studentNumber else ExamPaperResolution.metadata(link, record).studentNumber

private fun paperClass(link: ExamPaperLink, record: ScanRecord?): String =
    if (record == null) link.className else ExamPaperResolution.metadata(link, record).className

private fun initials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        words.isEmpty() -> "?"
        words.size == 1 -> words.first().take(2).uppercase(TurkishText.LOCALE)
        else -> "${words.first().first()}${words.last().first()}".uppercase(TurkishText.LOCALE)
    }
}

private fun formatScore(value: Double): String = String.format(TurkishText.LOCALE, "%.2f", value)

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
import com.okulyonetim.optikokuyucu.omr.designer.pdfProfile
import com.okulyonetim.optikokuyucu.omr.results.ScanRecord
import com.okulyonetim.optikokuyucu.omr.scoring.StoredAnswerKey
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSource
import com.okulyonetim.optikokuyucu.school.ExamCloudDeletion
import com.okulyonetim.optikokuyucu.school.ExamDeletionService
import com.okulyonetim.optikokuyucu.text.TurkishText
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.compose.BackHandler

private enum class ExamDetailTab { PAPERS, REVIEW, KEYS, REPORTS, OUTCOMES }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamDetailScreen(
    examId: String,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onOpenPaper: (String) -> Unit,
    onOpenReports: () -> Unit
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
    var query by remember { mutableStateOf("") }
    var classFilter by remember { mutableStateOf<String?>(null) }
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
            ProductTopBar(title = "Sınav", leadingText = "‹", onLeadingClick = onBack)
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
            OutlinedButton(onClick = onBack) { Text("Geri dön") }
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
        personalizedDocument?.formSpec?.pdfProfile() != null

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
                if (cloud == ExamCloudDeletion.QUEUED) {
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
                leadingText = "‹",
                onLeadingClick = onBack,
                actionText = "⋮",
                onActionClick = { menuExpanded = true }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ProductMetricStrip(
                modifier = Modifier.padding(horizontal = 14.dp),
                metrics = listOf(
                    "Kağıt" to current.papers.size.toString(),
                    "Anahtar" to answerKeyCount.toString(),
                    "Öğrenci" to current.participants.size.toString(),
                    "Kitapçık" to current.bookletCount.toString()
                )
            )

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    ProductFilterPill("Kağıtlar", current.papers.size, tab == ExamDetailTab.PAPERS) {
                        tab = ExamDetailTab.PAPERS
                    }
                }
                item {
                    ProductFilterPill("Kontrol", openReviewItems.size, tab == ExamDetailTab.REVIEW) {
                        tab = ExamDetailTab.REVIEW
                    }
                }
                item {
                    ProductFilterPill("Anahtarlar", answerKeyCount, tab == ExamDetailTab.KEYS) {
                        tab = ExamDetailTab.KEYS
                    }
                }
                item {
                    ProductFilterPill("Raporlar", selected = tab == ExamDetailTab.REPORTS) {
                        tab = ExamDetailTab.REPORTS
                    }
                }
                item {
                    ProductFilterPill("Kazanımlar", selected = tab == ExamDetailTab.OUTCOMES) {
                        tab = ExamDetailTab.OUTCOMES
                    }
                }
            }

            if (status.isNotBlank()) {
                ProductCompactCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                    Text(
                        status,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = OptikTextSize.micro
                    )
                }
            }

            when (tab) {
                ExamDetailTab.PAPERS -> {
                    ProductSearchField(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        value = query,
                        onValueChange = { query = it },
                        placeholder = "Öğrenci, numara veya sınıf ara"
                    )

                    Button(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                        onClick = onScan
                    ) {
                        Text("▣  Kağıt Oku", fontWeight = FontWeight.SemiBold)
                    }

                    if (classes.isNotEmpty()) {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            item {
                                ProductFilterPill(
                                    label = "Tümü",
                                    count = current.papers.size,
                                    selected = classFilter == null,
                                    onClick = { classFilter = null }
                                )
                            }
                            items(classes, key = { it }) { clazz ->
                                ProductFilterPill(
                                    label = clazz,
                                    count = current.papers.count { paperClass(it, scans[it.scanRecordId]) == clazz },
                                    selected = classFilter == clazz,
                                    onClick = { classFilter = clazz }
                                )
                            }
                        }
                    }

                    if (visiblePapers.isEmpty()) {
                        ProductEmptyState(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            title = if (current.papers.isEmpty()) "Henüz kağıt okunmadı" else "Eşleşen öğrenci bulunamadı",
                            body = if (current.papers.isEmpty()) {
                                "Kağıt Oku ile bu sınava öğrenci optiklerini ekleyebilirsiniz."
                            } else {
                                "Arama veya sınıf filtresini değiştirin."
                            }
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            items(visiblePapers, key = { it.scanRecordId }) { link ->
                                ExamPaperCard(
                                    link = link,
                                    record = scans[link.scanRecordId],
                                    reportRow = examRowsByScan[link.scanRecordId],
                                    scoringType = examReport.scoringType,
                                    onClick = { onOpenPaper(link.scanRecordId) }
                                )
                            }
                            item { Spacer(Modifier.height(12.dp)) }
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
        ModalBottomSheet(onDismissRequest = { menuExpanded = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text("Sınav Seçenekleri", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                TextButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { menuExpanded = false; refresh() }
                ) { Text("Yenile", modifier = Modifier.fillMaxWidth()) }
                TextButton(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = personalizedReady && !personalizedBusy,
                    onClick = {
                        menuExpanded = false
                        personalizedPdfLauncher.launch(personalizedFormFileName(current.name))
                    }
                ) {
                    Text(
                        if (personalizedBusy) "Öğrenci formları hazırlanıyor…"
                        else "Öğrenciye Özel Formları Oluştur (${current.participants.size})",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                TextButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { menuExpanded = false; editing = true }
                ) { Text("Sınavı Düzenle", modifier = Modifier.fillMaxWidth()) }
                TextButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { menuExpanded = false; showDeleteDialog = true }
                ) { Text("Sınavı Sil", modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.error) }
                Spacer(Modifier.height(18.dp))
            }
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
private fun ExamPaperCard(
    link: ExamPaperLink,
    record: ScanRecord?,
    reportRow: ExamReportRow?,
    scoringType: ExamScoringType,
    onClick: () -> Unit
) {
    val number = paperNumber(link, record)
    val clazz = paperClass(link, record)
    val name = link.studentName.ifBlank {
        if (number.isBlank()) "İsimsiz Öğrenci" else "Öğrenci $number"
    }
    ProductCompactCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProductInitialBadge(initials(name))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    name,
                    fontSize = OptikTextSize.body,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    listOf(clazz, number).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Tarama kaydı" },
                    fontSize = OptikTextSize.micro,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            when {
                record == null -> ProductStatusBadge("KAYIT YOK", ProductBadgeTone.RED)
                reportRow == null || reportRow.status == ExamReportRowStatus.NO_ANSWER_KEY ->
                    ProductStatusBadge("ANAHTAR YOK", ProductBadgeTone.ORANGE)
                else -> ExamPaperCompactResult(
                    row = reportRow,
                    scoringType = scoringType,
                    confident = reportRow.status == ExamReportRowStatus.SCORED
                )
            }
        }
    }
}

@Composable
private fun ExamPaperCompactResult(
    row: ExamReportRow?,
    scoringType: ExamScoringType,
    confident: Boolean
) {
    val scoreLabel = when (scoringType) {
        ExamScoringType.LGS -> "LGS"
        ExamScoringType.IOKBS -> "İOKBS"
        else -> "Puan"
    }
    val accent = if (confident) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary

    Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Net", fontSize = OptikTextSize.micro, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                row?.net?.let(::formatScore) ?: "—",
                fontSize = OptikTextSize.micro,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(scoreLabel, fontSize = OptikTextSize.micro, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                row?.points?.let(::formatScore) ?: "—",
                fontSize = OptikTextSize.micro,
                fontWeight = FontWeight.Bold,
                color = accent
            )
        }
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
    val scoreAverageLabel = if (report.scoringType == ExamScoringType.LGS) "Ort. LGS" else "Ort. Puan"

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Button(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                onClick = onOpenReports
            ) {
                Text("▤  Rapor Oluştur", fontWeight = FontWeight.SemiBold)
            }
        }
        item {
            ProductMetricStrip(
                modifier = Modifier.padding(horizontal = 14.dp),
                metrics = listOf(
                    "Öğrenci" to report.rows.size.toString(),
                    "Ort. Net" to (averageNet?.let(::formatScore) ?: "—"),
                    scoreAverageLabel to (averageScore?.let(::formatScore) ?: "—")
                )
            )
        }
        if (itemAnalysis.isNotEmpty()) {
            item {
                ExamItemAnalysisCard(
                    analysis = itemAnalysis,
                    lessonNames = report.lessonNames,
                    modifier = Modifier.padding(horizontal = 14.dp)
                )
            }
        }
        item {
            Column(modifier = Modifier.padding(horizontal = 14.dp)) {
                Text("Sonuç Sıralaması", fontSize = OptikTextSize.title, fontWeight = FontWeight.Bold)
                Text(
                    if (report.scoringType == ExamScoringType.LGS) {
                        "LGS puanı yüksekten düşüğe · eşitlikte net ve doğru sayısı"
                    } else {
                        "Puan yüksekten düşüğe · eşitlikte net ve doğru sayısı"
                    },
                    fontSize = OptikTextSize.micro,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (rankedRows.isEmpty()) {
            item {
                ProductEmptyState(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    title = "Henüz sonuç yok",
                    body = "Kağıtlar okundukça öğrenci sonuçları ve sıralama burada oluşur."
                )
            }
        } else {
            items(rankedRows, key = { it.scanRecordId }) { row ->
                ExamRankedResultCard(
                    row = row,
                    scoreTitle = scoreTitle,
                    lgs = report.scoringType == ExamScoringType.LGS
                )
            }
        }
        item { Spacer(Modifier.height(14.dp)) }
    }
}

@Composable
private fun ExamRankedResultCard(
    row: ExamReportRow,
    scoreTitle: String,
    lgs: Boolean
) {
    val displayName = row.studentName.ifBlank {
        row.studentNumber.takeIf(String::isNotBlank)?.let { "Öğrenci $it" } ?: "İsimsiz Öğrenci"
    }
    ProductCompactCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProductInitialBadge(row.overallRank?.toString() ?: "—")
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        displayName,
                        fontSize = OptikTextSize.body,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        listOf(row.className, row.studentNumber).filter(String::isNotBlank).joinToString(" · ").ifBlank { "Öğrenci sonucu" },
                        fontSize = OptikTextSize.micro,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                ExamResultMetric("Doğru", row.correct?.toString() ?: "—", Modifier.weight(1f))
                ExamResultMetric("Yanlış", row.wrong?.toString() ?: "—", Modifier.weight(1f))
                ExamResultMetric("Net", row.net?.let(::formatScore) ?: "—", Modifier.weight(0.88f))
                ExamResultMetric(
                    if (lgs) "LGS Puanı" else scoreTitle,
                    row.points?.let(::formatScore) ?: "—",
                    Modifier.weight(0.92f),
                    emphasize = true
                )
            }
            if (row.points == null && row.scoreNote.isNotBlank()) {
                Text(
                    row.scoreNote,
                    fontSize = OptikTextSize.micro,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun ExamResultMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    emphasize: Boolean = false
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            label,
            fontSize = OptikTextSize.micro,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            value,
            fontSize = OptikTextSize.micro,
            fontWeight = if (emphasize) FontWeight.Bold else FontWeight.SemiBold,
            color = if (emphasize) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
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

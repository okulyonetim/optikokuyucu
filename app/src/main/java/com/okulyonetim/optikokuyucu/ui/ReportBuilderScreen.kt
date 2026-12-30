package com.okulyonetim.optikokuyucu.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import com.okulyonetim.optikokuyucu.R
import com.okulyonetim.optikokuyucu.exam.ConfiguredExamReport
import com.okulyonetim.optikokuyucu.exam.ConfiguredExamReportExporter
import com.okulyonetim.optikokuyucu.exam.Exam
import com.okulyonetim.optikokuyucu.exam.ExamReport
import com.okulyonetim.optikokuyucu.exam.ExamReportRow
import com.okulyonetim.optikokuyucu.exam.ExamScoringType
import com.okulyonetim.optikokuyucu.exam.FileExamRepository
import com.okulyonetim.optikokuyucu.exam.ReportColumn
import com.okulyonetim.optikokuyucu.exam.ReportPageOrientation
import com.okulyonetim.optikokuyucu.exam.ResultList
import com.okulyonetim.optikokuyucu.exam.ResultListPdfExporter
import com.okulyonetim.optikokuyucu.exam.ResultListXlsxExporter
import com.okulyonetim.optikokuyucu.text.TurkishText
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class BuilderReportType(val label: String, val description: String) {
    EXAM("Sınav Raporu", "Genel sınav, sınıf ve ders sonuçları"),
    STUDENT("Öğrenci Raporu", "Seçili öğrenci veya öğrenciler için rapor")
}

private enum class BuilderDetail(val label: String, val description: String) {
    RESULT_LIST("Sonuç listesi", "Yatay sayfada sıralı liste. Bütün derslerin doğru, yanlış ve neti, puan, toplam ve altta ortalamalar"),
    SIMPLE("Basit", "Sıra, toplam doğru/yanlış/net ve sınav puanı odaklı tek sayfalık rapor"),
    DETAILED("Detaylı", "Her ders için D/Y/B/Net ve toplam sonuçları")
}

private enum class BuilderSort(val label: String) {
    SCORE_DESC("Puan"),
    NET_DESC("Net"),
    NAME("Ad soyad"),
    NUMBER("Numara"),
    CLASS_SCORE("Sınıf, sonra puan")
}

@Composable
fun ReportBuilderScreen(
    initialExamId: String? = null,
    onBack: () -> Unit,
    onExamChanged: (String?) -> Unit = {},
    onShareParents: (String) -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val loadedExams by produceState<List<Exam>?>(null) {
        value = withContext(Dispatchers.IO) { FileExamRepository(appContext).list() }
    }
    val exams = loadedExams
    if (exams == null) {
        Column(modifier = Modifier.fillMaxSize()) {
            ProductTopBar(
                title = "Rapor oluştur",
                onBack = onBack
            )
            ProductLoadingState("Sınavlar yükleniyor…")
        }
        return
    }

    var selectedExamId by remember(initialExamId, exams) {
        mutableStateOf(initialExamId?.takeIf { id -> exams.any { it.id == id } })
    }
    val directExamFlow = initialExamId != null && selectedExamId != null
    var step by remember(selectedExamId, directExamFlow) {
        mutableStateOf(if (selectedExamId == null) 0 else if (directExamFlow) 2 else 1)
    }
    var reportType by remember { mutableStateOf(BuilderReportType.EXAM) }
    var detail by remember { mutableStateOf(BuilderDetail.RESULT_LIST) }
    var listTitle by remember(selectedExamId) { mutableStateOf<String?>(null) }
    var selectedClasses by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedStudents by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedLessons by remember { mutableStateOf<Set<String>>(emptySet()) }
    var sort by remember { mutableStateOf(BuilderSort.SCORE_DESC) }
    var orientation by remember { mutableStateOf(ReportPageOrientation.PORTRAIT) }
    var columns by remember { mutableStateOf(simpleColumns()) }
    var status by remember { mutableStateOf("") }
    var pendingPdfBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingXlsx by remember { mutableStateOf<ByteArray?>(null) }

    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ConfiguredExamReportExporter.PDF_MIME_TYPE)
    ) { uri ->
        val bytes = pendingPdfBytes
        pendingPdfBytes = null
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openOutputStream(uri, "w").use { output ->
                requireNotNull(output) { "PDF çıktı akışı açılamadı." }
                output.write(bytes)
                output.flush()
            }
        }.onSuccess { status = "PDF raporu kaydedildi." }
            .onFailure { error -> status = "PDF kaydedilemedi: ${error.message ?: error.javaClass.simpleName}" }
    }

    val xlsxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ConfiguredExamReportExporter.XLSX_MIME_TYPE)
    ) { uri ->
        val bytes = pendingXlsx
        pendingXlsx = null
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openOutputStream(uri, "w").use { output ->
                requireNotNull(output) { "Excel çıktı akışı açılamadı." }
                output.write(bytes)
                output.flush()
            }
        }.onSuccess { status = "Excel raporu kaydedildi." }
            .onFailure { error -> status = "Excel oluşturulamadı: ${error.message ?: error.javaClass.simpleName}" }
    }

    val selectedExam = exams.firstOrNull { it.id == selectedExamId }
    val report by produceState<ExamReport?>(null, selectedExamId) {
        value = null
        val id = selectedExamId ?: return@produceState
        value = withContext(Dispatchers.IO) { ExamWorkspace.load(appContext, id)?.report }
    }
    val classes = report?.rows.orEmpty().map { it.className }.filter(String::isNotBlank).distinct()
        .sortedWith(TurkishText.CLASS_ORDER)
    val lessonIds = report?.rows.orEmpty().flatMap { it.lessons }.map { it.lessonId }.distinct()
    val configuredRows = remember(report, reportType, selectedClasses, selectedStudents, sort) {
        report?.rows.orEmpty()
            .filter { row -> selectedClasses.isEmpty() || row.className in selectedClasses }
            .filter { row -> reportType != BuilderReportType.STUDENT || selectedStudents.isEmpty() || row.scanRecordId in selectedStudents }
            .let { rows -> sortRows(rows, sort) }
    }
    val config = report?.let {
        ConfiguredExamReport(
            report = it,
            rows = configuredRows,
            columns = columns,
            selectedLessonIds = selectedLessons,
            orientation = orientation,
            titleSuffix = when (reportType) {
                BuilderReportType.EXAM -> if (detail == BuilderDetail.SIMPLE) "Basit Sınav Raporu" else "Detaylı Sınav Raporu"
                BuilderReportType.STUDENT -> if (detail == BuilderDetail.SIMPLE) "Basit Öğrenci Raporu" else "Detaylı Öğrenci Raporu"
            }
        )
    }
    val automaticTitle = remember(report, configuredRows) { report?.let { ResultList.titleOf(it, configuredRows) }.orEmpty() }
    val resultList = remember(report, configuredRows, selectedLessons, listTitle, detail) {
        report?.takeIf { detail == BuilderDetail.RESULT_LIST }?.let { ResultList.of(it, configuredRows, selectedLessons, listTitle.orEmpty()) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ProductTopBar(
            title = "Rapor oluştur",
            subtitle = selectedExam?.name?.takeIf { step > 0 },
            onBack = {
                when {
                    directExamFlow && step <= 2 -> onBack()
                    step > 0 -> step--
                    else -> onBack()
                }
            }
        )

        when (step) {
            0 -> ExamSelectionStep(
                exams = exams,
                selectedId = selectedExamId,
                onSelect = { id ->
                    selectedExamId = id
                    selectedClasses = emptySet()
                    selectedStudents = emptySet()
                    selectedLessons = emptySet()
                    onExamChanged(id)
                    step = 1
                }
            )
            1 -> ChoiceStep(
                title = "Kimin raporu?",
                choices = BuilderReportType.entries.map { it.label to it.description },
                onSelect = {
                    reportType = BuilderReportType.entries[it]
                    step = 2
                }
            )
            2 -> ChoiceStep(
                title = "Hangi şablon?",
                choices = BuilderDetail.entries.map { it.label to it.description },
                onSelect = { index ->
                    detail = BuilderDetail.entries[index]
                    columns = if (detail == BuilderDetail.SIMPLE) simpleColumns() else detailedColumns()
                    orientation = if (detail == BuilderDetail.DETAILED) {
                        ReportPageOrientation.LANDSCAPE
                    } else {
                        ReportPageOrientation.PORTRAIT
                    }
                    step = 3
                }
            )
            3 -> ReportCustomizeStep(
                report = report,
                resultListTitle = (listTitle ?: automaticTitle).takeIf { detail == BuilderDetail.RESULT_LIST },
                onResultListTitleChanged = { listTitle = it },
                reportType = reportType,
                classes = classes,
                lessonIds = lessonIds,
                selectedClasses = selectedClasses,
                selectedStudents = selectedStudents,
                selectedLessons = selectedLessons,
                columns = columns,
                sort = sort,
                orientation = orientation,
                onClassesChanged = { selectedClasses = it },
                onStudentsChanged = { selectedStudents = it },
                onLessonsChanged = { selectedLessons = it },
                onColumnsChanged = { columns = it },
                onSortChanged = { sort = it },
                onOrientationChanged = { orientation = it },
                onNext = { step = 4 }
            )
            else -> ReportPreviewStep(
                config = config,
                resultList = resultList,
                status = status,
                onPdf = { bytes ->
                    val current = config ?: return@ReportPreviewStep
                    pendingPdfBytes = bytes
                    pdfLauncher.launch(reportFileName(current.report.examName, "pdf"))
                },
                onExcel = {
                    val current = config ?: return@ReportPreviewStep
                    runCatching { resultList?.let(ResultListXlsxExporter::export) ?: ConfiguredExamReportExporter.exportXlsx(current) }
                        .onSuccess { bytes ->
                            pendingXlsx = bytes
                            xlsxLauncher.launch(reportFileName(current.report.examName, "xlsx"))
                        }
                        .onFailure { error -> status = "Excel hazırlanamadı: ${error.message ?: error.javaClass.simpleName}" }
                },
                onShareParents = { selectedExamId?.let(onShareParents) }
            )
        }
    }
}

@Composable
private fun ExamSelectionStep(
    exams: List<Exam>,
    selectedId: String?,
    onSelect: (String) -> Unit
) {
    val ordered = remember(exams) { exams.sortedByDescending { it.examDateEpochDay } }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = OptikSpacing.page, end = OptikSpacing.page, bottom = OptikSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)
    ) {
        if (ordered.isEmpty()) {
            item { ProductEmptyState("Henüz sınav yok", "Rapor için önce bir sınav oluşturup kağıtlarını oku.") }
        } else {
            item { ProductSectionTitle("Hangi sınav?", Modifier.padding(bottom = OptikSpacing.sm)) }
            itemsIndexed(ordered, key = { _, exam -> exam.id }) { index, exam ->
                ProductListRow(
                    title = exam.name,
                    supporting = "${formatLongDate(exam.examDateEpochDay)}, ${exam.papers.size} kağıt",
                    shape = OptikShape.segment(index, ordered.size),
                    selected = exam.id == selectedId,
                    onClick = { onSelect(exam.id) },
                    trailing = {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                )
            }
        }
    }
}

/** Tek dokunuşla seçilip geçilen adım. */
@Composable
private fun ChoiceStep(
    title: String,
    choices: List<Pair<String, String>>,
    onSelect: (Int) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = OptikSpacing.page),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)
    ) {
        ProductSectionTitle(title, Modifier.padding(bottom = OptikSpacing.sm))
        choices.forEachIndexed { index, (label, detail) ->
            ProductListRow(
                title = label,
                supporting = detail,
                shape = OptikShape.segment(index, choices.size),
                onClick = { onSelect(index) },
                trailing = {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            )
        }
    }
}

@Composable
private fun ReportCustomizeStep(
    report: ExamReport?,
    /** Not null for the result list, whose columns and page direction are fixed. */
    resultListTitle: String?,
    onResultListTitleChanged: (String) -> Unit,
    reportType: BuilderReportType,
    classes: List<String>,
    lessonIds: List<String>,
    selectedClasses: Set<String>,
    selectedStudents: Set<String>,
    selectedLessons: Set<String>,
    columns: List<ReportColumn>,
    sort: BuilderSort,
    orientation: ReportPageOrientation,
    onClassesChanged: (Set<String>) -> Unit,
    onStudentsChanged: (Set<String>) -> Unit,
    onLessonsChanged: (Set<String>) -> Unit,
    onColumnsChanged: (List<ReportColumn>) -> Unit,
    onSortChanged: (BuilderSort) -> Unit,
    onOrientationChanged: (ReportPageOrientation) -> Unit,
    onNext: () -> Unit
) {
    val rows = report?.rows.orEmpty().filter { selectedClasses.isEmpty() || it.className in selectedClasses }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = OptikSpacing.page, end = OptikSpacing.page, bottom = OptikSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
    ) {
        item {
            ProductSettingsSection("Kapsam", "Seçim yapmazsan sınavın tamamı rapora girer.") {
                if (classes.isNotEmpty()) {
                    PillGroup("Sınıflar") {
                        classes.forEach { className ->
                            ProductFilterPill(className, selected = className in selectedClasses, multiple = true) {
                                onClassesChanged(selectedClasses.toggle(className))
                            }
                        }
                    }
                }
                if (reportType == BuilderReportType.STUDENT) {
                    Text("Öğrenciler", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
                        items(rows, key = { it.scanRecordId }) { row ->
                            ProductFilterPill(
                                row.studentName.ifBlank { row.studentNumber.ifBlank { "İsimsiz" } },
                                selected = row.scanRecordId in selectedStudents,
                                multiple = true
                            ) { onStudentsChanged(selectedStudents.toggle(row.scanRecordId)) }
                        }
                    }
                }
                if (lessonIds.isNotEmpty()) {
                    PillGroup("Dersler") {
                        lessonIds.forEach { lessonId ->
                            ProductFilterPill(report?.lessonName(lessonId).orEmpty(), selected = lessonId in selectedLessons, multiple = true) {
                                onLessonsChanged(selectedLessons.toggle(lessonId))
                            }
                        }
                    }
                }
            }
        }
        item {
            ProductSettingsSection("Satırların sırası") {
                PillGroup {
                    BuilderSort.entries.forEach { mode ->
                        ProductFilterPill(mode.label, selected = mode == sort) { onSortChanged(mode) }
                    }
                }
            }
        }
        if (resultListTitle != null) {
            item {
                ProductSettingsSection("Başlık", "Sayfanın üstüne büyük harflerle yazılır. Boş bırakırsan sınıf ve sınav adı gelir.") {
                    ProductTextField(
                        modifier = Modifier.fillMaxWidth(),
                        value = resultListTitle,
                        onValueChange = { onResultListTitleChanged(it.take(MAX_TITLE_LENGTH)) },
                        label = { Text("Rapor başlığı") }
                    )
                }
            }
        } else item {
            ProductSettingsSection("Sayfa yönü") {
                ProductSegmentedChoice(
                    options = listOf(ReportPageOrientation.PORTRAIT to "Dikey", ReportPageOrientation.LANDSCAPE to "Yatay"),
                    selected = orientation,
                    onSelect = onOrientationChanged
                )
            }
        }
        if (resultListTitle == null) item {
            ProductSettingsSection("Sütunlar", "Dersleri açarsan her ders doğru, yanlış, boş ve net olarak yazılır.") {
                PillGroup {
                    ReportColumn.entries.forEach { column ->
                        ProductFilterPill(reportColumnLabel(column, report?.scoringType), selected = column in columns, multiple = true) {
                            val updated = if (column in columns) columns.filterNot { it == column } else columns + column
                            if (updated.isNotEmpty()) onColumnsChanged(updated)
                        }
                    }
                }
                Text(
                    "Soldan sağa sırası",
                    modifier = Modifier.padding(top = OptikSpacing.xs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column {
                    columns.forEachIndexed { index, column ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${index + 1}",
                                modifier = Modifier.width(28.dp),
                                style = numeralStyle(OptikTextSize.body),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                reportColumnLabel(column, report?.scoringType),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            ProductBarAction(Icons.Rounded.KeyboardArrowUp, "Yukarı taşı", enabled = index > 0) {
                                onColumnsChanged(columns.move(index, index - 1))
                            }
                            ProductBarAction(Icons.Rounded.KeyboardArrowDown, "Aşağı taşı", enabled = index < columns.lastIndex) {
                                onColumnsChanged(columns.move(index, index + 1))
                            }
                        }
                    }
                }
            }
        }
        item { ProductPrimaryButton("Önizlemeyi göster", onNext, Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun PillGroup(title: String? = null, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
        if (title != null) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
        ) { content() }
    }
}

@Composable
private fun ReportPreviewStep(
    config: ConfiguredExamReport?,
    resultList: ResultList?,
    status: String,
    onPdf: (ByteArray) -> Unit,
    onExcel: () -> Unit,
    onShareParents: () -> Unit
) {
    val context = LocalContext.current
    val reportTypeface = remember(context) { ResourcesCompat.getFont(context, R.font.noto_sans) }
    val pdfResult = remember(config, resultList, reportTypeface) {
        config?.takeIf { it.rows.isNotEmpty() }?.let { current ->
            runCatching {
                if (resultList == null) ConfiguredExamReportExporter.exportPdfBytes(current, reportTypeface)
                else ResultListPdfExporter.export(
                    list = resultList,
                    regular = requireNotNull(ResourcesCompat.getFont(context, R.font.optik_sans_text_regular)),
                    bold = requireNotNull(ResourcesCompat.getFont(context, R.font.optik_sans_text_bold))
                )
            }
        }
    }
    val pdfBytes = pdfResult?.getOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = OptikSpacing.page, end = OptikSpacing.page, bottom = OptikSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
    ) {
        if (config == null || config.rows.isEmpty()) {
            item { ProductEmptyState("Raporlanacak öğrenci yok", "Geri dönüp sınıf veya öğrenci seçimini genişlet.") }
        } else if (pdfBytes == null) {
            item {
                ProductEmptyState(
                    "PDF oluşturulamadı",
                    pdfResult?.exceptionOrNull()?.message ?: "Rapor önizlemesi hazırlanamadı."
                )
            }
        } else {
            item {
                ProductSettingsSection("Önizleme", "Kaydedilecek dosyanın aynısı. ${config.rows.size} öğrenci" + if (resultList == null) ", ${config.columns.size} sütun." else ".") {
                    PdfReportPreview(pdfBytes = pdfBytes, modifier = Modifier.fillMaxWidth())
                }
            }
            item {
                ReportActions(
                    pdfBytes = pdfBytes,
                    name = resultList?.title ?: listOf(config.report.examName, config.titleSuffix).filter(String::isNotBlank).joinToString(" "),
                    onPdf = { onPdf(pdfBytes) },
                    onExcel = onExcel,
                    onShareParents = onShareParents
                )
            }
        }
        if (status.isNotBlank()) {
            item { ProductNotice(status) }
        }
    }
}

@Composable
internal fun ReportActions(
    pdfBytes: ByteArray,
    name: String,
    onPdf: () -> Unit,
    onExcel: () -> Unit,
    onShareParents: () -> Unit
) {
    val context = LocalContext.current
    val feedback = LocalAppFeedback.current
    val scope = rememberCoroutineScope()
    var choosing by remember { mutableStateOf(false) }
    var preparing by remember { mutableStateOf(false) }

    fun share(build: () -> SharedReport) {
        choosing = false
        if (preparing) return
        preparing = true
        scope.launch {
            try {
                ReportSharing.open(context, withContext(Dispatchers.IO) { build() })
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                feedback.error("Rapor paylaşılamadı: ${error.message ?: error.javaClass.simpleName}")
            } finally {
                preparing = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
        ProductPrimaryButton(
            text = if (preparing) "Hazırlanıyor…" else "Paylaş",
            onClick = { choosing = true },
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Rounded.Share,
            enabled = !preparing
        )
        Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
            ProductSecondaryButton(modifier = Modifier.weight(1f), onClick = onPdf) {
                Text("PDF kaydet", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
            ProductSecondaryButton(modifier = Modifier.weight(1f), onClick = onExcel) {
                Text("Excel kaydet", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
        ProductSecondaryButton(modifier = Modifier.fillMaxWidth(), onClick = onShareParents) {
            Text("Her veliye kendi sonucunu gönder", style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }

    if (choosing) {
        ProductActionSheet(title = "Raporu paylaş", onDismiss = { choosing = false }) {
            ReportShareChoices(
                onImage = { share { ReportSharing.images(context, pdfBytes, name) } },
                onPdf = { share { ReportSharing.pdf(context, pdfBytes, name) } }
            )
        }
    }
}

@Composable
internal fun ReportShareChoices(onImage: () -> Unit, onPdf: () -> Unit) {
    ProductSheetAction(
        Icons.Rounded.Image, "Görsel olarak",
        supporting = "Sohbette dosya açmadan görünür",
        onClick = onImage
    )
    ProductSheetAction(
        Icons.Rounded.PictureAsPdf, "PDF olarak",
        supporting = "Yazdırmak için uygun",
        onClick = onPdf
    )
}

private const val MAX_TITLE_LENGTH = 120

private fun simpleColumns(): List<ReportColumn> = listOf(
    ReportColumn.OVERALL_RANK,
    ReportColumn.NUMBER,
    ReportColumn.STUDENT,
    ReportColumn.CLASS,
    ReportColumn.CORRECT,
    ReportColumn.WRONG,
    ReportColumn.NET,
    ReportColumn.SCORE
)

private fun detailedColumns(): List<ReportColumn> = listOf(
    ReportColumn.STUDENT,
    ReportColumn.CLASS,
    ReportColumn.NUMBER,
    ReportColumn.BOOKLET,
    ReportColumn.SCORE,
    ReportColumn.OVERALL_RANK,
    ReportColumn.CLASS_RANK,
    ReportColumn.LESSONS
)

private fun reportColumnLabel(column: ReportColumn, scoringType: ExamScoringType?): String = when {
    column != ReportColumn.SCORE -> column.label
    scoringType == ExamScoringType.LGS -> "LGS Puanı"
    scoringType == ExamScoringType.IOKBS -> "İOKBS Puanı"
    else -> column.label
}

private fun <T> Set<T>.toggle(value: T): Set<T> = toMutableSet().apply {
    if (!add(value)) remove(value)
}.toSet()

private fun <T> List<T>.move(from: Int, to: Int): List<T> {
    if (from !in indices || to !in indices || from == to) return this
    return toMutableList().apply {
        val item = removeAt(from)
        add(to, item)
    }
}

private fun sortRows(rows: List<ExamReportRow>, sort: BuilderSort): List<ExamReportRow> = when (sort) {
    BuilderSort.SCORE_DESC -> rows.sortedWith(
        compareByDescending<ExamReportRow> { it.points ?: Double.NEGATIVE_INFINITY }
            .thenByDescending { it.net ?: Double.NEGATIVE_INFINITY }
            .thenByDescending { it.correct ?: Int.MIN_VALUE }
            .thenBy(TurkishText.ORDER) { it.studentName }
    )
    BuilderSort.NET_DESC -> rows.sortedWith(compareByDescending<ExamReportRow> { it.net ?: Double.NEGATIVE_INFINITY }.thenBy(TurkishText.ORDER) { it.studentName })
    BuilderSort.NAME -> rows.sortedWith(compareBy(TurkishText.ORDER) { it.studentName })
    BuilderSort.NUMBER -> rows.sortedWith(compareBy<ExamReportRow> { it.studentNumber.toIntOrNull() ?: Int.MAX_VALUE }.thenBy { it.studentNumber })
    BuilderSort.CLASS_SCORE -> rows.sortedWith(compareBy<ExamReportRow, String>(TurkishText.CLASS_ORDER) { it.className }.thenByDescending { it.points ?: Double.NEGATIVE_INFINITY })
}

private fun reportFileName(examName: String, extension: String): String {
    val safe = examName.trim().replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').take(48).ifBlank { "sinav" }
    return "$safe-rapor.$extension"
}

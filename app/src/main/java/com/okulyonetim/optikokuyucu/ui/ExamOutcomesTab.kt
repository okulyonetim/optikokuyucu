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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import com.okulyonetim.optikokuyucu.R
import com.okulyonetim.optikokuyucu.exam.outcome.ExamOutcomes
import com.okulyonetim.optikokuyucu.exam.outcome.FileExamOutcomeRepository
import com.okulyonetim.optikokuyucu.exam.outcome.OutcomeReport
import com.okulyonetim.optikokuyucu.exam.outcome.OutcomeReportPdfExporter
import com.okulyonetim.optikokuyucu.exam.outcome.OutcomeResult
import com.okulyonetim.optikokuyucu.exam.outcome.OutcomeText
import com.okulyonetim.optikokuyucu.exam.questionDisplayNumber
import com.okulyonetim.optikokuyucu.exam.questionLessonPrefix
import com.okulyonetim.optikokuyucu.omr.designer.FileDesignerDocumentRepository
import com.okulyonetim.optikokuyucu.omr.template.ActiveOmrTemplateResolver
import com.okulyonetim.optikokuyucu.text.TurkishText
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import com.okulyonetim.optikokuyucu.ui.theme.OptikTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Which learning outcomes the class has not reached yet, based on the outcome typed for each question. */
@Composable
internal fun ExamOutcomesTab(workspace: ExamWorkspace, onChanged: () -> Unit) {
    val context = LocalContext.current
    val feedback = LocalAppFeedback.current
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(false) }
    var className by remember { mutableStateOf<String?>(null) }
    var pendingPdf by remember { mutableStateOf<ByteArray?>(null) }

    if (editing) {
        ExamOutcomeEditor(
            workspace = workspace,
            onClose = { editing = false },
            onSaved = {
                editing = false
                feedback.success("Kazanımlar kaydedildi.")
                onChanged()
            }
        )
        return
    }

    val classes = remember(workspace) {
        workspace.report.rows.map { it.className }.filter(String::isNotBlank).distinct()
            .sortedWith(TurkishText.CLASS_ORDER)
    }
    val results = remember(workspace, className) {
        OutcomeReport.build(workspace.exam, workspace.records, workspace.keys, workspace.outcomes, className)
    }
    val bookletsWithoutOutcomes = remember(workspace) {
        if (workspace.outcomes.isEmpty) emptyList()
        else workspace.keys.mapNotNull { it.variantValue }.distinct().sorted()
            .filter { workspace.outcomes.of(it).isEmpty() }
    }

    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(OutcomeReportPdfExporter.MIME_TYPE)
    ) { uri ->
        val bytes = pendingPdf
        pendingPdf = null
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "w")) { "Dosya açılamadı." }
                        .use { it.write(bytes) }
                }
            }
            saved.onSuccess { feedback.success("Kazanım raporu kaydedildi.") }
                .onFailure { feedback.error("PDF kaydedilemedi: ${it.message ?: it.javaClass.simpleName}") }
        }
    }

    val exportPdf: () -> Unit = {
        runCatching {
            OutcomeReportPdfExporter.export(
                report = workspace.report,
                className = className,
                results = results,
                typeface = ResourcesCompat.getFont(context, R.font.noto_sans)
            )
        }.onSuccess { bytes ->
            pendingPdf = bytes
            pdfLauncher.launch(outcomeFileName(workspace.exam.name, className))
        }.onFailure { feedback.error("PDF hazırlanamadı: ${it.message ?: it.javaClass.simpleName}") }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = OptikSpacing.page, top = OptikSpacing.lg, end = OptikSpacing.page, bottom = OptikSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)
    ) {
        if (results.isEmpty()) {
            item {
                ProductEmptyState(
                    title = if (workspace.outcomes.isEmpty) "Hangi kazanımlar eksik kaldı?" else "Hesaplanacak sonuç yok",
                    body = if (workspace.outcomes.isEmpty) {
                        "Her sorunun kazanımını yaz; sınıfın nerede zorlandığı burada sıralansın."
                    } else {
                        "Cevap anahtarı girilip kağıtlar okundukça kazanım sonuçları burada görünür."
                    },
                    action = {
                        ProductPrimaryButton(
                            if (workspace.outcomes.isEmpty) "Kazanımları gir" else "Kazanımları düzenle",
                            onClick = { editing = true }
                        )
                    }
                )
            }
        } else {
            item {
                Column(
                    modifier = Modifier.padding(bottom = OptikSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
                        ProductSecondaryButton(onClick = { editing = true }, modifier = Modifier.weight(1f)) {
                            Text("Kazanımları düzenle", style = MaterialTheme.typography.labelLarge)
                        }
                        ProductSecondaryButton(onClick = exportPdf) {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.padding(end = 6.dp).size(20.dp))
                            Text("PDF", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (classes.size > 1) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
                            item { ProductFilterPill("Tümü", selected = className == null) { className = null } }
                            items(classes, key = { it }) { name ->
                                ProductFilterPill(name, selected = className == name) { className = name }
                            }
                        }
                    }
                    if (bookletsWithoutOutcomes.isNotEmpty()) {
                        ProductNotice(
                            "${bookletsWithoutOutcomes.joinToString(", ")} kitapçığı rapora girmiyor. Soru sırası farklı olduğu için " +
                                "her kitapçığın kazanımları ayrı girilir.",
                            tone = ProductBadgeTone.ORANGE
                        )
                    }
                    val missing = results.count { it.isMissing }
                    ProductSectionTitle(
                        if (missing == 0) "${results.size} kazanımın hiçbiri eksik değil" else "${results.size} kazanımdan $missing tanesi eksik"
                    )
                }
            }
            itemsIndexed(results, key = { _, result -> "${result.lessonId}|${result.outcome}" }) { index, result ->
                OutcomeRow(result, result.lessonId?.let(workspace.report::lessonName), OptikShape.segment(index, results.size))
            }
        }
    }
}

@Composable
private fun OutcomeRow(result: OutcomeResult, lessonName: String?, shape: Shape) {
    val color = if (result.isMissing) OptikTheme.result.wrong else OptikTheme.result.correct
    ProductPanel(modifier = Modifier.fillMaxWidth(), shape = shape) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = OptikSpacing.lg, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md), verticalAlignment = Alignment.Top) {
                Text(result.outcome, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text("%${(result.rate * 100).roundToInt()}", style = numeralStyle(OptikTextSize.titleLarge), color = color)
            }
            LinearProgressIndicator(
                progress = { result.rate.toFloat() },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = color,
                trackColor = quietFill(),
                strokeCap = StrokeCap.Round,
                gapSize = 0.dp,
                drawStopIndicator = {}
            )
            Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md)) {
                Text(
                    listOfNotNull(lessonName, "soru ${questionRanges(result.questions)}").joinToString(", ")
                        .replaceFirstChar { it.titlecase(TurkishText.LOCALE) },
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "${if (result.isMissing) "Eksik, " else ""}${result.correct} / ${result.answered} doğru",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (result.isMissing) color else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** "1, 2, 3, 7" yerine "1–3, 7". Sayı olmayan numaralar olduğu gibi kalır. */
internal fun questionRanges(questions: List<String>): String {
    val numbers = questions.map { it.toIntOrNull() ?: return questions.joinToString(", ") }.distinct().sorted()
    val ranges = mutableListOf<IntRange>()
    numbers.forEach { number ->
        val last = ranges.lastOrNull()
        if (last != null && last.last == number - 1) ranges[ranges.lastIndex] = last.first..number else ranges += number..number
    }
    return ranges.joinToString(", ") { if (it.first == it.last) "${it.first}" else "${it.first}–${it.last}" }
}

private data class OutcomeLesson(val id: String?, val name: String, val questionIds: List<String>)

@Composable
private fun ExamOutcomeEditor(workspace: ExamWorkspace, onClose: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val feedback = LocalAppFeedback.current
    val questionIds = remember(workspace.exam.id) {
        ActiveOmrTemplateResolver.resolve(
            selection = workspace.exam.templateSelection,
            savedDocuments = FileDesignerDocumentRepository(context.applicationContext).list()
        )?.template?.bubbleRows?.map { it.id }.orEmpty()
    }
    val lessons = remember(questionIds) {
        questionIds.groupBy(::questionLessonPrefix).map { (id, ids) ->
            OutcomeLesson(id, id?.let(workspace.report::lessonName) ?: "Sorular", ids)
        }
    }
    // Booklets come from the saved answer keys; an exam without variants has one unnamed booklet.
    val booklets = remember(workspace.keys) {
        workspace.keys.mapNotNull { it.variantValue }.distinct().sorted().ifEmpty { listOf(ExamOutcomes.SINGLE_BOOKLET) }
    }
    var booklet by remember { mutableStateOf(booklets.first()) }
    var texts by remember {
        mutableStateOf(
            booklets.associateWith { name ->
                lessons.associate { lesson ->
                    lesson.id to OutcomeText.format(lesson.questionIds, workspace.outcomes.of(name), ::questionDisplayNumber)
                }
            }
        )
    }

    BackHandler(onBack = onClose)

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = OptikSpacing.page, vertical = OptikSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
        ) {
            Text(
                "Her satır bir sorudur: “3) Üslü ifadeler”. Birden fazla soru için “4-6) Kareköklü ifadeler” yazabilir, " +
                    "hazır listeyi olduğu gibi yapıştırabilirsiniz.",
                fontSize = OptikTextSize.small,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (booklets.size > 1) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(booklets, key = { it }) { name ->
                        ProductFilterPill("$name kitapçığı", selected = name == booklet) { booklet = name }
                    }
                }
            }
            lessons.forEach { lesson ->
                ProductTextField(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 420.dp),
                    value = texts.getValue(booklet).getValue(lesson.id),
                    onValueChange = { value ->
                        texts = texts + (booklet to (texts.getValue(booklet) + (lesson.id to value)))
                    },
                    label = { Text("${lesson.name}, ${lesson.questionIds.size} soru") },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    shape = OptikShape.md
                )
            }
            Spacer(Modifier.height(4.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ProductSecondaryButton(modifier = Modifier.weight(1f), onClick = onClose, shape = OptikShape.md) { Text("Vazgeç") }
            Button(
                modifier = Modifier.weight(1f),
                enabled = lessons.isNotEmpty(),
                onClick = {
                    runCatching {
                        val updated = booklets.fold(ExamOutcomes(workspace.exam.id)) { outcomes, name ->
                            val parsed = lessons.fold(emptyMap<String, String>()) { all, lesson ->
                                all + OutcomeText.parse(
                                    texts.getValue(name).getValue(lesson.id),
                                    lesson.questionIds,
                                    ::questionDisplayNumber
                                )
                            }
                            outcomes.with(name, parsed)
                        }
                        FileExamOutcomeRepository(context.applicationContext).save(updated)
                    }.onSuccess { onSaved() }
                        .onFailure { feedback.error("Kazanımlar kaydedilemedi: ${it.message ?: it.javaClass.simpleName}") }
                },
                shape = OptikShape.md
            ) { Text("Kaydet") }
        }
    }
}

private fun outcomeFileName(examName: String, className: String?): String =
    listOfNotNull(examName, className, "kazanim").joinToString("-")
        .replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').take(64) + ".pdf"

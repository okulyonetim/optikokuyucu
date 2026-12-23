package com.okulyonetim.optikokuyucu.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(modifier = Modifier.weight(1f), onClick = { editing = true }, shape = OptikShape.md) {
                    Text(if (workspace.outcomes.isEmpty) "Kazanımları Gir" else "Kazanımları Düzenle")
                }
                if (results.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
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
                        },
                        shape = OptikShape.md
                    ) { Text("PDF") }
                }
            }
        }
        if (classes.size > 1) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { ProductFilterPill("Tümü", selected = className == null) { className = null } }
                    items(classes, key = { it }) { name ->
                        ProductFilterPill(name, selected = className == name) { className = name }
                    }
                }
            }
        }
        if (bookletsWithoutOutcomes.isNotEmpty()) {
            item {
                ProductEmptyState(
                    title = "${bookletsWithoutOutcomes.joinToString(", ")} kitapçığı rapora girmiyor",
                    body = "Soruların sırası kitapçıklarda farklı olduğu için her kitapçığın kazanımları ayrı girilir."
                )
            }
        }
        if (results.isEmpty()) {
            item {
                ProductEmptyState(
                    title = if (workspace.outcomes.isEmpty) "Kazanım girilmedi" else "Hesaplanacak sonuç yok",
                    body = if (workspace.outcomes.isEmpty) {
                        "Her sorunun kazanımını girin; sınıfın hangi kazanımlarda eksik kaldığı burada listelenir."
                    } else {
                        "Cevap anahtarı girilip kağıtlar okundukça kazanım sonuçları burada görünür."
                    }
                )
            }
        } else {
            item {
                Text(
                    when (val missing = results.count { it.isMissing }) {
                        0 -> "Eksik kazanım yok · ${results.size} kazanım"
                        else -> "$missing eksik kazanım · ${results.size} kazanım"
                    },
                    fontSize = OptikTextSize.title,
                    fontWeight = FontWeight.Bold
                )
            }
            items(results, key = { "${it.lessonId}|${it.outcome}" }) { result ->
                OutcomeCard(result, result.lessonId?.let(workspace.report::lessonName))
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun OutcomeCard(result: OutcomeResult, lessonName: String?) {
    val color = if (result.isMissing) OptikTheme.result.wrong else OptikTheme.result.correct
    ProductCompactCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Text(result.outcome, modifier = Modifier.weight(1f), fontSize = OptikTextSize.small, fontWeight = FontWeight.SemiBold)
                Text("%${(result.rate * 100).roundToInt()}", fontSize = OptikTextSize.title, fontWeight = FontWeight.Bold, color = color)
            }
            LinearProgressIndicator(
                progress = { result.rate.toFloat() },
                modifier = Modifier.fillMaxWidth(),
                color = color,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
            Text(
                listOfNotNull(
                    lessonName,
                    "Soru ${result.questions.joinToString(", ")}",
                    "${result.answered} cevabın ${result.correct} tanesi doğru",
                    "eksik".takeIf { result.isMissing }
                ).joinToString(" · "),
                fontSize = OptikTextSize.micro,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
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
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                OutlinedTextField(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 420.dp),
                    value = texts.getValue(booklet).getValue(lesson.id),
                    onValueChange = { value ->
                        texts = texts + (booklet to (texts.getValue(booklet) + (lesson.id to value)))
                    },
                    label = { Text("${lesson.name} · ${lesson.questionIds.size} soru") },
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
            OutlinedButton(modifier = Modifier.weight(1f), onClick = onClose, shape = OptikShape.md) { Text("Vazgeç") }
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

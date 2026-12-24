package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.exam.Exam
import com.okulyonetim.optikokuyucu.exam.ExamStatus
import com.okulyonetim.optikokuyucu.exam.FileExamRepository
import com.okulyonetim.optikokuyucu.school.SchoolContentAccess
import com.okulyonetim.optikokuyucu.school.SchoolExamCatalogStore
import com.okulyonetim.optikokuyucu.school.SchoolExamListItem
import com.okulyonetim.optikokuyucu.school.SchoolPortalManager
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ProductHomeScreen(
    onNewExam: () -> Unit,
    onOpenReportBuilder: () -> Unit,
    onOpenMiniAnswerKey: () -> Unit,
    onOpenOcr: () -> Unit,
    onOpenExams: () -> Unit,
    onOpenExam: (String) -> Unit,
    onScanExam: (String) -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val repository = remember(context) { FileExamRepository(appContext) }
    val catalogStore = remember(context) { SchoolExamCatalogStore(appContext) }
    val manager = remember(context) { SchoolPortalManager.get(appContext) }
    val profile = LocalSchoolAccount.current?.profile
    var localExams by remember(profile?.uid) { mutableStateOf<List<Exam>?>(null) }
    var cloudCatalog by remember(profile?.uid) { mutableStateOf(catalogStore.list()) }

    LaunchedEffect(profile?.uid) {
        // Local exams first: they must not wait for the network.
        localExams = withContext(Dispatchers.IO) { repository.list() }
        if (profile != null) {
            runCatching { withContext(Dispatchers.IO) { manager.refreshExamCatalogIfDue() } }
        }
        cloudCatalog = catalogStore.list()
    }

    val loadedExams = localExams
    val examItems = if (profile == null) {
        loadedExams.orEmpty().map { exam -> SchoolExamListItem(SchoolContentAccess.run { exam.toSummary() }, exam) }
    } else {
        SchoolContentAccess.mergeExamItems(loadedExams.orEmpty(), cloudCatalog, profile)
    }
    val currentExam = homeExam(examItems.mapNotNull { it.localExam })
    val recent = examItems.filter { it.localExam == null || it.localExam.id != currentExam?.id }.take(RECENT_COUNT)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = OptikSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.xl)
    ) {
        item {
            Column {
                ProductTopBar(
                    title = "Optik Okuyucu",
                    subtitle = profile?.displayName?.takeIf(String::isNotBlank),
                    actions = { ProductThemeToggle() }
                )
                if (loadedExams != null) {
                    HomeSummary(
                        modifier = Modifier.padding(horizontal = OptikSpacing.page).padding(top = OptikSpacing.xs),
                        exam = currentExam,
                        onOpen = onOpenExam,
                        onScan = onScanExam,
                        onNewExam = onNewExam
                    )
                }
            }
        }

        item {
            HomeActions(
                modifier = Modifier.padding(horizontal = OptikSpacing.page),
                onNewExam = onNewExam,
                onOpenReportBuilder = onOpenReportBuilder,
                onOpenMiniAnswerKey = onOpenMiniAnswerKey,
                onOpenOcr = onOpenOcr
            )
        }

        if (recent.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = OptikSpacing.page),
                    verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)
                ) {
                    ProductSectionTitle(
                        title = "Diğer sınavlar",
                        trailing = { TextButton(onClick = onOpenExams) { Text("Tümünü gör") } }
                    )
                    recent.forEachIndexed { index, item ->
                        ExamRow(
                            item = item,
                            shape = OptikShape.segment(index, recent.size),
                            onClick = {
                                val local = item.localExam
                                if (local != null) onOpenExam(local.id) else onOpenExams()
                            }
                        )
                    }
                }
            }
        }
    }
}

private const val RECENT_COUNT = 5

/** Ana sayfada öne çıkan sınav: kağıdı eksik en yeni sınav; hepsi okunduysa en yeni sınav. */
internal fun homeExam(exams: List<Exam>): Exam? {
    val newestFirst = exams.sortedWith(compareByDescending<Exam> { it.examDateEpochDay }.thenByDescending { it.createdAtEpochMs })
    return newestFirst.firstOrNull { it.status == ExamStatus.WAITING || it.papers.size < it.participants.size }
        ?: newestFirst.firstOrNull()
}

@Composable
private fun HomeSummary(
    exam: Exam?,
    onOpen: (String) -> Unit,
    onScan: (String) -> Unit,
    onNewExam: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (exam == null) {
        ProductSummaryPanel(modifier = modifier) {
            BubbleStrip(marks = List(20) { BubbleMark.EMPTY }, description = "", maxRows = 1)
            Column(verticalArrangement = Arrangement.spacedBy(OptikSpacing.xs)) {
                Text("İlk sınavını oluştur", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Formu ve puanlamayı seç, sonra kağıtları kamerayla oku.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            ProductHighlightButton("Yeni sınav", onNewExam, Modifier.fillMaxWidth(), Icons.Rounded.Add)
        }
        return
    }
    ProductSummaryPanel(modifier = modifier, onClick = { onOpen(exam.id) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm), verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)) {
                Text(exam.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(formatLongDate(exam.examDateEpochDay), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        }
        ExamReadingProgress(exam)
        ProductHighlightButton(
            text = "Kağıt oku",
            onClick = { onScan(exam.id) },
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Rounded.PhotoCamera
        )
    }
}

/** Okuma durumu: büyük sayı, kalan öğrenci ve öğrenci başına bir baloncuk. */
@Composable
internal fun ExamReadingProgress(exam: Exam) {
    val read = exam.papers.size
    val total = exam.participants.size
    val remaining = (total - read).coerceAtLeast(0)
    val summary = when {
        total == 0 && read == 0 -> "Henüz kağıt okunmadı"
        total == 0 -> "kağıt okundu"
        remaining == 0 -> "kağıdın hepsi okundu"
        else -> "/ $total kağıt okundu"
    }
    Column(verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)) {
        Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
            if (total > 0 || read > 0) Text(read.toString(), modifier = Modifier.alignByBaseline(), style = numeralStyle(OptikTextSize.hero))
            Text(
                summary,
                modifier = Modifier.weight(1f).alignByBaseline(),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val marks = readingMarks(read, total)
        if (marks.isNotEmpty()) {
            BubbleStrip(
                marks = marks,
                description = if (total > 0) "$total öğrenciden $read kağıt okundu" else "$read kağıt okundu"
            )
        }
    }
}

@Composable
private fun HomeActions(
    onNewExam: () -> Unit,
    onOpenReportBuilder: () -> Unit,
    onOpenMiniAnswerKey: () -> Unit,
    onOpenOcr: () -> Unit,
    modifier: Modifier = Modifier
) {
    val outer = 20.dp
    val inner = 6.dp
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)) {
        Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.segment)) {
            HomeAction(Icons.Rounded.AddCircleOutline, "Yeni sınav", RoundedCornerShape(outer, inner, inner, inner), onNewExam, Modifier.weight(1f))
            HomeAction(Icons.Rounded.BarChart, "Rapor oluştur", RoundedCornerShape(inner, outer, inner, inner), onOpenReportBuilder, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.segment)) {
            HomeAction(Icons.Rounded.GridView, "Mini anahtar", RoundedCornerShape(inner, inner, inner, outer), onOpenMiniAnswerKey, Modifier.weight(1f))
            HomeAction(Icons.Rounded.DocumentScanner, "Belge oku", RoundedCornerShape(inner, inner, outer, inner), onOpenOcr, Modifier.weight(1f))
        }
    }
}

@Composable
private fun HomeAction(icon: ImageVector, title: String, shape: Shape, onClick: () -> Unit, modifier: Modifier) {
    ProductPanel(modifier = modifier, onClick = onClick, shape = shape) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(OptikSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Sınav satırı: solda gün ve ay, sağda okunan kağıt sayısı. Ana sayfa ve Sınavlar aynı satırı kullanır. */
@Composable
internal fun ExamRow(
    item: SchoolExamListItem,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    menu: (@Composable () -> Unit)? = null
) {
    val summary = item.summary
    val exam = item.localExam
    ProductPanel(modifier = modifier.fillMaxWidth(), onClick = onClick, shape = shape) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = OptikSpacing.lg, end = if (menu == null) OptikSpacing.lg else OptikSpacing.xs)
                .padding(vertical = OptikSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.width(38.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(formatExam(summary.examDateEpochDay, "d"), style = numeralStyle(OptikTextSize.titleLarge))
                Text(
                    formatExam(summary.examDateEpochDay, "MMM"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OptikSpacing.xs)) {
                Text(summary.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                    ExamCountBadge(exam)
                    val detail = examRowDetail(item)
                    if (detail.isNotBlank()) {
                        Text(
                            detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            menu?.invoke()
        }
    }
}

/** Kağıt sayısı ve durumu tek rozette: hepsi okunduysa yeşil, eksik varsa kehribar. */
@Composable
private fun ExamCountBadge(exam: Exam?) {
    if (exam == null) {
        ProductStatusBadge("Başka cihazda", ProductBadgeTone.NEUTRAL)
        return
    }
    val read = exam.papers.size
    val total = exam.participants.size
    when {
        read == 0 -> ProductStatusBadge("Kağıt bekliyor", ProductBadgeTone.NEUTRAL)
        total == 0 -> ProductStatusBadge("$read kağıt", ProductBadgeTone.GREEN)
        else -> ProductStatusBadge("$read / $total kağıt", if (read < total) ProductBadgeTone.ORANGE else ProductBadgeTone.GREEN)
    }
}

private fun examRowDetail(item: SchoolExamListItem): String = listOfNotNull(
    item.summary.ownerName.takeIf(String::isNotBlank),
    "herkese açık".takeIf { item.summary.isPublic }
).joinToString(", ")

private val Turkish: Locale = Locale.forLanguageTag("tr-TR")

private fun formatExam(epochDay: Long, pattern: String): String = runCatching {
    LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofPattern(pattern, Turkish))
}.getOrDefault("–")

/** "12 Aralık 2026 Cumartesi" */
internal fun formatLongDate(epochDay: Long): String = formatExam(epochDay, "d MMMM yyyy EEEE")

package com.okulyonetim.optikokuyucu.ui

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.okulyonetim.optikokuyucu.exam.ExamReport
import com.okulyonetim.optikokuyucu.exam.ExamReportPdfExporter
import com.okulyonetim.optikokuyucu.exam.ExamReportRow
import com.okulyonetim.optikokuyucu.student.FileStudentRosterRepository
import com.okulyonetim.optikokuyucu.student.StudentNumber
import com.okulyonetim.optikokuyucu.student.StudentRosterEntry
import com.okulyonetim.optikokuyucu.student.StudentSchoolIdentity
import com.okulyonetim.optikokuyucu.text.TurkishText
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class ParentShareItem(
    val row: ExamReportRow,
    val roster: StudentRosterEntry?
)

@Composable
fun ParentResultShareScreen(examId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val workspaceState = rememberExamWorkspace(examId)
    val exam = workspaceState.workspace?.exam
    val report = workspaceState.workspace?.report
    val roster by produceState<List<StudentRosterEntry>>(emptyList(), examId) {
        value = withContext(Dispatchers.IO) { FileStudentRosterRepository(appContext).list() }
    }
    var selectedClass by remember { mutableStateOf<String?>(null) }
    var includeScore by remember { mutableStateOf(true) }
    var includeRank by remember { mutableStateOf(true) }
    var includeDyb by remember { mutableStateOf(false) }
    var includeLessons by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("") }

    if (!workspaceState.loaded) {
        Column(modifier = Modifier.fillMaxSize()) {
            ProductTopBar(
                title = "Velilere gönder",
                onBack = onBack
            )
            ProductLoadingState("Sonuçlar hazırlanıyor…")
        }
        return
    }

    if (exam == null || report == null) {
        Column(modifier = Modifier.fillMaxSize()) {
            ProductTopBar(
                title = "Velilere gönder",
                onBack = onBack
            )
            ProductEmptyState("Sınav bulunamadı", "Geçerli bir sınav sonucu olmadan veli mesajı hazırlanamaz.")
        }
        return
    }

    val shareItems = remember(report, roster) {
        report.rows.map { row -> ParentShareItem(row, findRosterEntry(row, roster)) }
    }
    val classes = shareItems.map { it.row.className }.filter(String::isNotBlank).distinct().sortedWith(TurkishText.CLASS_ORDER)
    val filtered = shareItems.filter { selectedClass == null || it.row.className == selectedClass }
    val phoneReady = filtered.count { !it.roster?.guardianPhone.isNullOrBlank() }

    Column(modifier = Modifier.fillMaxSize()) {
        ProductTopBar(
            title = "Velilere gönder",
            subtitle = exam.name,
            onBack = onBack
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = OptikSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)
        ) {
            item {
                Column(
                    modifier = Modifier.padding(bottom = OptikSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
                ) {
                    ProductSettingsSection(
                        title = "Mesajda ne olsun?",
                        modifier = Modifier.padding(horizontal = OptikSpacing.page)
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
                        ) {
                            ProductFilterPill("Puan ve net", selected = includeScore, multiple = true) { includeScore = !includeScore }
                            ProductFilterPill("Sıralama", selected = includeRank, multiple = true) { includeRank = !includeRank }
                            ProductFilterPill("Doğru, yanlış, boş", selected = includeDyb, multiple = true) { includeDyb = !includeDyb }
                            ProductFilterPill("Ders netleri", selected = includeLessons, multiple = true) { includeLessons = !includeLessons }
                        }
                    }
                    if (classes.size > 1) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = OptikSpacing.page),
                            horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
                        ) {
                            item { ProductFilterPill("Tümü", shareItems.size, selectedClass == null) { selectedClass = null } }
                            items(classes, key = { it }) { className ->
                                ProductFilterPill(className, shareItems.count { it.row.className == className }, selectedClass == className) {
                                    selectedClass = className
                                }
                            }
                        }
                    }
                    if (status.isNotBlank()) ProductNotice(status, Modifier.padding(horizontal = OptikSpacing.page))
                    if (filtered.isNotEmpty() && phoneReady < filtered.size) {
                        ProductNotice(
                            "${filtered.size - phoneReady} öğrencinin veli telefonu yok. Öğrenciler sayfasından ekleyebilirsin.",
                            Modifier.padding(horizontal = OptikSpacing.page),
                            tone = ProductBadgeTone.ORANGE
                        )
                    }
                }
            }
            if (filtered.isEmpty()) {
                item { ProductEmptyState("Gönderilecek sonuç yok", "Seçtiğin sınıfta okunmuş kağıt bulunmuyor.") }
            } else {
                itemsIndexed(filtered, key = { _, item -> item.row.scanRecordId }) { index, item ->
                    ParentResultRow(
                        examName = exam.name,
                        report = report,
                        item = item,
                        shape = OptikShape.segment(index, filtered.size),
                        includeScore = includeScore,
                        includeRank = includeRank,
                        includeDyb = includeDyb,
                        includeLessons = includeLessons,
                        onStatus = { status = it }
                    )
                }
            }
        }
    }
}

@Composable
private fun ParentResultRow(
    examName: String,
    report: ExamReport,
    item: ParentShareItem,
    shape: Shape,
    includeScore: Boolean,
    includeRank: Boolean,
    includeDyb: Boolean,
    includeLessons: Boolean,
    onStatus: (String) -> Unit
) {
    val context = LocalContext.current
    val row = item.row
    val roster = item.roster
    val message = remember(row, roster, includeScore, includeRank, includeDyb, includeLessons) {
        composeParentMessage(examName, report, row, roster, includeScore, includeRank, includeDyb, includeLessons)
    }
    val phone = roster?.guardianPhone.orEmpty()
    val ready = phone.isNotBlank()

    ProductPanel(modifier = Modifier.fillMaxWidth().padding(horizontal = OptikSpacing.page), shape = shape) {
        Column(Modifier.padding(OptikSpacing.lg), verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)) {
            Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)) {
                    Text(
                        row.studentName.ifBlank { row.studentNumber.ifBlank { "İsimsiz öğrenci" } },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        listOfNotNull(
                            row.className.takeIf(String::isNotBlank),
                            roster?.guardianName?.takeIf(String::isNotBlank)?.let { "velisi $it" }
                        ).joinToString(", ").ifBlank { "Veli bilgisi yok" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!ready) ProductStatusBadge("Telefon yok", ProductBadgeTone.ORANGE)
            }
            Text(
                message,
                modifier = Modifier.fillMaxWidth().background(quietFill(), OptikShape.sm).padding(OptikSpacing.md),
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
                Button(
                    modifier = Modifier.weight(1.3f).heightIn(min = 44.dp),
                    enabled = ready,
                    shape = OptikShape.sm,
                    onClick = {
                        openWhatsApp(context, phone, message)
                            .onSuccess { onStatus("WhatsApp mesajı açıldı: ${row.studentName}") }
                            .onFailure { onStatus("WhatsApp açılamadı: ${it.message ?: it.javaClass.simpleName}") }
                    }
                ) { Text("WhatsApp", style = MaterialTheme.typography.labelLarge, maxLines = 1) }
                ProductSecondaryButton(
                    modifier = Modifier.weight(1f),
                    enabled = ready,
                    onClick = {
                        openSms(context, phone, message)
                            .onSuccess { onStatus("SMS ekranı açıldı: ${row.studentName}") }
                            .onFailure { onStatus("SMS açılamadı: ${it.message ?: it.javaClass.simpleName}") }
                    }
                ) { Text("SMS", style = MaterialTheme.typography.labelLarge) }
                ProductSecondaryButton(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        sharePersonalPdf(context, report, row, message)
                            .onSuccess { onStatus("Kişisel PDF paylaşımı açıldı: ${row.studentName}") }
                            .onFailure { onStatus("PDF paylaşılamadı: ${it.message ?: it.javaClass.simpleName}") }
                    }
                ) { Text("PDF", style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}

private fun findRosterEntry(row: ExamReportRow, roster: List<StudentRosterEntry>): StudentRosterEntry? {
    val number = StudentNumber.normalize(row.studentNumber)
    if (number.isBlank()) return null
    val byNumber = roster.filter { it.studentNumber == number }
    if (byNumber.isEmpty()) return null
    val rowGrade = StudentSchoolIdentity.gradeLevelFromClassName(row.className)
    if (rowGrade != null) {
        byNumber.firstOrNull { StudentSchoolIdentity.sameInstitution(rowGrade, it.gradeLevel) }?.let { return it }
    }
    if (byNumber.size == 1) return byNumber.single()
    val normalizedName = row.studentName.trim().lowercase(Locale.forLanguageTag("tr-TR"))
    return byNumber.firstOrNull { it.fullName.trim().lowercase(Locale.forLanguageTag("tr-TR")) == normalizedName }
}

private fun composeParentMessage(
    examName: String,
    report: ExamReport,
    row: ExamReportRow,
    roster: StudentRosterEntry?,
    includeScore: Boolean,
    includeRank: Boolean,
    includeDyb: Boolean,
    includeLessons: Boolean
): String = buildString {
    val guardian = roster?.guardianName?.takeIf(String::isNotBlank)?.let { " $it" }.orEmpty()
    append("Sayın Velimiz$guardian, ")
    append(row.studentName.ifBlank { "öğrencimizin" })
    append(" · ").append(examName).append(" sonucu")
    if (includeScore) {
        row.points?.let { append(" · Puan ").append(parentNumber(it)) }
        row.net?.let { append(" · Net ").append(parentNumber(it)) }
    }
    if (includeRank) {
        row.overallRank?.let { append(" · Genel sıra ").append(it) }
        row.classRank?.let { append(" · Sınıf sıra ").append(it) }
    }
    if (includeDyb) {
        append(" · D/Y/B ").append(row.correct ?: 0).append('/').append(row.wrong ?: 0).append('/').append(row.blank ?: 0)
    }
    if (includeLessons && row.lessons.isNotEmpty()) {
        append(" · ")
        append(
            row.lessons.joinToString(" | ") { lesson ->
                "${report.lessonName(lesson.lessonId)} ${parentNumber(lesson.net)} net"
            }
        )
    }
    append(".")
}

private fun openWhatsApp(context: android.content.Context, rawPhone: String, message: String): Result<Unit> = runCatching {
    val phone = normalizePhone(rawPhone)
    require(phone.isNotBlank()) { "Veli telefonu boş." }
    val uri = Uri.parse("https://wa.me/$phone?text=${Uri.encode(message)}")
    val direct = Intent(Intent.ACTION_VIEW, uri).apply { setPackage("com.whatsapp") }
    runCatching { context.startActivity(direct) }.getOrElse {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    }
}

private fun openSms(context: android.content.Context, rawPhone: String, message: String): Result<Unit> = runCatching {
    val phone = normalizePhone(rawPhone)
    require(phone.isNotBlank()) { "Veli telefonu boş." }
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:+$phone")).apply {
        putExtra("sms_body", message)
    }
    context.startActivity(intent)
}

private fun sharePersonalPdf(
    context: android.content.Context,
    report: ExamReport,
    row: ExamReportRow,
    message: String
): Result<Unit> = runCatching {
    val directory = File(context.cacheDir, "result-reports").apply { mkdirs() }
    val safeName = row.studentName.ifBlank { row.studentNumber.ifBlank { "ogrenci" } }
        .replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').take(48).ifBlank { "ogrenci" }
    val file = File(directory, "$safeName-sonuc.pdf")
    file.outputStream().use { output ->
        ExamReportPdfExporter.export(report.copy(rows = listOf(row)), output)
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val share = Intent(Intent.ACTION_SEND).apply {
        type = ExamReportPdfExporter.MIME_TYPE
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, message)
        putExtra(Intent.EXTRA_SUBJECT, "${report.examName} · Öğrenci Sonucu")
        clipData = ClipData.newRawUri("Öğrenci sonucu", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(share, "Öğrenci sonucunu paylaş"))
}

private fun normalizePhone(raw: String): String {
    val digits = raw.filter(Char::isDigit)
    return when {
        digits.length == 10 && digits.startsWith("5") -> "90$digits"
        digits.length == 11 && digits.startsWith("0") -> "90${digits.drop(1)}"
        digits.length == 12 && digits.startsWith("90") -> digits
        else -> digits
    }
}

private fun parentNumber(value: Double): String = String.format(Locale("tr", "TR"), "%.2f", value)

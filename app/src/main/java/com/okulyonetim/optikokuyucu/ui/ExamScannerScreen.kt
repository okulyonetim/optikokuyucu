package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.okulyonetim.optikokuyucu.camera.LiveOmrReadResult
import com.okulyonetim.optikokuyucu.exam.ExamScanIntake
import com.okulyonetim.optikokuyucu.exam.ExamScanProgress
import com.okulyonetim.optikokuyucu.exam.FileExamRepository
import com.okulyonetim.optikokuyucu.exam.ScanIntakeResult
import com.okulyonetim.optikokuyucu.omr.designer.FileDesignerDocumentRepository
import com.okulyonetim.optikokuyucu.omr.diagnostics.OmrSelfTestResult
import com.okulyonetim.optikokuyucu.omr.template.ActiveOmrTemplateResolver
import com.okulyonetim.optikokuyucu.settings.CameraScanSettingsRepository
import com.okulyonetim.optikokuyucu.text.TurkishText
import com.okulyonetim.optikokuyucu.ui.theme.OptikOverlay
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import java.util.concurrent.Executors
import kotlinx.coroutines.delay

/** Production exam scanner with duplicate-student confirmation and a short result overlay. */
@Composable
fun ExamScannerScreen(
    examId: String,
    openCvReady: Boolean,
    selfTest: OmrSelfTestResult,
    onBack: () -> Unit,
    onOpenGalleryBatch: () -> Unit = {}
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val worker = remember { Executors.newSingleThreadExecutor() }
    val examRepository = remember(context) { FileExamRepository(appContext) }
    val exam = remember(examId) { examRepository.load(examId) }
    val resolved = remember(examId, exam) {
        exam?.let {
            ActiveOmrTemplateResolver.resolve(
                selection = it.templateSelection,
                savedDocuments = FileDesignerDocumentRepository(appContext).list()
            )
        }
    }

    if (exam == null) {
        ScannerError("Sınav bulunamadı.", onBack)
        return
    }
    if (resolved == null) {
        ScannerError("Bu sınavın optik formu artık bulunamıyor. Formu yeniden seçin.", onBack)
        return
    }

    val cameraSettingsRepository = remember(context) { CameraScanSettingsRepository(appContext) }
    val template = resolved.template
    val intake = remember(examId, template) { ExamScanIntake(appContext, examId, template) }

    var cameraSettings by remember { mutableStateOf(cameraSettingsRepository.load()) }
    var progress by remember(examId) { mutableStateOf(ExamScanProgress.of(exam)) }
    // The camera keeps reading while a question is open, so every open question has to be kept.
    var pendingSheets by remember { mutableStateOf<List<ScanIntakeResult.AlreadyRead>>(emptyList()) }
    var notice by remember { mutableStateOf<ScanNotice?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var replacing by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        // Lets a replacement that has already started finish instead of interrupting its file writes.
        onDispose { worker.shutdown() }
    }

    LaunchedEffect(notice) {
        val shown = notice ?: return@LaunchedEffect
        delay(if (shown.reasons.isEmpty()) 3_000 else 5_000)
        if (notice === shown) notice = null
    }

    fun showSaved(saved: ScanIntakeResult.Saved) {
        progress = saved.progress
        // Sheets that need attention are announced even when the student summary is switched off.
        if (cameraSettings.showStudentSummary || saved.reviewReasons.isNotEmpty()) notice = ScanNotice.of(saved)
    }

    fun onSheetRead(result: LiveOmrReadResult): ScanFeedback {
        val outcome = runCatching { intake.accept(result) }
        mainExecutor.execute {
            outcome.onSuccess { accepted ->
                when (accepted) {
                    is ScanIntakeResult.Saved -> showSaved(accepted)
                    is ScanIntakeResult.AlreadyRead ->
                        if (accepted.sheet.repeatedInSession) {
                            notice = ScanNotice.alreadyRead(accepted)
                        } else {
                            pendingSheets = pendingSheets + accepted
                        }
                }
            }.onFailure { errorMessage = it.message ?: "Kağıt kaydedilemedi." }
        }
        return when (val accepted = outcome.getOrNull()) {
            is ScanIntakeResult.Saved ->
                if (accepted.reviewReasons.isEmpty()) ScanFeedback.SUCCESS else ScanFeedback.NEEDS_REVIEW
            else -> ScanFeedback.NOT_SAVED
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        OmrCameraScreen(
            openCvReady = openCvReady,
            selfTest = selfTest,
            template = template,
            title = exam.name,
            subtitle = "${progress.label} · ${resolved.name}",
            onBack = onBack,
            onOpenGallery = onOpenGalleryBatch,
            showRawReadCard = false,
            onCameraSettingsChanged = { cameraSettings = it },
            onAcceptedRead = ::onSheetRead
        )

        notice?.let { shown ->
            ScanNoticePopup(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 126.dp, start = 18.dp, end = 18.dp),
                notice = shown
            )
        }
    }

    pendingSheets.firstOrNull()?.let { pending ->
        val old = pending.existing.first()
        AlertDialog(
            // A stray tap must not throw a sheet away; one of the two buttons has to be chosen.
            onDismissRequest = {},
            title = {
                Text(
                    if (pendingSheets.size == 1) "Öğrenci zaten kayıtlı"
                    else "Öğrenci zaten kayıtlı (${pendingSheets.size} kağıt bekliyor)"
                )
            },
            text = {
                val identity = old.studentName.ifBlank { "Öğrenci no ${old.studentNumber}" }
                val classText = old.className.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                val duplicateText = if (pending.existing.size > 1) {
                    " Bu öğrenci için ${pending.existing.size} eski kayıt bulundu; güncelleme bunları tek kayda indirecek."
                } else {
                    ""
                }
                Text(
                    "$identity$classText için bu sınavda zaten bir kağıt kayıtlı. " +
                        "Yeni okuma eski kağıdın yerine güncellensin mi?$duplicateText"
                )
            },
            dismissButton = {
                TextButton(
                    enabled = !replacing,
                    onClick = { pendingSheets = pendingSheets - pending }
                ) { Text("Eskisi kalsın") }
            },
            confirmButton = {
                TextButton(
                    enabled = !replacing,
                    onClick = {
                        replacing = true
                        worker.execute {
                            val outcome = runCatching { intake.replace(pending.sheet) }
                            mainExecutor.execute {
                                replacing = false
                                pendingSheets = pendingSheets - pending
                                outcome.onSuccess(::showSaved)
                                    .onFailure { errorMessage = it.message ?: "Kağıt güncellenemedi." }
                            }
                        }
                    }
                ) { Text(if (replacing) "Güncelleniyor…" else "Güncelle") }
            }
        )
    }

    errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { errorMessage = null },
            title = { Text("Kayıt yapılamadı") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { errorMessage = null }) { Text("Tamam") }
            }
        )
    }
}

private data class ScanNotice(
    val title: String,
    val identity: String,
    val result: String,
    val reasons: List<String>
) {
    companion object {
        fun of(saved: ScanIntakeResult.Saved): ScanNotice {
            val row = saved.row
            return ScanNotice(
                title = row.studentName.ifBlank { "İsimsiz Öğrenci" },
                identity = identityOf(row.className, row.studentNumber),
                result = if (row.net == null) {
                    "Cevap anahtarı bulunamadı"
                } else {
                    "D ${row.correct}   Y ${row.wrong}   B ${row.blank}   N ${formatNet(row.net)}"
                },
                reasons = saved.reviewReasons
            )
        }

        fun alreadyRead(accepted: ScanIntakeResult.AlreadyRead): ScanNotice {
            val old = accepted.existing.first()
            return ScanNotice(
                title = old.studentName.ifBlank { "Öğrenci no ${old.studentNumber}" },
                identity = identityOf(old.className, old.studentNumber),
                result = "Bu kağıt zaten eklenmişti",
                reasons = emptyList()
            )
        }

        private fun identityOf(className: String, number: String): String = listOfNotNull(
            className.takeIf(String::isNotBlank)?.let { "Sınıf $it" },
            number.takeIf(String::isNotBlank)?.let { "No $it" }
        ).joinToString(" · ")
    }
}

@Composable
private fun ScanNoticePopup(
    modifier: Modifier,
    notice: ScanNotice
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = OptikShape.xl,
        color = Color.Black.copy(alpha = 0.78f),
        contentColor = Color.White,
        shadowElevation = 8.dp
    ) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Text(
                if (notice.reasons.isEmpty()) "✓ ${notice.title}" else "! ${notice.title}",
                fontWeight = FontWeight.Bold,
                fontSize = OptikTextSize.titleLarge
            )
            if (notice.identity.isNotBlank()) {
                Text(
                    notice.identity,
                    color = Color.White.copy(alpha = 0.84f),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Text(notice.result, fontWeight = FontWeight.SemiBold, fontSize = OptikTextSize.title)
            notice.reasons.forEach { reason ->
                Text(
                    "Kontrol: $reason",
                    color = OptikOverlay.trackingAccent,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

private fun formatNet(value: Double): String = String.format(TurkishText.LOCALE, "%.2f", value)

@Composable
private fun ScannerError(message: String, onBack: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(message, color = MaterialTheme.colorScheme.error)
        TextButton(onClick = onBack) { Text("Sınava dön") }
    }
}

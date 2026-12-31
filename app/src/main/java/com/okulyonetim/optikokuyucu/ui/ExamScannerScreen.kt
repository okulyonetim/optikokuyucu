package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.okulyonetim.optikokuyucu.camera.LiveOmrReadResult
import com.okulyonetim.optikokuyucu.exam.ExamParticipant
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
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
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
    // Papers whose student the teacher still has to pick, the first one is on screen.
    var nameless by remember { mutableStateOf<List<NamelessPaper>>(emptyList()) }
    var assigning by remember { mutableStateOf(false) }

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

    fun askForStudent(saved: ScanIntakeResult.Saved) {
        // The last sheet may still arrive while the screen is being closed.
        if (worker.isShutdown) return
        worker.execute {
            val choices = runCatching { intake.studentChoices() }.getOrNull()?.takeUnless { it.isEmpty } ?: return@execute
            mainExecutor.execute { nameless = nameless + NamelessPaper(saved, choices) }
        }
    }

    fun assign(paper: NamelessPaper, student: ExamParticipant) {
        assigning = true
        worker.execute {
            val outcome = runCatching { intake.assign(paper.saved.row.scanRecordId, student) }
            // The next paper must not be offered the student who has just been taken.
            val choices = runCatching { intake.studentChoices() }.getOrNull()
            mainExecutor.execute {
                assigning = false
                outcome.onSuccess { saved ->
                    nameless = (nameless - paper).map { waiting -> choices?.let { NamelessPaper(waiting.saved, it) } ?: waiting }
                    progress = saved.progress
                    notice = ScanNotice.of(saved)
                }.onFailure { errorMessage = it.message ?: "Öğrenci kaydedilemedi." }
            }
        }
    }

    fun onSheetRead(result: LiveOmrReadResult): ScanFeedback {
        val outcome = runCatching { intake.accept(result) }
        mainExecutor.execute {
            outcome.onSuccess { accepted ->
                when (accepted) {
                    is ScanIntakeResult.Saved -> {
                        showSaved(accepted)
                        if (accepted.lacksStudent) askForStudent(accepted)
                    }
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
            subtitle = progress.label,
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
                    .padding(top = 84.dp, start = OptikSpacing.md, end = OptikSpacing.md),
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
                val classText = old.className.takeIf { it.isNotBlank() }?.let { ", $it" }.orEmpty()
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

    nameless.firstOrNull()?.takeIf { pendingSheets.isEmpty() }?.let { paper ->
        ScanStudentPicker(
            paper = paper,
            waiting = nameless.size,
            templateSelection = exam.templateSelection,
            enabled = !assigning,
            onPick = { student -> assign(paper, student) },
            onLater = { nameless = nameless - paper }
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
    val net: String?,
    val reasons: List<String>
) {
    companion object {
        fun of(saved: ScanIntakeResult.Saved): ScanNotice {
            val row = saved.row
            return ScanNotice(
                title = row.studentName.ifBlank { "İsimsiz öğrenci" },
                identity = identityOf(row.className, row.studentNumber),
                result = if (row.net == null) "Cevap anahtarı yok" else "${row.correct} doğru, ${row.wrong} yanlış, ${row.blank} boş",
                net = row.net?.let(::formatNet),
                reasons = saved.reviewReasons
            )
        }

        fun alreadyRead(accepted: ScanIntakeResult.AlreadyRead): ScanNotice {
            val old = accepted.existing.first()
            return ScanNotice(
                title = old.studentName.ifBlank { "Öğrenci ${old.studentNumber}" },
                identity = identityOf(old.className, old.studentNumber),
                result = "Bu kağıt zaten eklenmişti",
                net = null,
                reasons = emptyList()
            )
        }

        private fun identityOf(className: String, number: String): String =
            listOf(className, number).filter(String::isNotBlank).joinToString("  ")
    }
}

@Composable
private fun ScanNoticePopup(modifier: Modifier, notice: ScanNotice) {
    val clean = notice.reasons.isEmpty()
    val tint = if (clean) OptikOverlay.locked else OptikOverlay.trackingAccent
    ProductPanel(
        modifier = modifier.fillMaxWidth(),
        color = OptikOverlay.panel,
        contentColor = OptikOverlay.panelContent
    ) {
        Row(
            modifier = Modifier.padding(OptikSpacing.lg),
            horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                if (clean) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = if (clean) "Okundu" else "Kontrol gerekiyor",
                tint = tint,
                modifier = Modifier.size(26.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)) {
                Text(notice.title, style = MaterialTheme.typography.titleMedium)
                if (notice.identity.isNotBlank()) {
                    Text(notice.identity, style = MaterialTheme.typography.bodyMedium, color = OptikOverlay.panelMuted)
                }
                Text(notice.result, style = MaterialTheme.typography.bodyMedium)
                notice.reasons.forEach { reason ->
                    Text(reason, style = MaterialTheme.typography.bodyMedium, color = tint)
                }
            }
            if (notice.net != null) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(notice.net, style = numeralStyle(OptikTextSize.display))
                    Text("net", style = MaterialTheme.typography.bodySmall, color = OptikOverlay.panelMuted)
                }
            }
        }
    }
}

private fun formatNet(value: Double): String = String.format(TurkishText.LOCALE, "%.2f", value)

@Composable
private fun ScannerError(message: String, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        ProductTopBar(title = "Kağıt oku", onBack = onBack)
        ProductEmptyState(
            title = "Kağıt okunamıyor",
            body = message,
            action = { ProductPrimaryButton("Sınava dön", onBack) }
        )
    }
}

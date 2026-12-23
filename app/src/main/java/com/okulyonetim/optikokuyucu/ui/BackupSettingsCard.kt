package com.okulyonetim.optikokuyucu.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.backup.DeviceBackupService
import com.okulyonetim.optikokuyucu.backup.RestoreSummary
import com.okulyonetim.optikokuyucu.text.TurkishText
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class BackupProgress(val title: String, val done: Int = 0, val total: Int = 0)

@Composable
fun BackupSettingsCard() {
    val context = LocalContext.current
    val feedback = LocalAppFeedback.current
    val scope = rememberCoroutineScope()
    val service = remember(context) { DeviceBackupService(context) }
    val prefs = remember(context) { context.getSharedPreferences("omr-backup", Context.MODE_PRIVATE) }
    var lastBackupMs by remember { mutableLongStateOf(prefs.getLong(KEY_LAST_BACKUP, 0L)) }
    var progress by remember { mutableStateOf<BackupProgress?>(null) }
    var restoreUri by remember { mutableStateOf<Uri?>(null) }
    var restored by remember { mutableStateOf<RestoreSummary?>(null) }

    fun <T> run(title: String, failure: String, work: () -> T, onDone: (T) -> Unit) {
        progress = BackupProgress(title)
        scope.launch {
            // Leaving the page must not leave a half-written backup behind.
            val outcome = runCatching { withContext(Dispatchers.IO + NonCancellable) { work() } }
            progress = null
            outcome.onSuccess(onDone).onFailure { feedback.error("$failure: ${it.message ?: it.javaClass.simpleName}") }
        }
    }

    fun report(done: Int, total: Int) {
        // Compose state may be written from any thread; a few updates are enough for a progress bar.
        if (done == total || done % 5 == 0) progress = progress?.copy(done = done, total = total)
    }

    val createLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ZIP)) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        run("Yedek hazırlanıyor…", "Yedek alınamadı", {
            requireNotNull(context.contentResolver.openOutputStream(uri, "w")) { "Dosya açılamadı." }
                .use { output -> service.export(output, ::report) }
        }) { summary ->
            lastBackupMs = System.currentTimeMillis()
            prefs.edit().putLong(KEY_LAST_BACKUP, lastBackupMs).apply()
            feedback.success("Yedek alındı · ${summary.exams} sınav · ${summary.papers} kağıt · ${summary.students} öğrenci")
        }
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> restoreUri = uri }

    ProductSettingsSection(
        title = "Yedekleme",
        description = "Okul Yönetim'e yalnız sonuçlar gönderilir. Kağıt taramaları, cevap anahtarları ve formlar için bu telefondan yedek alın.",
        accentColor = MaterialTheme.colorScheme.primary
    ) {
        Text(
            if (lastBackupMs == 0L) "Henüz yedek alınmadı." else "Son yedek: ${formatDate(lastBackupMs)}",
            fontSize = OptikTextSize.small,
            fontWeight = FontWeight.SemiBold
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                modifier = Modifier.weight(1f),
                onClick = { createLauncher.launch("optik-yedek-${LocalDate.now()}.zip") },
                shape = OptikShape.md
            ) { Text("Yedek Al") }
            OutlinedButton(
                modifier = Modifier.weight(1f),
                onClick = { openLauncher.launch(arrayOf(ZIP, "application/octet-stream", "application/x-zip-compressed")) },
                shape = OptikShape.md
            ) { Text("Geri Yükle") }
        }
        Text(
            "Yedek dosyası öğrenci adlarını ve kağıtlarını içerir. Yalnız sizin erişebildiğiniz bir yerde saklayın.",
            fontSize = OptikTextSize.micro,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    progress?.let { current ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(current.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (current.total > 0) {
                        LinearProgressIndicator(
                            progress = { current.done.toFloat() / current.total },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("${current.done} / ${current.total} dosya", fontSize = OptikTextSize.small)
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {}
        )
    }

    restoreUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { restoreUri = null },
            title = { Text("Yedekten geri yüklensin mi?") },
            text = {
                Text(
                    "Yedekteki kayıtlar bu telefona eklenir. Telefonda zaten bulunan sınav, kağıt ve öğrenciler " +
                        "değiştirilmez veya silinmez."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    restoreUri = null
                    run("Geri yükleniyor…", "Geri yüklenemedi", {
                        requireNotNull(context.contentResolver.openInputStream(uri)) { "Dosya açılamadı." }
                            .use { input -> service.restore(input, ::report) }
                    }) { restored = it }
                }) { Text("Geri Yükle") }
            },
            dismissButton = { TextButton(onClick = { restoreUri = null }) { Text("Vazgeç") } }
        )
    }

    restored?.let { summary ->
        AlertDialog(
            onDismissRequest = { restored = null },
            title = { Text("Geri yükleme tamamlandı") },
            text = {
                Text(
                    buildString {
                        append("Yedek tarihi: ${formatDate(summary.createdAtEpochMs)}\n\n")
                        append("${summary.newExams} yeni sınav\n")
                        if (summary.extendedExams > 0) append("${summary.extendedExams} sınava eksik kağıtlar eklendi\n")
                        append("${summary.newPapers} kağıt\n${summary.newStudents} öğrenci\n${summary.newForms} optik form")
                        if (summary.hiddenExams > 0) {
                            append("\n\n${summary.hiddenExams} sınav başka bir hesaba ait; o hesapla giriş yapınca görünür.")
                        }
                    }
                )
            },
            confirmButton = { TextButton(onClick = { restored = null }) { Text("Tamam") } }
        )
    }
}

private const val ZIP = "application/zip"
private const val KEY_LAST_BACKUP = "last-backup-ms"

private fun formatDate(epochMs: Long): String =
    SimpleDateFormat("d MMMM yyyy HH:mm", TurkishText.LOCALE).format(Date(epochMs))

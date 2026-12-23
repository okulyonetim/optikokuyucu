package com.okulyonetim.optikokuyucu.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.BuildConfig
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import com.okulyonetim.optikokuyucu.update.ApkCheck
import com.okulyonetim.optikokuyucu.update.AppUpdateInfo
import com.okulyonetim.optikokuyucu.update.AppUpdateManager
import com.okulyonetim.optikokuyucu.update.StartupUpdatePrompt
import java.io.File
import kotlinx.coroutines.launch

@Composable
internal fun AppUpdateSettingsCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var update by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var downloadedApk by remember { mutableStateOf<File?>(null) }
    var status by remember { mutableStateOf("Güncellemeler GitHub üzerinden güvenli biçimde kontrol edilir.") }

    fun launchDownloadedInstaller() {
        val apk = downloadedApk ?: return
        // Reject a wrong-key / wrong-package APK before Android shows its vague conflict dialog.
        val check = AppUpdateManager.verifyDownloadedApk(context, apk)
        if (check is ApkCheck.Problem) {
            status = check.message
            return
        }
        runCatching { AppUpdateManager.launchInstaller(context, apk) }
            .onSuccess { status = "Android güncelleme ekranı açıldı." }
            .onFailure { error -> status = "Kurulum başlatılamadı: ${error.message ?: "Bilinmeyen hata"}" }
    }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (AppUpdateManager.canInstallPackages(context)) {
            launchDownloadedInstaller()
        } else {
            status = "Güncelleme için bu uygulamaya 'Bilinmeyen uygulamaları yükle' izni verin."
        }
    }

    fun checkForUpdate() {
        if (checking || downloading) return
        scope.launch {
            checking = true
            status = "Yeni sürüm kontrol ediliyor…"
            runCatching { AppUpdateManager.checkForUpdate() }
                .onSuccess { found ->
                    StartupUpdatePrompt.recordCheck(context)
                    update = found
                    downloadedApk = null
                    status = if (found == null) {
                        "Uygulama güncel."
                    } else {
                        "Yeni sürüm hazır: ${found.versionName}"
                    }
                }
                .onFailure { error ->
                    update = null
                    status = "Güncelleme kontrol edilemedi: ${error.message ?: "Bağlantı hatası"}"
                }
            checking = false
        }
    }

    fun downloadAndInstall() {
        val currentUpdate = update ?: return
        if (downloading) return
        scope.launch {
            downloading = true
            progress = null
            status = "Sürüm ${currentUpdate.versionName} indiriliyor…"
            runCatching {
                AppUpdateManager.downloadApk(context.applicationContext, currentUpdate) { done, total ->
                    if (total > 0L) {
                        val fraction = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        progress = fraction
                        status = "Sürüm ${currentUpdate.versionName} indiriliyor… %${(fraction * 100).toInt()}"
                    }
                }
            }
                .onSuccess { apk ->
                    downloadedApk = apk
                    if (AppUpdateManager.canInstallPackages(context)) {
                        launchDownloadedInstaller()
                    } else {
                        status = "Android'ın yükleme izni gerekiyor. Açılan ekranda izni etkinleştirin."
                        unknownSourcesLauncher.launch(AppUpdateManager.unknownSourcesIntent(context))
                    }
                }
                .onFailure { error ->
                    status = "Güncelleme indirilemedi: ${error.message ?: "Bağlantı hatası"}"
                }
            downloading = false
            progress = null
        }
    }

    // The hourly GitHub budget is shared by every phone on the school network, so opening the
    // settings page only re-checks automatically when the startup check has not just done so.
    LaunchedEffect(Unit) {
        if (StartupUpdatePrompt.shouldAutoCheck(context)) checkForUpdate()
    }

    ProductSettingsSection(title = "Uygulama sürümü") {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)) {
                Text(BuildConfig.VERSION_NAME, style = numeralStyle(OptikTextSize.heading))
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (checking || downloading) CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
        }

        update?.let { available ->
            ProductNotice("Yeni sürüm hazır: ${available.versionName}", tone = ProductBadgeTone.GREEN)
            available.notes.trim().takeIf { it.isNotEmpty() }?.let { notes ->
                Text(notes.take(260), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        progress?.let { fraction ->
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        }

        if (update != null) {
            ProductPrimaryButton(
                text = if (downloading) "İndiriliyor…" else "İndir ve güncelle",
                onClick = ::downloadAndInstall,
                modifier = Modifier.fillMaxWidth(),
                enabled = !checking && !downloading
            )
        }
        ProductSecondaryButton(
            modifier = Modifier.fillMaxWidth(),
            enabled = !checking && !downloading,
            onClick = ::checkForUpdate
        ) {
            Text(
                when {
                    checking -> "Kontrol ediliyor…"
                    update == null -> "Güncellemeyi kontrol et"
                    else -> "Yeniden kontrol et"
                },
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

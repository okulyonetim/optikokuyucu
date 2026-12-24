package com.okulyonetim.optikokuyucu.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.okulyonetim.optikokuyucu.school.SchoolExamCloudSyncResult
import com.okulyonetim.optikokuyucu.school.SchoolOfflineSessionPolicy
import com.okulyonetim.optikokuyucu.school.SchoolPortalManager
import com.okulyonetim.optikokuyucu.school.SchoolSyncAccessPolicy
import com.okulyonetim.optikokuyucu.school.SchoolUserProfile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

data class SchoolAccountUi(
    val profile: SchoolUserProfile,
    val directoryStatus: String,
    val cloudStatus: String,
    val syncDirectoryNow: suspend () -> String,
    val syncCloudNow: suspend () -> String,
    val signOut: () -> Unit
)

val LocalSchoolAccount = staticCompositionLocalOf<SchoolAccountUi?> { null }

private fun syncTime(epochMs: Long): String =
    SimpleDateFormat("d MMMM HH:mm", Locale.forLanguageTag("tr-TR")).format(Date(epochMs))

/**
 * Reuses the Okul Yönetim username/password account. A previously authenticated device may open
 * with its cached session while offline; cloud refresh and student synchronization happen in the
 * background whenever the server is reachable.
 */
@Composable
fun SchoolPortalGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val manager = remember(context) { SchoolPortalManager.get(context.applicationContext) }
    val cachedSession = remember(manager) { manager.cachedSession() }
    var profile by remember {
        mutableStateOf(
            cachedSession
                ?.takeIf { SchoolOfflineSessionPolicy.canOpenCached(it) }
                ?.profile
        )
    }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }
    var directoryStatus by remember { mutableStateOf("") }
    var cloudStatus by remember { mutableStateOf("") }

    suspend fun syncDirectory(): String = withContext(Dispatchers.IO) {
        val result = manager.syncDirectory()
        "${result.importedStudents} öğrenci Okul Yönetim ile eşitlendi"
    }

    /** Why something still waits: the used-up quota is no connection problem and passes by itself. */
    fun waiting(otherwise: String): String = if (manager.cloudQuotaUsedUp) {
        "Günlük bulut kotası doldu. Bilgiler telefonda, kota yenilenince gönderilecek"
    } else {
        otherwise
    }

    fun describe(result: SchoolExamCloudSyncResult?): String {
        if (result == null) return cloudStatus.ifBlank { "Sınav verileri güncel" }
        return when {
            result.failures.isNotEmpty() -> waiting("${result.syncedStudentResults} sonuç gönderildi, ${result.failures.size} hata var")
            result.skippedWithoutStudentIdentity > 0 ->
                "${result.syncedStudentResults} sonuç gönderildi, ${result.skippedWithoutStudentIdentity} eşleşmeyen kağıt telefonda kaldı"
            result.skippedWithoutPermission > 0 -> "${result.syncedStudentResults} sonuç gönderildi, bazı bulut işlemleri için yetki yok"
            else -> "${result.syncedStudentResults} öğrenci sonucu Okul Yönetim'e gönderildi"
        }
    }

    suspend fun syncCloud(force: Boolean): String {
        val result = withContext(Dispatchers.IO) { manager.syncExamsAndResults(force) }
        return describe(result)
    }

    LaunchedEffect(profile?.uid) {
        val initialProfile = profile ?: return@LaunchedEffect
        val activeProfile = runCatching {
            withContext(Dispatchers.IO) { manager.refreshProfile() }
        }.onSuccess { refreshed ->
            profile = refreshed.profile
        }.getOrNull()?.profile ?: initialProfile

        runCatching {
            withContext(Dispatchers.IO) { manager.refreshInstitutionInfo() }
        }

        if (activeProfile.admin) {
            runCatching {
                withContext(Dispatchers.IO) { manager.migrateLegacyAdminContent() }
            }
        }

        if (SchoolSyncAccessPolicy.canSyncDirectory(activeProfile)) {
            // Reading every student at each start used up the shared daily quota; twice a day is enough.
            runCatching { withContext(Dispatchers.IO) { manager.syncDirectoryIfDue() } }
                .onSuccess { directoryStatus = "Son eşitleme ${syncTime(manager.lastDirectorySyncMs())}" }
                .onFailure { directoryStatus = if (manager.cloudQuotaUsedUp) "Günlük bulut kotası doldu, telefondaki liste kullanılıyor" else "Telefondaki liste kullanılıyor" }
        } else {
            directoryStatus = "Öğretmen hesabında yönetici eşitlemesi kapalı"
        }

        if (SchoolSyncAccessPolicy.canSyncTemplates(activeProfile)) {
            runCatching {
                withContext(Dispatchers.IO) { manager.syncTemplatesIfDue() }
            }
        }
        runCatching {
            withContext(Dispatchers.IO) { manager.refreshExamCatalogIfDue() }
        }
        // Only exams that changed since their last upload are sent; the button in Ayarlar sends all.
        runCatching { syncCloud(force = false) }
            .onSuccess { cloudStatus = it }
            .onFailure { cloudStatus = waiting("Sonuçlar telefonda, bağlantı kurulunca gönderilecek") }
    }

    // Local OMR work remains offline-first. An idle check only compares a counter in memory; disk and
    // Firestore are touched after an exam, paper, correction or answer key has really changed.
    LaunchedEffect(profile?.uid, Unit) {
        if (profile == null) return@LaunchedEffect
        while (true) {
            delay(10_000)
            runCatching { withContext(Dispatchers.IO) { manager.syncExamsAndResultsIfDue() } }
                .onSuccess { result -> if (result != null) cloudStatus = describe(result) }
                .onFailure { cloudStatus = waiting("Sonuçlar telefonda, bağlantı kurulunca gönderilecek") }
        }
    }

    val signedIn = profile
    if (signedIn != null) {
        val account = SchoolAccountUi(
            profile = signedIn,
            directoryStatus = directoryStatus,
            cloudStatus = cloudStatus,
            syncDirectoryNow = {
                runCatching { syncDirectory() }
                    .onSuccess { directoryStatus = it }
                    .onFailure { directoryStatus = it.message ?: "Öğrenciler eşitlenemedi" }
                    .getOrThrow()
            },
            syncCloudNow = {
                runCatching {
                    withContext(Dispatchers.IO) {
                        manager.refreshInstitutionInfo()
                        if (SchoolSyncAccessPolicy.canSyncTemplates(signedIn)) {
                            manager.syncTemplates()
                        }
                        manager.refreshExamCatalog()
                    }
                    syncCloud(force = true)
                }
                    .onSuccess { cloudStatus = it }
                    .onFailure { cloudStatus = it.message ?: "Bulut senkronu başarısız" }
                    .getOrThrow()
            },
            signOut = {
                manager.signOut()
                profile = null
                password = ""
                directoryStatus = ""
                cloudStatus = ""
            }
        )
        CompositionLocalProvider(LocalSchoolAccount provides account) {
            content()
        }
        return
    }

    OptikProductTheme {
        SchoolLoginScreen(
            username = username,
            onUsernameChange = {
                username = it
                errorMessage = ""
            },
            password = password,
            onPasswordChange = {
                password = it
                errorMessage = ""
            },
            working = working,
            errorMessage = errorMessage,
            onSubmit = {
                if (!working && username.isNotBlank() && password.isNotBlank()) {
                    working = true
                    errorMessage = ""
                }
            }
        )

        LaunchedEffect(working) {
            if (!working) return@LaunchedEffect
            val outcome = runCatching {
                withContext(Dispatchers.IO) { manager.signIn(username, password) }
            }
            outcome.onSuccess { session ->
                profile = session.profile
                password = ""
            }.onFailure { error ->
                errorMessage = error.message ?: "Giriş yapılamadı."
            }
            working = false
        }
    }
}

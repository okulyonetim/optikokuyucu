package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.okulyonetim.optikokuyucu.school.SchoolSyncAccessPolicy
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import kotlinx.coroutines.launch

@Composable
fun SchoolAccountSettingsCard() {
    val account = LocalSchoolAccount.current
    val scope = rememberCoroutineScope()
    var workingAction by remember { mutableStateOf<String?>(null) }
    var actionStatus by remember { mutableStateOf("") }

    ProductSettingsSection(
        title = "Okul Yönetim hesabı"
    ) {
        if (account == null) {
            Text(
                "Okul Yönetim oturumu bulunamadı.",
                fontSize = OptikTextSize.micro,
                color = MaterialTheme.colorScheme.error
            )
            return@ProductSettingsSection
        }

        val teacherAccount = SchoolSyncAccessPolicy.isTeacher(account.profile)

        Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md), verticalAlignment = Alignment.CenterVertically) {
            Text(
                account.profile.displayName.ifBlank { account.profile.username },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall
            )
            ProductStatusBadge("Bağlı", ProductBadgeTone.GREEN)
        }
        Column(verticalArrangement = Arrangement.spacedBy(OptikSpacing.xs)) {
            if (teacherAccount) {
                AccountStatusLine("Öğretmen hesabı", "yalnız sınav sonuçları gönderilir")
            } else {
                AccountStatusLine("Öğrenciler", account.directoryStatus.ifBlank { "henüz eşitlenmedi" })
            }
            AccountStatusLine(
                if (teacherAccount) "Sonuçlar" else "Sınavlar",
                account.cloudStatus.ifBlank { "henüz eşitlenmedi" }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
        ) {
            if (!teacherAccount) {
                ProductSecondaryButton(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = OptikSpacing.sm),
                    enabled = workingAction == null,
                    onClick = {
                        workingAction = "directory"
                        actionStatus = ""
                        scope.launch {
                            runCatching { account.syncDirectoryNow() }
                                .onSuccess { actionStatus = it }
                                .onFailure { actionStatus = it.message ?: "Öğrenciler eşitlenemedi." }
                            workingAction = null
                        }
                    }
                ) {
                    Text(
                        if (workingAction == "directory") "Eşitleniyor…" else "Öğrencileri eşitle",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            ProductSecondaryButton(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = OptikSpacing.sm),
                enabled = workingAction == null,
                onClick = {
                    workingAction = "cloud"
                    actionStatus = ""
                    scope.launch {
                        runCatching { account.syncCloudNow() }
                            .onSuccess { actionStatus = it }
                            .onFailure {
                                actionStatus = it.message ?: if (teacherAccount) {
                                    "Sonuçlar eşitlenemedi."
                                } else {
                                    "Sınav ve sonuçlar eşitlenemedi."
                                }
                            }
                        workingAction = null
                    }
                }
            ) {
                Text(
                    if (workingAction == "cloud") {
                        "Eşitleniyor…"
                    } else if (teacherAccount) {
                        "Sonuçları eşitle"
                    } else {
                        "Sınavları eşitle"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (actionStatus.isNotBlank()) {
            Text(
                actionStatus,
                fontSize = OptikTextSize.micro,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        TextButton(
            modifier = Modifier.align(Alignment.End),
            enabled = workingAction == null,
            onClick = account.signOut
        ) {
            Text("Çıkış yap", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun AccountStatusLine(label: String, value: String) {
    Text(
        "$label: $value",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

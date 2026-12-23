package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.okulyonetim.optikokuyucu.ui.theme.OptikDarkExtendedColors
import com.okulyonetim.optikokuyucu.ui.theme.OptikLightExtendedColors
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTheme
import kotlinx.coroutines.delay

enum class AppFeedbackTone {
    SUCCESS,
    INFO,
    WARNING,
    ERROR
}

data class AppFeedbackMessage(
    val text: String,
    val tone: AppFeedbackTone,
    val id: Long = System.nanoTime()
)

class AppFeedbackController internal constructor(
    private val publish: (AppFeedbackMessage) -> Unit
) {
    fun show(text: String, tone: AppFeedbackTone = AppFeedbackTone.INFO) {
        if (text.isNotBlank()) publish(AppFeedbackMessage(text.trim(), tone))
    }

    fun success(text: String) = show(text, AppFeedbackTone.SUCCESS)
    fun info(text: String) = show(text, AppFeedbackTone.INFO)
    fun warning(text: String) = show(text, AppFeedbackTone.WARNING)
    fun error(text: String) = show(text, AppFeedbackTone.ERROR)
}

val LocalAppFeedback = staticCompositionLocalOf { AppFeedbackController {} }

@Composable
fun AppFeedbackProvider(content: @Composable () -> Unit) {
    var message by remember { mutableStateOf<AppFeedbackMessage?>(null) }
    val controller = remember { AppFeedbackController { message = it } }

    LaunchedEffect(message?.id) {
        val current = message ?: return@LaunchedEffect
        delay(
            when (current.tone) {
                AppFeedbackTone.SUCCESS -> 2200L
                AppFeedbackTone.INFO -> 2600L
                AppFeedbackTone.WARNING -> 4200L
                AppFeedbackTone.ERROR -> 4800L
            }
        )
        if (message?.id == current.id) message = null
    }

    CompositionLocalProvider(LocalAppFeedback provides controller) {
        Box(modifier = Modifier.fillMaxSize()) {
            content()
            message?.let { AppFeedbackPopup(it) }
        }
    }
}

@Composable
private fun AppFeedbackPopup(message: AppFeedbackMessage) {
    // Koyu şerit her iki temada da sayfadan ayrılır; tonu yalnız simge taşır.
    val colors = if (OptikTheme.isDark) OptikLightExtendedColors.result else OptikDarkExtendedColors.result
    val (icon, tint) = when (message.tone) {
        AppFeedbackTone.SUCCESS -> Icons.Rounded.CheckCircle to colors.correct
        AppFeedbackTone.INFO -> Icons.Rounded.Info to colors.info
        AppFeedbackTone.WARNING -> Icons.Rounded.ErrorOutline to colors.warning
        AppFeedbackTone.ERROR -> Icons.Rounded.Cancel to colors.wrong
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(100f),
        contentAlignment = Alignment.TopCenter
    ) {
        Surface(
            modifier = Modifier
                .statusBarsPadding()
                .padding(horizontal = OptikSpacing.page, vertical = OptikSpacing.sm)
                .semantics { liveRegion = LiveRegionMode.Polite },
            shape = OptikShape.md,
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shadowElevation = 8.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = OptikSpacing.lg, vertical = OptikSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                Text(message.text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
fun AppConfirmationDialog(
    title: String,
    message: String,
    confirmText: String = "Onayla",
    dismissText: String = "Vazgeç",
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    confirmText,
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(dismissText) }
        }
    )
}

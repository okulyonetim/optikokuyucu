package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerItems
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTemplateSelfTest
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTemplateSelfTestResult
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Finds reading problems before the form is printed for a whole school. */
@Composable
internal fun DesignerSelfTestCard(document: DesignerDocument, openCvReady: Boolean) {
    if (DesignerItems.all(document).isEmpty()) return
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    // A result belongs to the form it was made with and disappears with the next change.
    var result by remember(document) { mutableStateOf<DesignerTemplateSelfTestResult?>(null) }
    var failure by remember(document) { mutableStateOf<String?>(null) }

    ProductSettingsSection(
        title = "Formu sına",
        description = "Uygulama formu kendisi doldurup okur; baskıya gerek kalmadan sorun varsa görürsün.",
        modifier = Modifier.fillMaxWidth()
    ) {
        ProductSecondaryButton(
            modifier = Modifier.fillMaxWidth(),
            enabled = openCvReady && !running,
            onClick = {
                running = true
                scope.launch {
                    val outcome = withContext(Dispatchers.Default) { runCatching { DesignerTemplateSelfTest.run(document) } }
                    running = false
                    result = outcome.getOrNull()
                    failure = outcome.exceptionOrNull()?.let { "Sınama yapılamadı: ${it.message ?: it.javaClass.simpleName}" }
                }
            }
        ) { Text(if (running) "Sınanıyor…" else "Sınamayı başlat", style = MaterialTheme.typography.labelLarge) }

        failure?.let { ProductNotice(it, tone = ProductBadgeTone.RED) }
        result?.let { shown ->
            ProductNotice(
                if (shown.passed) "Form sorunsuz okunuyor" else "Formda okuma sorunu var",
                tone = if (shown.passed) ProductBadgeTone.GREEN else ProductBadgeTone.RED
            )
            shown.steps.forEach { step ->
                Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
                    Icon(
                        if (step.passed) Icons.Rounded.Check else Icons.Rounded.Close,
                        contentDescription = if (step.passed) "Geçti" else "Geçmedi",
                        modifier = Modifier.size(20.dp),
                        tint = if (step.passed) OptikTheme.result.correct else OptikTheme.result.wrong
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(step.title, style = MaterialTheme.typography.titleSmall)
                        Text(step.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

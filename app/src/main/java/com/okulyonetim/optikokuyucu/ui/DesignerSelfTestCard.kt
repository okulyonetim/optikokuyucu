package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerItems
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTemplateSelfTest
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTemplateSelfTestResult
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
        title = "Formu Sına",
        description = "Uygulama formu kendisi doldurup okur: işaretli, boş ve loş ışıkta eğik çekilmiş olarak. Kağıt gerekmez.",
        modifier = Modifier.fillMaxWidth()
    ) {
        Button(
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
        ) { Text(if (running) "Sınanıyor…" else "Formu Sına") }

        failure?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        result?.let { shown ->
            Text(
                if (shown.passed) "✓ Form sorunsuz okunuyor" else "! Formda okuma sorunu var",
                fontWeight = FontWeight.SemiBold,
                color = if (shown.passed) OptikTheme.status.success.content else MaterialTheme.colorScheme.error
            )
            shown.steps.forEach { step ->
                Text(
                    "${if (step.passed) "✓" else "✗"} ${step.title}: ${step.detail}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (step.passed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

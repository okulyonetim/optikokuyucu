package com.okulyonetim.optikokuyucu.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.okulyonetim.optikokuyucu.omr.designer.DesignerA4MultiUpLayout
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerPdfExporter
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTemplateCompiler
import com.okulyonetim.optikokuyucu.omr.designer.FormPrintRegistry
import com.okulyonetim.optikokuyucu.omr.designer.PdfPageProfile
import com.okulyonetim.optikokuyucu.omr.designer.TemplateReadabilityAnalyzer
import com.okulyonetim.optikokuyucu.omr.designer.pdfProfile
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import java.io.ByteArrayOutputStream

/**
 * [saved] must be false while the shown form differs from the stored one. A sheet printed from an
 * unsaved layout can never be read correctly afterwards, because no stored form matches it.
 */
@Composable
fun DesignerPdfExportCard(
    document: DesignerDocument,
    saved: Boolean = true
) {
    val context = LocalContext.current
    val feedback = LocalAppFeedback.current
    val compileResult = remember(document) { runCatching { DesignerTemplateCompiler.compile(document) } }
    val compiled = compileResult.getOrNull()
    val compileIssue = compileResult.exceptionOrNull()
    val selectedProfile = remember(document.formSpec.paperSize, document.formSpec.orientation) {
        document.formSpec.pdfProfile()
    }
    val multiUpPlan = remember(selectedProfile) {
        selectedProfile?.let(DesignerA4MultiUpLayout::planFor)
    }

    if (compiled == null) {
        LaunchedEffect(document.id, document.version, compileIssue?.message) {
            feedback.warning(
                "Formdaki bir öğe sayfa sınırını aşıyor. PDF dışa aktarma geçici olarak kapatıldı; öğeyi küçültün veya sayfanın içine taşıyın."
            )
        }
        ProductNotice(
            "Bir işaret sayfanın dışına taşıyor. Düzeltilene kadar PDF hazırlanamaz." +
                compileIssue?.message?.takeIf(String::isNotBlank)?.let { " ($it)" }.orEmpty(),
            tone = ProductBadgeTone.RED
        )
        return
    }

    val readability = remember(document, compiled) {
        TemplateReadabilityAnalyzer.analyze(document, compiled)
    }
    var pendingProfile by remember { mutableStateOf<PdfPageProfile?>(null) }
    var pendingA4Multi by remember { mutableStateOf(false) }
    var pendingPdfBytes by remember { mutableStateOf<ByteArray?>(null) }
    var previewPdfBytes by remember { mutableStateOf<ByteArray?>(null) }
    var previewProfile by remember { mutableStateOf<PdfPageProfile?>(null) }
    var pdfStatus by remember { mutableStateOf<String?>(null) }

    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val profile = pendingProfile
        if (uri == null || profile == null) {
            if (uri == null) pdfStatus = "PDF oluşturma iptal edildi"
            pendingProfile = null
            pendingA4Multi = false
            pendingPdfBytes = null
            return@rememberLauncherForActivityResult
        }

        val isA4Multi = pendingA4Multi
        val exactPreviewBytes = pendingPdfBytes
        pdfStatus = runCatching {
            val stream = requireNotNull(context.contentResolver.openOutputStream(uri, "w")) {
                "PDF çıktı akışı açılamadı."
            }
            stream.use { output ->
                if (exactPreviewBytes != null) {
                    // Çoklu PDF için önizlenen byte dizisini aynen kaydet: önizleme ile çıktı birebir aynı kalır.
                    output.write(exactPreviewBytes)
                } else if (isA4Multi) {
                    DesignerPdfExporter.exportA4MultiUpCopies(
                        document = document,
                        output = output,
                        sourceProfile = profile
                    )
                } else {
                    DesignerPdfExporter.export(
                        document = document,
                        output = output,
                        profile = profile
                    )
                }
            }
            FormPrintRegistry(context.applicationContext).markPrinted(document)
            if (isA4Multi) {
                val count = DesignerA4MultiUpLayout.planFor(profile)?.itemsPerSheet ?: 1
                "PDF kaydedildi, bir A4'te $count form var."
            } else {
                "${profile.displayName} PDF kaydedildi."
            }
        }.getOrElse { error ->
            "PDF hatası: ${error.message ?: error.javaClass.simpleName}"
        }
        pendingProfile = null
        pendingA4Multi = false
        pendingPdfBytes = null
    }

    val previewBytes = previewPdfBytes
    val previewSourceProfile = previewProfile
    if (previewBytes != null && previewSourceProfile != null) {
        Dialog(
            onDismissRequest = {
                previewPdfBytes = null
                previewProfile = null
            }
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.92f),
                shape = OptikShape.xl,
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 3.dp,
                shadowElevation = 4.dp
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Basılacak sayfa", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        ProductBarAction(Icons.Rounded.Close, "Kapat") {
                            previewPdfBytes = null
                            previewProfile = null
                        }
                    }

                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            pendingProfile = previewSourceProfile
                            pendingA4Multi = true
                            pendingPdfBytes = previewBytes
                            previewPdfBytes = null
                            previewProfile = null
                            pdfStatus = null
                            pdfLauncher.launch(
                                suggestedPdfName(document, previewSourceProfile, a4Multi = true)
                            )
                        },
                        shape = OptikShape.md
                    ) {
                        Text("PDF olarak kaydet", style = MaterialTheme.typography.titleSmall)
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                    ) {
                        PdfReportPreview(
                            pdfBytes = previewBytes,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    val canExport = saved && readability.canSave && pendingProfile == null && selectedProfile != null
    ProductSettingsSection(
        title = "Yazdır",
        description = if (selectedProfile != null) "PDF gerçek boyuttadır; yazıcıda “gerçek boyut” seç."
        else "Bu kağıt türü için PDF hazırlanamıyor."
    ) {
        ProductSecondaryButton(
            modifier = Modifier.fillMaxWidth(),
            enabled = canExport,
            onClick = {
                selectedProfile?.let { profile ->
                    pendingProfile = profile
                    pendingA4Multi = false
                    pendingPdfBytes = null
                    pdfStatus = null
                    pdfLauncher.launch(suggestedPdfName(document, profile, a4Multi = false))
                }
            }
        ) {
            Text(selectedProfile?.let { "${it.displayName} PDF kaydet" } ?: "PDF yok", style = MaterialTheme.typography.labelLarge)
        }

        if (multiUpPlan != null) {
            ProductSecondaryButton(
                modifier = Modifier.fillMaxWidth(),
                enabled = canExport,
                    onClick = {
                    selectedProfile?.let { profile ->
                        pdfStatus = null
                        val generated = runCatching {
                            ByteArrayOutputStream().use { output ->
                                DesignerPdfExporter.exportA4MultiUpCopies(
                                    document = document,
                                    output = output,
                                    sourceProfile = profile
                                )
                                output.toByteArray()
                            }
                        }
                        generated.onSuccess { bytes ->
                            previewPdfBytes = bytes
                            previewProfile = profile
                            pdfStatus = "A4 çoklu PDF önizlemesi hazır."
                        }.onFailure { error ->
                            pdfStatus = "PDF önizleme hatası: ${error.message ?: error.javaClass.simpleName}"
                            feedback.error(pdfStatus ?: "PDF önizlenemedi.")
                        }
                    }
                }
            ) {
                Text("Bir A4'e ${multiUpPlan.itemsPerSheet} form", style = MaterialTheme.typography.labelLarge)
            }
        }

        if (!saved) {
            ProductNotice("Önce formu kaydet. Kaydedilmemiş yerleşimin baskısı sonradan okunamaz.", tone = ProductBadgeTone.ORANGE)
        }
        if (!readability.canSave) {
            ProductNotice("Okunabilirlik sorunları giderilene kadar PDF hazırlanamaz.", tone = ProductBadgeTone.RED)
        }
        pdfStatus?.let { ProductNotice(it) }
    }
}

private fun suggestedPdfName(
    document: DesignerDocument,
    profile: PdfPageProfile,
    a4Multi: Boolean
): String {
    val safeName = document.name
        .replace(Regex("[^\\p{L}\\p{N}._-]+"), "_")
        .trim('_')
        .ifBlank { "optik-form" }
    return if (a4Multi) {
        "$safeName-${profile.displayName}-A4-coklu.pdf"
    } else {
        "$safeName-${profile.displayName}.pdf"
    }
}

package com.okulyonetim.optikokuyucu.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.okulyonetim.optikokuyucu.omr.designer.DesignerAreaCatalog
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerImageElement
import com.okulyonetim.optikokuyucu.omr.designer.DesignerPageGeometry
import com.okulyonetim.optikokuyucu.omr.designer.DesignerPersonalizedField
import com.okulyonetim.optikokuyucu.omr.designer.DesignerPersonalizedTextBinding
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTextElement
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTextPresets
import com.okulyonetim.optikokuyucu.ui.theme.OptikOverlay
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing

@Composable
internal fun DescriptionAreaEditorScreen(
    document: DesignerDocument,
    draft: DesignerTextElement,
    onDraftChange: (DesignerTextElement) -> Unit,
    onCancel: () -> Unit,
    onComplete: (DesignerTextElement) -> Unit
) {
    val personalizedField = DesignerPersonalizedTextBinding.fieldForId(draft.id)
    val isNew = document.visualElements.none { it.id == draft.id }
    val issue = DesignerAreaCatalog.descriptionAreaIssue(document, draft)
    AreaEditorScaffold(
        title = personalizedField?.displayName ?: if (draft.id.startsWith("side-text-")) "Kenar yazısı" else "Yazı alanı",
        completeEnabled = issue == null,
        onCancel = onCancel,
        onComplete = { onComplete(draft) }
    ) {
        // Yeni alan boş açılır; daha yazmadan hata gösterme, "Tamam" zaten kapalı.
        if (issue != null && !(isNew && draft.text.isBlank())) ProductNotice(issue, tone = ProductBadgeTone.RED)
        if (isNew) {
            ProductSettingsSection("Hazır başla", "Kimlik satırı adı, numarayı ve sınıfı kendiliğinden doldurur.") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
                ) {
                    ProductFilterPill("Kimlik satırı", selected = personalizedField == DesignerPersonalizedField.STUDENT_IDENTITY_LINE) {
                        onDraftChange(DesignerTextPresets.studentIdentityLine(document, draft))
                    }
                    ProductFilterPill("Sol kenar yazısı", selected = draft.id.startsWith("side-text-") && draft.rotationDegrees == 270) {
                        onDraftChange(DesignerTextPresets.sideText(document, draft, rightSide = false))
                    }
                    ProductFilterPill("Sağ kenar yazısı", selected = draft.id.startsWith("side-text-") && draft.rotationDegrees == 90) {
                        onDraftChange(DesignerTextPresets.sideText(document, draft, rightSide = true))
                    }
                }
            }
        }
        ProductSettingsSection("Yazı") {
            if (personalizedField != null) {
                AreaSwitch(
                    "Etiketi göster",
                    if (draft.showPersonalizedLabel) "Etiket ve değer birlikte yazar" else "Yalnız değer yazar",
                    draft.showPersonalizedLabel
                ) { onDraftChange(draft.copy(showPersonalizedLabel = it)) }
            }
            ProductTextField(
                modifier = Modifier.fillMaxWidth(),
                value = draft.text,
                onValueChange = { if (it.length <= 2_000) onDraftChange(draft.copy(text = it)) },
                label = { Text(if (personalizedField == null) "Metin" else "Etiket") },
                supportingText = {
                    Text(
                        when {
                            personalizedField == null -> "${draft.text.length} / 2000"
                            personalizedField == DesignerPersonalizedField.STUDENT_IDENTITY_LINE ->
                                "Örnek: AD SOYAD: ALİ YILMAZ • NUMARA: 123456 • SINIF: 8/A"
                            draft.showPersonalizedLabel -> "Örnek: ${DesignerPersonalizedTextBinding.render(draft, "ÖRNEK DEĞER")}"
                            else -> "Örnek: ÖRNEK DEĞER"
                        }
                    )
                },
                minLines = if (personalizedField == null && draft.rotationDegrees == 0) 4 else 1,
                maxLines = if (personalizedField == null && draft.rotationDegrees == 0) 8 else 2
            )
            AreaStepper("Yazı boyutu", draft.fontSize.toInt(), 8, 72) { onDraftChange(draft.copy(fontSize = it.toDouble())) }
            AreaSwitch("Kalın yazı", if (draft.bold) "Açık" else "Kapalı", draft.bold) { onDraftChange(draft.copy(bold = it)) }
            AreaChoice("Hiza", TextAlignmentChoices, draft.alignment) { onDraftChange(draft.copy(alignment = it)) }
            AreaChoice("Yön", listOf(0 to "Yatay", 270 to "Sol kenar", 90 to "Sağ kenar"), draft.rotationDegrees) {
                onDraftChange(draft.copy(rotationDegrees = it))
            }
        }
        InfoVisualPreview(document, listOf(draft))
    }
}

@Composable
internal fun ImageAreaEditorScreen(
    document: DesignerDocument,
    draft: DesignerImageElement?,
    onDraftChange: (DesignerImageElement) -> Unit,
    onCancel: () -> Unit,
    onComplete: (DesignerImageElement) -> Unit
) {
    val context = LocalContext.current
    var importError by remember { mutableStateOf<String?>(null) }
    val issue = draft?.let { DesignerAreaCatalog.imageAreaIssue(document, it) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            importDesignerImage(context, uri).onSuccess { data ->
                importError = null
                val next = if (draft == null) {
                    DesignerAreaCatalog.createImageArea(document, data)
                } else {
                    draft.copy(image = data)
                }
                onDraftChange(next)
            }.onFailure { error ->
                importError = error.message ?: "Resim yüklenemedi."
            }
        }
    }

    AreaEditorScaffold(
        title = "Resim",
        completeEnabled = draft != null && issue == null && importError == null,
        onCancel = onCancel,
        onComplete = { draft?.let(onComplete) }
    ) {
        importError?.let { ProductNotice(it, tone = ProductBadgeTone.RED) }
        if (issue != null) ProductNotice(issue, tone = ProductBadgeTone.RED)
        if (draft == null) {
            ProductEmptyState(
                title = "Forma resim ekle",
                body = "Okul logosu gibi bir resim seç. Resmin küçültülmüş kopyası formun içinde saklanır.",
                action = { ProductPrimaryButton("Resim seç", { launcher.launch("image/*") }, icon = Icons.Rounded.PhotoLibrary) }
            )
        } else {
            InfoVisualPreview(document, listOf(draft))
            ProductSecondaryButton(modifier = Modifier.fillMaxWidth(), onClick = { launcher.launch("image/*") }) {
                Text("Resmi değiştir", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun InfoVisualPreview(document: DesignerDocument, elements: List<com.okulyonetim.optikokuyucu.omr.designer.DesignerVisualElement>) {
    val bitmaps = rememberDesignerImageBitmaps(elements)
    val safe = remember(document.space) { DesignerPageGeometry.safeArea(document.space) }
    AreaPreview(document.space.aspectRatio.toFloat()) {
        val sx = size.width / document.space.width.toFloat()
        val sy = size.height / document.space.height.toFloat()
        drawRect(
            color = OptikOverlay.paperGuide,
            topLeft = androidx.compose.ui.geometry.Offset(safe.left.toFloat() * sx, safe.top.toFloat() * sy),
            size = androidx.compose.ui.geometry.Size(safe.width.toFloat() * sx, safe.height.toFloat() * sy),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f)
        )
        drawDesignerVisualElements(elements, bitmaps, sx, sy)
        document.fiducials.forEach { marker ->
            drawRect(
                Color.Black,
                androidx.compose.ui.geometry.Offset(marker.bounds.left.toFloat() * sx, marker.bounds.top.toFloat() * sy),
                androidx.compose.ui.geometry.Size(marker.bounds.width.toFloat() * sx, marker.bounds.height.toFloat() * sy)
            )
        }
    }
}

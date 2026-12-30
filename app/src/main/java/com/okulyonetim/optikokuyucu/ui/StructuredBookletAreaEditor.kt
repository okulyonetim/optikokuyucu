package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.okulyonetim.optikokuyucu.omr.designer.ChoiceAxis
import com.okulyonetim.optikokuyucu.omr.designer.DesignerAreaCatalog
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerEditorLayout
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTemplateCompiler
import com.okulyonetim.optikokuyucu.omr.designer.SingleChoiceComponent
import com.okulyonetim.optikokuyucu.omr.template.TemplatePoint
import com.okulyonetim.optikokuyucu.ui.theme.OptikOverlay
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing

@Composable
internal fun BookletAreaEditorScreen(
    document: DesignerDocument,
    draft: SingleChoiceComponent,
    patternText: String,
    onDraftChange: (SingleChoiceComponent) -> Unit,
    onPatternTextChange: (String) -> Unit,
    onCancel: () -> Unit,
    onComplete: (SingleChoiceComponent) -> Unit
) {
    val parsed = DesignerAreaCatalog.parseBookletPattern(patternText)
    val effective = parsed?.let { draft.copy(choices = it) } ?: draft
    val issue = if (parsed == null) "En az iki farklı kitapçık yaz."
    else DesignerAreaCatalog.bookletAreaIssue(document, effective)

    AreaEditorScaffold(
        title = "Kitapçık alanı",
        completeEnabled = issue == null,
        onCancel = onCancel,
        onComplete = { onComplete(effective) }
    ) {
        issue?.let { ProductNotice(it, tone = ProductBadgeTone.RED) }
        BookletPreview(document, effective)
        ProductSettingsSection("Görünüm") {
            AreaSwitch(
                "Etiketi göster",
                if (draft.showLabel) "Formda yazar" else "Formda yazmaz",
                draft.showLabel
            ) { onDraftChange(draft.copy(showLabel = it)) }
            if (draft.showLabel) {
                ProductTextField(
                    value = draft.label,
                    onValueChange = { if ('\n' !in it && '\r' !in it && it.length <= 60) onDraftChange(draft.copy(label = it)) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Etiket") },
                    singleLine = true
                )
                AreaChoice("Etiketin hizası", TextAlignmentChoices, draft.labelAlignment) { onDraftChange(draft.copy(labelAlignment = it)) }
                AreaStepper("Etiketle baloncuk arası", DesignerEditorLayout.componentLabelGap(draft), 6.0, 100.0) {
                    onDraftChange(draft.copy(labelGap = it))
                }
            }
            ProductTextField(
                value = patternText,
                onValueChange = onPatternTextChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Kitapçık türleri") },
                supportingText = { Text("AB, ABC, ABCD veya A,B,C,D") },
                isError = parsed == null,
                singleLine = true
            )
            Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
                DesignerAreaCatalog.bookletPatternPresets.forEach { preset ->
                    ProductFilterPill(preset, selected = patternText == preset) { onPatternTextChange(preset) }
                }
            }
        }
        ProductSettingsSection("Yerleşim") {
            AreaChoice("Yön", listOf(ChoiceAxis.HORIZONTAL to "Yatay", ChoiceAxis.VERTICAL to "Dikey"), draft.axis) {
                onDraftChange(draft.copy(axis = it))
            }
            AreaStepper("Baloncuk aralığı", draft.gap, 18.0, 120.0) { onDraftChange(draft.copy(gap = it)) }
            AreaStepper("Soldan uzaklık", draft.start.x, 0.0, document.space.width, 5.0) {
                onDraftChange(draft.copy(start = TemplatePoint(it, draft.start.y)))
            }
            AreaStepper("Üstten uzaklık", draft.start.y, 0.0, document.space.height, 5.0) {
                onDraftChange(draft.copy(start = TemplatePoint(draft.start.x, it)))
            }
        }
    }
}

@Composable
private fun BookletPreview(document: DesignerDocument, component: SingleChoiceComponent) {
    val preview = document.copy(components = listOf(component), visualElements = emptyList())
    val compiled = DesignerTemplateCompiler.compile(preview)
    AreaPreview(document.space.aspectRatio.toFloat()) {
        val sx = size.width / document.space.width.toFloat()
        val sy = size.height / document.space.height.toFloat()
        compiled.markGrids.singleOrNull()?.let { drawSingleChoice(component, it, sx, sy, OptikOverlay.formInk) }
        drawComponentDecorations(preview, sx, sy)
    }
}

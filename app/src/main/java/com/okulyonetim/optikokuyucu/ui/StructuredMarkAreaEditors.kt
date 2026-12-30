package com.okulyonetim.optikokuyucu.ui

import android.graphics.Paint as AndroidPaint
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import com.okulyonetim.optikokuyucu.omr.designer.DesignerAnswerAppearance
import com.okulyonetim.optikokuyucu.omr.designer.DesignerAreaCatalog
import com.okulyonetim.optikokuyucu.omr.designer.DesignerComponentPlacement
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerEditorLayout
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTemplateCompiler
import com.okulyonetim.optikokuyucu.omr.designer.NumericGridComponent
import com.okulyonetim.optikokuyucu.omr.designer.NumericGridOrientation
import com.okulyonetim.optikokuyucu.omr.designer.QuestionGroupComponent
import com.okulyonetim.optikokuyucu.omr.designer.QuestionGroupOrientation
import com.okulyonetim.optikokuyucu.omr.template.BubbleRowSpec
import com.okulyonetim.optikokuyucu.omr.template.MarkGridSpec
import com.okulyonetim.optikokuyucu.settings.AppSettings
import com.okulyonetim.optikokuyucu.settings.AppSettingsRepository
import com.okulyonetim.optikokuyucu.ui.theme.OptikOverlay
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing

@Composable
internal fun NumberAreaEditorScreen(
    document: DesignerDocument,
    draft: NumericGridComponent,
    patternText: String,
    onDraftChange: (NumericGridComponent) -> Unit,
    onPatternTextChange: (String) -> Unit,
    onCancel: () -> Unit,
    onComplete: (NumericGridComponent) -> Unit
) {
    val normalized = draft
    fun update(candidate: NumericGridComponent) {
        onDraftChange(DesignerComponentPlacement.fitInsideSafeArea(document, candidate) as NumericGridComponent)
    }
    val parsed = DesignerAreaCatalog.parseNumberPattern(patternText)
    val rawEffective = parsed?.let { normalized.copy(values = it) } ?: normalized
    val effective = DesignerComponentPlacement.fitInsideSafeArea(document, rawEffective) as NumericGridComponent
    val patternIssue = if (parsed == null) "En az iki farklı değer yaz." else null
    val issue = patternIssue ?: DesignerAreaCatalog.numberAreaIssue(document, effective)
    val horizontalGap = if (normalized.orientation == NumericGridOrientation.DIGITS_HORIZONTAL) normalized.columnGap else normalized.rowGap
    val verticalGap = if (normalized.orientation == NumericGridOrientation.DIGITS_HORIZONTAL) normalized.rowGap else normalized.columnGap

    AreaEditorScaffold(
        title = "Numara alanı",
        completeEnabled = issue == null,
        onCancel = onCancel,
        onComplete = { onComplete(effective) }
    ) {
        NumberPreview(document, effective)
        ProductSettingsSection("Görünüm") {
            LabelControls(normalized.label, normalized.showLabel, "Etiket", { update(normalized.copy(showLabel = it)) }) {
                update(normalized.copy(label = it))
            }
            AreaChoice("Etiketin hizası", TextAlignmentChoices, normalized.labelAlignment) { update(normalized.copy(labelAlignment = it)) }
            if (normalized.showLabel) {
                AreaStepper(
                    "Etiketle baloncuk arası",
                    DesignerEditorLayout.componentLabelGap(normalized),
                    6.0,
                    100.0,
                    1.0
                ) { update(normalized.copy(labelGap = it)) }
            }
            PatternField(patternText, patternIssue, DesignerAreaCatalog.numberPatternPresets, onPatternTextChange)
            AreaStepper("Hane sayısı", normalized.digits, 1, 16) { update(normalized.copy(digits = it)) }
        }
        ProductSettingsSection("Yerleşim") {
            AreaChoice(
                "Yön",
                listOf(NumericGridOrientation.DIGITS_HORIZONTAL to "Yatay", NumericGridOrientation.DIGITS_VERTICAL to "Dikey"),
                normalized.orientation
            ) { update(normalized.copy(orientation = it)) }
            AreaStepper("Yatay aralık", horizontalGap, 18.0, 120.0, 1.0) { gap ->
                update(if (normalized.orientation == NumericGridOrientation.DIGITS_HORIZONTAL) normalized.copy(columnGap = gap) else normalized.copy(rowGap = gap))
            }
            AreaStepper("Dikey aralık", verticalGap, 18.0, 120.0, 1.0) { gap ->
                update(if (normalized.orientation == NumericGridOrientation.DIGITS_HORIZONTAL) normalized.copy(rowGap = gap) else normalized.copy(columnGap = gap))
            }
            AreaMovePad(DesignerEditorLayout.canonicalForMillimeters(document, 2.0)) { dx, dy ->
                update(DesignerComponentPlacement.translate(normalized, dx, dy) as NumericGridComponent)
            }
        }
        issue?.let { ProductNotice(it, tone = ProductBadgeTone.RED) }
    }
}

@Composable
internal fun AnswerAreaEditorScreen(
    document: DesignerDocument,
    draft: QuestionGroupComponent,
    patternText: String,
    onDraftChange: (QuestionGroupComponent) -> Unit,
    onPatternTextChange: (String) -> Unit,
    onCancel: () -> Unit,
    onComplete: (QuestionGroupComponent) -> Unit
) {
    val context = LocalContext.current
    val subjects = remember(context) {
        AppSettingsRepository(context.applicationContext)
            .load()
            .subjects
            .ifEmpty { AppSettings.DEFAULT_SUBJECTS }
    }
    val isNewArea = remember(document.components, draft.id) {
        document.components.none { it.id == draft.id }
    }
    val initialLabel = if (
        isNewArea && subjects.none { it.equals(draft.label, ignoreCase = true) }
    ) {
        subjects.firstOrNull() ?: draft.label
    } else {
        draft.label
    }
    val normalized = draft.copy(label = initialLabel)
    fun update(candidate: QuestionGroupComponent) {
        onDraftChange(DesignerComponentPlacement.fitInsideSafeArea(document, candidate) as QuestionGroupComponent)
    }
    val parsed = DesignerAreaCatalog.parseAnswerPattern(patternText)
    val rawEffective = parsed?.let { normalized.copy(choices = it) } ?: normalized
    val effective = DesignerComponentPlacement.fitInsideSafeArea(document, rawEffective) as QuestionGroupComponent
    val patternIssue = if (parsed == null) "İki ile sekiz arasında farklı şık yaz." else null
    val issue = patternIssue ?: DesignerAreaCatalog.answerAreaIssue(document, effective)
    val perBlock = DesignerAreaCatalog.answerQuestionsPerBlock(effective)
    val horizontalGap = if (normalized.orientation == QuestionGroupOrientation.VERTICAL) normalized.choiceGap else normalized.rowGap
    val verticalGap = if (normalized.orientation == QuestionGroupOrientation.VERTICAL) normalized.rowGap else normalized.choiceGap

    AreaEditorScaffold(
        title = "Cevap alanı",
        completeEnabled = issue == null,
        onCancel = onCancel,
        onComplete = { onComplete(effective) }
    ) {
        AnswerPreview(document, effective)
        ProductSettingsSection("Görünüm") {
            AnswerSubjectControls(
                selectedSubject = normalized.label,
                showLabel = normalized.showLabel,
                subjects = subjects,
                onShowLabelChange = { update(normalized.copy(showLabel = it)) },
                onSubjectSelected = { update(normalized.copy(label = it)) }
            )
            AreaChoice("Etiketin hizası", TextAlignmentChoices, normalized.labelAlignment) { update(normalized.copy(labelAlignment = it)) }
            if (normalized.showLabel) {
                AreaStepper(
                    "Etiketle baloncuk arası",
                    DesignerEditorLayout.componentLabelGap(normalized),
                    6.0,
                    100.0,
                    1.0
                ) { update(normalized.copy(labelGap = it)) }
            }
            PatternField(patternText, patternIssue, DesignerAreaCatalog.answerPatternPresets, onPatternTextChange)
            AreaStepper("İlk soru", normalized.startQuestion, 1, 9999) { update(normalized.copy(startQuestion = it)) }
        }
        ProductSettingsSection("Sorular") {
            AreaChoice(
                "Yön",
                listOf(QuestionGroupOrientation.HORIZONTAL to "Yatay", QuestionGroupOrientation.VERTICAL to "Dikey"),
                normalized.orientation
            ) { update(normalized.copy(orientation = it)) }
            AreaStepper("Sütun sayısı", normalized.columns, 1, minOf(8, normalized.questionCount)) { columns ->
                val total = perBlock * columns
                update(normalized.copy(columns = columns, questionCount = total))
            }
            AreaStepper("Sütundaki soru", perBlock, 1, maxOf(1, 250 / normalized.columns)) { count ->
                update(normalized.copy(questionCount = count * normalized.columns))
            }
            AreaStepper("Yatay aralık", horizontalGap, 18.0, 120.0, 1.0) { gap ->
                update(if (normalized.orientation == QuestionGroupOrientation.VERTICAL) normalized.copy(choiceGap = gap) else normalized.copy(rowGap = gap))
            }
            AreaStepper("Dikey aralık", verticalGap, 18.0, 120.0, 1.0) { gap ->
                update(if (normalized.orientation == QuestionGroupOrientation.VERTICAL) normalized.copy(rowGap = gap) else normalized.copy(choiceGap = gap))
            }
            AreaStepper("Sütun boşluğu", normalized.columnGap, 20.0, 600.0, 5.0) { gap ->
                update(normalized.copy(columnGap = gap))
            }
            Text("Toplam ${effective.questionCount} soru", style = MaterialTheme.typography.titleSmall)
        }
        ProductSettingsSection("Konum") {
            AreaMovePad(DesignerEditorLayout.canonicalForMillimeters(document, 2.0)) { dx, dy ->
                update(DesignerComponentPlacement.translate(normalized, dx, dy) as QuestionGroupComponent)
            }
        }
        issue?.let { ProductNotice(it, tone = ProductBadgeTone.RED) }
    }
}

@Composable
private fun LabelControls(
    label: String,
    showLabel: Boolean,
    title: String,
    onShowLabelChange: (Boolean) -> Unit,
    onLabelChange: (String) -> Unit
) {
    AreaSwitch("Etiketi göster", if (showLabel) "Formda yazar" else "Formda yazmaz", showLabel, onShowLabelChange)
    if (showLabel) {
        ProductTextField(
            value = label,
            onValueChange = { if ('\n' !in it && '\r' !in it && it.length <= 60) onLabelChange(it) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(title) },
            singleLine = true,
            shape = OptikShape.md
        )
    }
}

@Composable
private fun AnswerSubjectControls(
    selectedSubject: String,
    showLabel: Boolean,
    subjects: List<String>,
    onShowLabelChange: (Boolean) -> Unit,
    onSubjectSelected: (String) -> Unit
) {
    val options = remember(subjects) {
        subjects
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
    }
    var expanded by remember { mutableStateOf(false) }

    AreaSwitch("Ders adını göster", if (showLabel) "Formda yazar" else "Formda yazmaz", showLabel, onShowLabelChange)
    if (showLabel) {
        Box(modifier = Modifier.fillMaxWidth()) {
            ProductSelectField("Ders", selectedSubject.ifBlank { "Ders seç" }, enabled = options.isNotEmpty()) { expanded = true }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { subject ->
                    DropdownMenuItem(
                        text = { Text(subject) },
                        onClick = {
                            onSubjectSelected(subject)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PatternField(text: String, issue: String?, presets: List<String>, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
        ProductTextField(
            value = text,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("İşaretlenecek değerler") },
            isError = issue != null,
            singleLine = true
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
        ) {
            presets.forEach { preset -> ProductFilterPill(preset, selected = text == preset) { onChange(preset) } }
        }
    }
}

@Composable
private fun NumberPreview(document: DesignerDocument, component: NumericGridComponent) {
    val preview = remember(document.space, document.fiducials, component) {
        document.copy(components = listOf(component), visualElements = emptyList())
    }
    val template = remember(preview) { runCatching { DesignerTemplateCompiler.compile(preview) }.getOrNull() }
    AreaPreview(document.space.aspectRatio.toFloat()) {
        val sx = size.width / document.space.width.toFloat()
        val sy = size.height / document.space.height.toFloat()
        if (template != null) drawNumberGrid(component, template.markGrids.single(), sx, sy, OptikOverlay.formInkDark)
        drawComponentDecorations(preview, sx, sy)
    }
}

@Composable
private fun AnswerPreview(document: DesignerDocument, component: QuestionGroupComponent) {
    val preview = remember(document.space, document.fiducials, component) {
        document.copy(components = listOf(component), visualElements = emptyList())
    }
    val template = remember(preview) { runCatching { DesignerTemplateCompiler.compile(preview) }.getOrNull() }
    val rows = remember(template) { template?.bubbleRows?.associateBy { it.id }.orEmpty() }
    AreaPreview(document.space.aspectRatio.toFloat()) {
        val sx = size.width / document.space.width.toFloat()
        val sy = size.height / document.space.height.toFloat()
        if (template != null) drawAnswerGroup(component, rows, document.formSpec.answerAppearance, sx, sy, OptikOverlay.formInkDark)
        drawComponentDecorations(preview, sx, sy)
    }
}

internal fun DrawScope.drawNumberGrid(
    component: NumericGridComponent,
    grid: MarkGridSpec,
    scaleX: Float,
    scaleY: Float,
    bubbleColor: Color
) {
    val averageScale = (scaleX + scaleY) / 2f
    val textPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.DKGRAY
        textAlign = AndroidPaint.Align.CENTER
        textSize = (component.bubbleRadius * 0.82).toFloat() * averageScale
    }
    grid.columns.forEach { column ->
        column.marks.forEach { mark ->
            val center = Offset(mark.center.x.toFloat() * scaleX, mark.center.y.toFloat() * scaleY)
            drawCircle(bubbleColor, mark.radius.toFloat() * averageScale, center, style = Stroke(1.05f))
            drawIntoCanvas {
                val m = textPaint.fontMetrics
                it.nativeCanvas.drawText(mark.id, center.x, center.y - (m.ascent + m.descent) / 2f, textPaint)
            }
        }
    }
}

internal fun DrawScope.drawAnswerGroup(
    component: QuestionGroupComponent,
    rowsById: Map<String, BubbleRowSpec>,
    appearance: DesignerAnswerAppearance,
    scaleX: Float,
    scaleY: Float,
    bubbleColor: Color
) {
    val averageScale = (scaleX + scaleY) / 2f
    val choicePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.DKGRAY
        textAlign = AndroidPaint.Align.CENTER
        textSize = (component.bubbleRadius * appearance.choiceLabelScale).toFloat() * averageScale
    }
    val numberPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.DKGRAY
        textAlign = AndroidPaint.Align.RIGHT
        textSize = (component.bubbleRadius * appearance.questionNumberScale).toFloat() * averageScale
    }
    repeat(component.questionCount) { index ->
        val number = component.startQuestion + index
        val row = rowsById[DesignerTemplateCompiler.questionReadId(component, number)] ?: return@repeat
        val first = row.bubbles.firstOrNull() ?: return@repeat
        val cy = first.center.y.toFloat() * scaleY
        drawIntoCanvas {
            val m = numberPaint.fontMetrics
            it.nativeCanvas.drawText(
                number.toString(),
                (first.center.x - first.radius * appearance.questionNumberDistanceInRadii).toFloat() * scaleX,
                cy - (m.ascent + m.descent) / 2f,
                numberPaint
            )
        }
        row.bubbles.forEach { bubble ->
            val center = Offset(bubble.center.x.toFloat() * scaleX, bubble.center.y.toFloat() * scaleY)
            drawCircle(
                bubbleColor,
                bubble.radius.toFloat() * averageScale,
                center,
                style = Stroke(appearance.bubbleOutlineWidth.toFloat().coerceAtLeast(0.8f))
            )
            drawIntoCanvas {
                val m = choicePaint.fontMetrics
                it.nativeCanvas.drawText(bubble.id, center.x, center.y - (m.ascent + m.descent) / 2f, choicePaint)
            }
        }
    }
}

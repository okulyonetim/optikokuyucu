package com.okulyonetim.optikokuyucu.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.omr.designer.FileDesignerDocumentRepository
import com.okulyonetim.optikokuyucu.omr.results.FileScanImageRepository
import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswerState
import com.okulyonetim.optikokuyucu.omr.results.RecordedMarkColumn
import com.okulyonetim.optikokuyucu.omr.results.RecordedMarkState
import com.okulyonetim.optikokuyucu.omr.results.ScanRecord
import com.okulyonetim.optikokuyucu.omr.results.StoredScanImage
import com.okulyonetim.optikokuyucu.omr.scoring.AnswerKeyChoiceCodec
import com.okulyonetim.optikokuyucu.omr.scoring.QuestionEvaluation
import com.okulyonetim.optikokuyucu.omr.scoring.QuestionEvaluationState
import com.okulyonetim.optikokuyucu.omr.template.ActiveOmrTemplateResolver
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSelection
import com.okulyonetim.optikokuyucu.omr.template.BubbleSpec
import com.okulyonetim.optikokuyucu.omr.template.OmrTemplate
import com.okulyonetim.optikokuyucu.omr.template.TemplatePoint
import com.okulyonetim.optikokuyucu.omr.template.TemplateRect
import com.okulyonetim.optikokuyucu.ui.theme.OptikBorder
import com.okulyonetim.optikokuyucu.ui.theme.OptikOverlay
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val OverlayKeyGreen = OptikOverlay.key
private val OverlayCorrectGreen = OptikOverlay.correct
private val OverlayWrongRed = OptikOverlay.wrong
private val OverlayDoubleYellow = OptikOverlay.doubleMark
private val OverlayInfoBlue = OptikOverlay.info

/** The stored picture of a sheet and the form it was read with; either can be missing for old papers. */
internal class SheetPicture(val image: ImageBitmap?, val template: OmrTemplate?)

/** Null until the picture has been read from the phone. */
@Composable
internal fun rememberSheetPicture(scanRecordId: String, templateSelection: ActiveTemplateSelection): SheetPicture? {
    val appContext = LocalContext.current.applicationContext
    val picture by produceState<SheetPicture?>(null, scanRecordId, templateSelection) {
        value = withContext(Dispatchers.IO) {
            SheetPicture(
                image = runCatching { FileScanImageRepository(appContext).load(scanRecordId) }.getOrNull()?.let { grayscaleBitmap(it).asImageBitmap() },
                template = runCatching {
                    ActiveOmrTemplateResolver.resolve(templateSelection, FileDesignerDocumentRepository(appContext).list())?.template
                }.getOrNull()
            )
        }
    }
    return picture
}

/** A part of the sheet, enlarged: what the pupil really marked, next to what was read. */
@Composable
internal fun SheetCutout(picture: ImageBitmap, template: OmrTemplate, area: TemplateRect, description: String, modifier: Modifier = Modifier) {
    val scaleX = picture.width / template.space.width
    val scaleY = picture.height / template.space.height
    val left = (area.left * scaleX).roundToInt().coerceIn(0, picture.width - 1)
    val top = (area.top * scaleY).roundToInt().coerceIn(0, picture.height - 1)
    val width = (area.width * scaleX).roundToInt().coerceIn(1, picture.width - left)
    val height = (area.height * scaleY).roundToInt().coerceIn(1, picture.height - top)
    Canvas(
        modifier
            .aspectRatio(width.toFloat() / height)
            .clip(OptikShape.xs)
            .semantics { contentDescription = description }
    ) {
        drawImage(
            image = picture,
            srcOffset = IntOffset(left, top),
            srcSize = IntSize(width, height),
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            filterQuality = FilterQuality.High
        )
    }
}

/** The bubbles of one question with its printed number. */
internal fun OmrTemplate.questionArea(questionId: String): TemplateRect? {
    val bubbles = bubbleRows.firstOrNull { it.id == questionId }?.bubbles?.takeIf { it.isNotEmpty() } ?: return null
    val radius = bubbles.maxOf { it.radius }
    val left = bubbles.minOf { it.center.x } - radius * 4.2
    val right = bubbles.maxOf { it.center.x } + radius * 2.2
    val top = bubbles.minOf { it.center.y } - radius * 1.7
    return TemplateRect(left, top, right - left, bubbles.maxOf { it.center.y } + radius * 1.7 - top)
}

/** A number or booklet field, with the boxes above it where the pupil also writes by hand. */
internal fun OmrTemplate.gridArea(gridId: String): TemplateRect? {
    val marks = markGrids.firstOrNull { it.id == gridId }?.columns?.flatMap { it.marks }?.takeIf { it.isNotEmpty() } ?: return null
    val radius = marks.maxOf { it.radius }
    val left = marks.minOf { it.center.x } - radius * 2
    val top = marks.minOf { it.center.y } - radius * 5
    return TemplateRect(left, top, marks.maxOf { it.center.x } + radius * 2 - left, marks.maxOf { it.center.y } + radius * 1.7 - top)
}

/**
 * Canonical sheet plus a bubble-sized scoring overlay; two fingers enlarge it.
 *
 * Visual contract:
 * - answer-key choices: green outline only
 * - correct student choice: translucent green fill
 * - wrong student choice: translucent red fill
 * - student double/suspicious marks: translucent yellow fill
 * - student/booklet information grids: subtle blue bubble-sized mark
 */
@Composable
internal fun StudentPaperImagePanel(sheet: SheetPicture?, record: ScanRecord, evaluations: Map<String, QuestionEvaluation>) {
    if (sheet == null) {
        ProductLoadingState("Kağıt görüntüsü açılıyor…")
        return
    }
    if (sheet.image == null) {
        MissingScanImageState()
        return
    }
    val template = sheet.template
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = OptikSpacing.page, vertical = OptikSpacing.md),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
    ) {
        if (template == null) {
            ProductNotice(
                "Bu kağıdın form sürümü artık yok; işaretler görüntünün üzerine çizilemiyor.",
                tone = ProductBadgeTone.ORANGE
            )
        } else {
            OverlayLegend()
        }
        SheetBoard(
            picture = sheet.image,
            size = Size(sheet.image.width.toFloat(), sheet.image.height.toFloat()),
            description = "Okunan optik kağıt. İki parmakla büyüt.",
            handle = object : SheetHandle {},
            modifier = Modifier.weight(1f).fillMaxWidth().clip(OptikShape.md).background(quietFill())
        ) { view ->
            if (template != null) {
                val right = size.width - view.origin.x - sheet.image.width * view.scale
                val bottom = size.height - view.origin.y - sheet.image.height * view.scale
                inset(view.origin.x, view.origin.y, right, bottom) { drawRecognitionOverlay(template, record, evaluations) }
            }
        }
    }
}

@Composable
private fun OverlayLegend() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = OptikSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(OptikSpacing.lg),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LegendItem("Anahtar", OverlayKeyGreen, ring = true)
        LegendItem("Doğru", OverlayCorrectGreen)
        LegendItem("Yanlış", OverlayWrongRed)
        LegendItem("Çift veya şüpheli", OverlayDoubleYellow)
    }
}

@Composable
private fun LegendItem(label: String, color: Color, ring: Boolean = false) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.size(12.dp),
            shape = CircleShape,
            color = if (ring) Color.Transparent else color,
            border = if (ring) BorderStroke(OptikBorder.strong, color) else null
        ) {}
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun MissingScanImageState() {
    ProductEmptyState(
        title = "Kağıdın görüntüsü yok",
        body = "Bu kağıt, görüntü saklama özelliği gelmeden önce okunmuş. Yeniden okutursan görüntüsü burada görünür."
    )
}

private fun grayscaleBitmap(image: StoredScanImage): Bitmap {
    val pixels = IntArray(image.luma.size)
    image.luma.forEachIndexed { index, byte ->
        val value = byte.toInt() and 0xFF
        pixels[index] = android.graphics.Color.rgb(value, value, value)
    }
    return Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888).also { bitmap ->
        bitmap.setPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
    }
}

private fun DrawScope.drawRecognitionOverlay(
    template: OmrTemplate,
    record: ScanRecord,
    evaluations: Map<String, QuestionEvaluation>
) {
    val scaleX = size.width / template.space.width.toFloat()
    val scaleY = size.height / template.space.height.toFloat()
    val questionRows = template.bubbleRows.associateBy { it.id }
    val gridSpecs = template.markGrids.associateBy { it.id }

    record.answers.forEach { answer ->
        val row = questionRows[answer.questionId] ?: return@forEach
        val evaluation = evaluations[answer.questionId]
        val selectedChoice = answer.selectedChoice

        if (selectedChoice != null) {
            row.bubbles.firstOrNull { it.id == selectedChoice }?.let { bubble ->
                when (evaluation?.state) {
                    QuestionEvaluationState.CORRECT ->
                        drawBubbleFill(bubble, OverlayCorrectGreen.copy(alpha = 0.34f), scaleX, scaleY)
                    QuestionEvaluationState.WRONG ->
                        drawBubbleFill(bubble, OverlayWrongRed.copy(alpha = 0.34f), scaleX, scaleY)
                    QuestionEvaluationState.SUSPICIOUS,
                    QuestionEvaluationState.DOUBLE_MARK ->
                        drawBubbleFill(bubble, OverlayDoubleYellow.copy(alpha = 0.38f), scaleX, scaleY)
                    QuestionEvaluationState.NO_KEY,
                    QuestionEvaluationState.BLANK,
                    null ->
                        drawBubbleFill(bubble, OverlayInfoBlue.copy(alpha = 0.18f), scaleX, scaleY)
                }
            }
        }

        if (answer.state == RecordedAnswerState.DOUBLE_MARK) {
            answer.choiceScores.entries
                .sortedByDescending { it.value }
                .take(2)
                .filter { it.value >= DOUBLE_OVERLAY_SCORE }
                .forEach { candidate ->
                    row.bubbles.firstOrNull { it.id == candidate.key }?.let { bubble ->
                        drawBubbleFill(bubble, OverlayDoubleYellow.copy(alpha = 0.40f), scaleX, scaleY)
                    }
                }
        }

        // Draw the answer key last so its green border stays crisp above all fills. Multi-answer
        // keys draw a green outline around every accepted choice.
        AnswerKeyChoiceCodec.decode(evaluation?.expectedChoice).forEach { expectedChoice ->
            row.bubbles.firstOrNull { it.id == expectedChoice }?.let { bubble ->
                drawBubbleOutline(bubble, OverlayKeyGreen, scaleX, scaleY, 1.5.dp.toPx())
            }
        }
    }

    record.markGrids.forEach { recordedGrid ->
        val gridSpec = gridSpecs[recordedGrid.gridId] ?: return@forEach
        recordedGrid.columns.forEach { recordedColumn ->
            val columnSpec = gridSpec.columns.firstOrNull { it.id == recordedColumn.columnId }
                ?: return@forEach
            drawMarkColumn(columnSpec.marks, recordedColumn, scaleX, scaleY)
        }
    }
}

private fun DrawScope.drawMarkColumn(
    marks: List<BubbleSpec>,
    recorded: RecordedMarkColumn,
    scaleX: Float,
    scaleY: Float
) {
    val selected = recorded.selectedValue
    if (selected != null) {
        marks.firstOrNull { it.id == selected }?.let { bubble ->
            val color = when (recorded.state) {
                RecordedMarkState.MARKED -> OverlayInfoBlue
                RecordedMarkState.SUSPICIOUS,
                RecordedMarkState.DOUBLE_MARK -> OverlayDoubleYellow
                RecordedMarkState.BLANK -> OverlayInfoBlue
            }
            drawBubbleFill(bubble, color.copy(alpha = 0.24f), scaleX, scaleY)
            drawBubbleOutline(bubble, color, scaleX, scaleY, 1.1.dp.toPx())
        }
    } else if (recorded.state == RecordedMarkState.DOUBLE_MARK) {
        recorded.scores.entries
            .sortedByDescending { it.value }
            .take(2)
            .filter { it.value >= DOUBLE_OVERLAY_SCORE }
            .forEach { candidate ->
                marks.firstOrNull { it.id == candidate.key }?.let { bubble ->
                    drawBubbleFill(bubble, OverlayDoubleYellow.copy(alpha = 0.36f), scaleX, scaleY)
                }
            }
    }
}

private fun DrawScope.drawBubbleFill(
    bubble: BubbleSpec,
    color: Color,
    scaleX: Float,
    scaleY: Float
) {
    val center = mapPoint(bubble.center, scaleX, scaleY)
    val radiusX = bubble.radius.toFloat() * scaleX
    val radiusY = bubble.radius.toFloat() * scaleY
    drawOval(
        color = color,
        topLeft = Offset(center.x - radiusX, center.y - radiusY),
        size = Size(radiusX * 2f, radiusY * 2f)
    )
}

private fun DrawScope.drawBubbleOutline(
    bubble: BubbleSpec,
    color: Color,
    scaleX: Float,
    scaleY: Float,
    strokeWidth: Float
) {
    val center = mapPoint(bubble.center, scaleX, scaleY)
    val radiusX = bubble.radius.toFloat() * scaleX
    val radiusY = bubble.radius.toFloat() * scaleY
    drawOval(
        color = color,
        topLeft = Offset(center.x - radiusX, center.y - radiusY),
        size = Size(radiusX * 2f, radiusY * 2f),
        style = Stroke(width = strokeWidth)
    )
}

private fun DrawScope.mapPoint(point: TemplatePoint, scaleX: Float, scaleY: Float) =
    Offset(
        x = point.x.toFloat() * scaleX,
        y = point.y.toFloat() * scaleY
    )

private const val DOUBLE_OVERLAY_SCORE = 0.10

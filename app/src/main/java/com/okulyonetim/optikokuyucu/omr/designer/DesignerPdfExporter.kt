package com.okulyonetim.optikokuyucu.omr.designer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import com.okulyonetim.optikokuyucu.omr.template.OmrTemplate
import com.okulyonetim.optikokuyucu.omr.template.TemplateRect
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.objdetect.Objdetect
import java.io.OutputStream
import kotlin.math.max

data class DesignerFilledMark(
    val gridId: String,
    val columnId: String,
    val markId: String
)

data class DesignerPdfPageData(
    val textOverrides: Map<String, String> = emptyMap(),
    val filledMarks: Set<DesignerFilledMark> = emptySet(),
    val numericHeaderValues: Map<String, String> = emptyMap()
)

/** Renders the same canonical source document into one or more physical PDF pages. */
object DesignerPdfExporter {
    fun export(document: DesignerDocument, output: OutputStream, profile: PdfPageProfile = PdfPageProfile.A4) {
        exportBatch(document, listOf(DesignerPdfPageData()), output, profile)
    }

    fun exportBatch(
        document: DesignerDocument,
        pages: List<DesignerPdfPageData>,
        output: OutputStream,
        profile: PdfPageProfile = PdfPageProfile.A4
    ) {
        require(pages.isNotEmpty()) { "PDF için en az bir sayfa gerekir." }
        if (pages.size > 1 && DesignerA4MultiUpLayout.planFor(profile) != null) {
            exportA4MultiUp(document, pages, output, profile)
            return
        }

        val renderPlan = DesignerPrintRenderer.render(document)
        val template = renderPlan.template
        requireExportable(document, template)
        val transform = DesignerPdfLayout.fit(template.space, profile)
        val pdf = PdfDocument()
        try {
            pages.forEachIndexed { index, pageData ->
                val pageInfo = PdfDocument.PageInfo.Builder(profile.widthPoints, profile.heightPoints, index + 1).create()
                val page = pdf.startPage(pageInfo)
                try {
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)
                    drawPageContent(canvas, document, renderPlan, template, transform, pageData)
                } finally {
                    pdf.finishPage(page)
                }
            }
            pdf.writeTo(output)
            output.flush()
        } finally {
            pdf.close()
        }
    }

    fun exportA4MultiUpCopies(
        document: DesignerDocument,
        output: OutputStream,
        sourceProfile: PdfPageProfile
    ) {
        val plan = requireNotNull(DesignerA4MultiUpLayout.planFor(sourceProfile)) {
            "A4 çoklu çıktı yalnız A5, A6 ve A7 formlarında kullanılabilir."
        }
        exportA4MultiUp(
            document = document,
            pages = List(plan.itemsPerSheet) { DesignerPdfPageData() },
            output = output,
            sourceProfile = sourceProfile
        )
    }

    fun exportA4MultiUp(
        document: DesignerDocument,
        pages: List<DesignerPdfPageData>,
        output: OutputStream,
        sourceProfile: PdfPageProfile
    ) {
        require(pages.isNotEmpty()) { "PDF için en az bir form gerekir." }
        val plan = requireNotNull(DesignerA4MultiUpLayout.planFor(sourceProfile)) {
            "A4 çoklu çıktı yalnız A5, A6 ve A7 formlarında kullanılabilir."
        }
        val renderPlan = DesignerPrintRenderer.render(document)
        val template = renderPlan.template
        requireExportable(document, template)
        val sourceTransform = DesignerPdfLayout.fit(template.space, sourceProfile)
        val pdf = PdfDocument()
        try {
            pages.chunked(plan.itemsPerSheet).forEachIndexed { sheetIndex, sheetPages ->
                val outputProfile = plan.outputProfile
                val pageInfo = PdfDocument.PageInfo.Builder(
                    outputProfile.widthPoints,
                    outputProfile.heightPoints,
                    sheetIndex + 1
                ).create()
                val page = pdf.startPage(pageInfo)
                try {
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)
                    sheetPages.forEachIndexed { slotIndex, pageData ->
                        val transform = plan.transform(sourceTransform, slotIndex)
                        drawPageContent(canvas, document, renderPlan, template, transform, pageData)
                    }
                    drawCutGuides(canvas, plan)
                } finally {
                    pdf.finishPage(page)
                }
            }
            pdf.writeTo(output)
            output.flush()
        } finally {
            pdf.close()
        }
    }

    private fun requireExportable(document: DesignerDocument, template: OmrTemplate) {
        require(document.printedForm == null) { "Bu form hazır basılı gelir, uygulamadan yazdırılmaz." }
        val readability = TemplateReadabilityAnalyzer.analyze(document, template)
        require(readability.canSave) { "Template cannot be exported while readability errors exist." }
    }

    private fun drawPageContent(
        canvas: Canvas,
        document: DesignerDocument,
        renderPlan: DesignerPrintRenderPlan,
        template: OmrTemplate,
        transform: CanonicalPageTransform,
        pageData: DesignerPdfPageData
    ) {
        drawVisualLayer(canvas, document, transform, pageData)
        drawComponentDecorations(canvas, document, transform, pageData)
        drawPrintOmrLayer(canvas, renderPlan, transform)
        drawFilledMarks(canvas, template, transform, pageData.filledMarks)
        drawFiducials(canvas, template, transform)
    }

    private fun drawCutGuides(canvas: Canvas, plan: DesignerA4MultiUpPlan) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(165, 165, 165)
            style = Paint.Style.STROKE
            strokeWidth = 0.7f
            pathEffect = DashPathEffect(floatArrayOf(6f, 5f), 0f)
        }
        for (column in 1 until plan.columns) {
            val x = (plan.cellWidthPoints * column).toFloat()
            canvas.drawLine(x, 0f, x, plan.outputProfile.heightPoints.toFloat(), paint)
        }
        for (row in 1 until plan.rows) {
            val y = (plan.cellHeightPoints * row).toFloat()
            canvas.drawLine(0f, y, plan.outputProfile.widthPoints.toFloat(), y, paint)
        }
    }

    private fun drawVisualLayer(
        canvas: Canvas,
        document: DesignerDocument,
        transform: CanonicalPageTransform,
        pageData: DesignerPdfPageData
    ) {
        document.visualElements.forEach { element ->
            when (element) {
                is DesignerTextElement -> drawTextElement(
                    canvas,
                    element,
                    transform,
                    pageData.textOverrides[element.id] ?: element.text
                )
                is DesignerImageElement -> drawImageElement(canvas, element, transform)
                is DesignerBoxElement -> drawBoxElement(canvas, element, transform)
                is DesignerLineElement -> drawLineElement(canvas, element, transform)
            }
        }
    }

    private fun drawTextElement(
        canvas: Canvas,
        element: DesignerTextElement,
        transform: CanonicalPageTransform,
        renderedText: String
    ) {
        val physical = transform.map(element.bounds)
        val centerX = physical.center.x.toFloat()
        val centerY = physical.center.y.toFloat()
        val physicalWidth = (physical.right - physical.left).toFloat()
        val physicalHeight = (physical.bottom - physical.top).toFloat()
        val quarterTurn = element.rotationDegrees == 90 || element.rotationDegrees == 270
        val logicalWidth = if (quarterTurn) physicalHeight else physicalWidth
        val logicalHeight = if (quarterTurn) physicalWidth else physicalHeight
        val left = centerX - logicalWidth / 2f
        val right = centerX + logicalWidth / 2f
        val top = centerY - logicalHeight / 2f
        val bottom = centerY + logicalHeight / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            textSize = max(5.5f, transform.length(element.fontSize).toFloat())
            typeface = DesignerTypography.typeface(element.bold)
            textAlign = when (element.alignment) {
                DesignerTextAlignment.START -> Paint.Align.LEFT
                DesignerTextAlignment.CENTER -> Paint.Align.CENTER
                DesignerTextAlignment.END -> Paint.Align.RIGHT
            }
        }
        val x = when (element.alignment) {
            DesignerTextAlignment.START -> left
            DesignerTextAlignment.CENTER -> (left + right) / 2f
            DesignerTextAlignment.END -> right
        }
        val lineHeight = paint.textSize * 1.22f
        var baseline = top + paint.textSize
        canvas.save()
        if (element.rotationDegrees != 0) {
            canvas.rotate(element.rotationDegrees.toFloat(), centerX, centerY)
        }
        canvas.clipRect(left, top, right, bottom)
        renderedText.split('\n').forEach { line ->
            if (baseline <= bottom + paint.textSize * 0.2f) {
                canvas.drawText(line, x, baseline, paint)
                baseline += lineHeight
            }
        }
        canvas.restore()
    }

    private fun drawImageElement(canvas: Canvas, element: DesignerImageElement, transform: CanonicalPageTransform) {
        val bytes = element.image.copyBytes()
        val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size)) {
            "Embedded designer image could not be decoded."
        }
        try {
            val rect = transform.map(element.bounds)
            canvas.drawBitmap(
                bitmap,
                null,
                RectF(rect.left.toFloat(), rect.top.toFloat(), rect.right.toFloat(), rect.bottom.toFloat()),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
        } finally {
            bitmap.recycle()
        }
    }

    private fun drawBoxElement(canvas: Canvas, element: DesignerBoxElement, transform: CanonicalPageTransform) {
        val rect = transform.map(element.bounds)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = max(0.6f, transform.length(element.strokeWidth).toFloat())
        }
        canvas.drawRect(rect.left.toFloat(), rect.top.toFloat(), rect.right.toFloat(), rect.bottom.toFloat(), paint)
    }

    private fun drawLineElement(canvas: Canvas, element: DesignerLineElement, transform: CanonicalPageTransform) {
        val start = transform.map(element.start)
        val end = transform.map(element.end)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = max(0.6f, transform.length(element.strokeWidth).toFloat())
        }
        canvas.drawLine(start.x.toFloat(), start.y.toFloat(), end.x.toFloat(), end.y.toFloat(), paint)
    }

    private fun drawComponentDecorations(
        canvas: Canvas,
        document: DesignerDocument,
        transform: CanonicalPageTransform,
        pageData: DesignerPdfPageData
    ) {
        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = max(0.65f, transform.length(1.0).toFloat())
        }
        document.components.forEach { component ->
            if (DesignerEditorLayout.componentShowsLabel(component)) {
                val label = DesignerEditorLayout.componentLabel(component)
                if (label.isNotBlank()) {
                    val anchor = DesignerEditorLayout.labelAnchor(component)
                    val align = when (DesignerEditorLayout.componentLabelAlignment(component)) {
                        DesignerTextAlignment.START -> Paint.Align.LEFT
                        DesignerTextAlignment.CENTER -> Paint.Align.CENTER
                        DesignerTextAlignment.END -> Paint.Align.RIGHT
                    }
                    drawLabel(
                        canvas,
                        label,
                        anchor.x,
                        anchor.y,
                        align,
                        DesignerEditorLayout.componentBubbleRadius(component) * 1.15,
                        transform,
                        bold = true
                    )
                }
            }
            if (component is NumericGridComponent) {
                val boxes = DesignerEditorLayout.numericHeaderBoxes(component)
                boxes.forEach { box ->
                    val rect = transform.map(box)
                    canvas.drawRect(rect.left.toFloat(), rect.top.toFloat(), rect.right.toFloat(), rect.bottom.toFloat(), boxPaint)
                }
                val headerValue = pageData.numericHeaderValues[component.id]
                if (!headerValue.isNullOrBlank()) {
                    val normalized = headerValue.filter(Char::isDigit)
                        .takeLast(component.digits)
                        .padStart(component.digits, '0')
                    boxes.forEachIndexed { index, box ->
                        normalized.getOrNull(index)?.let { digit ->
                            drawNumericHeaderDigit(
                                canvas = canvas,
                                digit = digit,
                                box = box,
                                bubbleRadius = component.bubbleRadius,
                                transform = transform
                            )
                        }
                    }
                }
            }
        }
    }

    private fun drawNumericHeaderDigit(
        canvas: Canvas,
        digit: Char,
        box: TemplateRect,
        bubbleRadius: Double,
        transform: CanonicalPageTransform
    ) {
        val rect = transform.map(box)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            textAlign = Paint.Align.CENTER
            textSize = max(4.2f, transform.length(bubbleRadius * 1.18).toFloat())
            typeface = DesignerTypography.typeface(bold = true)
        }
        val metrics = paint.fontMetrics
        val baseline = rect.center.y.toFloat() - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(digit.toString(), rect.center.x.toFloat(), baseline, paint)
    }

    private fun drawPrintOmrLayer(
        canvas: Canvas,
        renderPlan: DesignerPrintRenderPlan,
        transform: CanonicalPageTransform
    ) {
        renderPlan.bubbles.forEach { bubble ->
            val center = transform.map(bubble.center)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                style = Paint.Style.STROKE
                strokeWidth = transform.length(bubble.outlineWidth).toFloat().coerceAtLeast(0.1f)
            }
            canvas.drawCircle(
                center.x.toFloat(),
                center.y.toFloat(),
                transform.length(bubble.radius).toFloat(),
                paint
            )
        }
        renderPlan.texts.forEach { text -> drawPrintText(canvas, text, transform) }
    }

    private fun drawFilledMarks(
        canvas: Canvas,
        template: OmrTemplate,
        transform: CanonicalPageTransform,
        filledMarks: Set<DesignerFilledMark>
    ) {
        if (filledMarks.isEmpty()) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }
        filledMarks.forEach { target ->
            val mark = template.markGrids
                .firstOrNull { it.id == target.gridId }
                ?.columns?.firstOrNull { it.id == target.columnId }
                ?.marks?.firstOrNull { it.id == target.markId }
                ?: return@forEach
            val center = transform.map(mark.center)
            canvas.drawCircle(
                center.x.toFloat(),
                center.y.toFloat(),
                transform.length(mark.radius * 0.72).toFloat(),
                paint
            )
        }
    }

    private fun drawPrintText(
        canvas: Canvas,
        text: DesignerPrintText,
        transform: CanonicalPageTransform
    ) {
        val point = transform.map(text.anchor)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            textSize = transform.length(text.textSize).toFloat().coerceAtLeast(0.1f)
            typeface = DesignerTypography.typeface()
            textAlign = when (text.alignment) {
                DesignerTextAlignment.START -> Paint.Align.LEFT
                DesignerTextAlignment.CENTER -> Paint.Align.CENTER
                DesignerTextAlignment.END -> Paint.Align.RIGHT
            }
        }
        val metrics = paint.fontMetrics
        val baseline = point.y.toFloat() - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(text.text, point.x.toFloat(), baseline, paint)
    }

    private fun drawLabel(
        canvas: Canvas,
        text: String,
        canonicalX: Double,
        canonicalY: Double,
        align: Paint.Align,
        canonicalTextSize: Double,
        transform: CanonicalPageTransform,
        bold: Boolean = false
    ) {
        val point = transform.map(com.okulyonetim.optikokuyucu.omr.template.TemplatePoint(canonicalX, canonicalY))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            textAlign = align
            textSize = max(4.2f, transform.length(canonicalTextSize).toFloat())
            typeface = DesignerTypography.typeface(bold)
        }
        canvas.drawText(text, point.x.toFloat(), point.y.toFloat(), paint)
    }

    private fun drawFiducials(canvas: Canvas, template: OmrTemplate, transform: CanonicalPageTransform) {
        val dictionary = Objdetect.getPredefinedDictionary(Objdetect.DICT_4X4_50)
        val markerPaint = Paint().apply {
            isAntiAlias = false
            isFilterBitmap = false
        }
        template.fiducials.forEach { fiducial ->
            val markerMat = Mat()
            var markerBitmap: Bitmap? = null
            try {
                dictionary.generateImageMarker(fiducial.markerId, MARKER_RASTER_SIZE, markerMat, 1)
                markerBitmap = Bitmap.createBitmap(MARKER_RASTER_SIZE, MARKER_RASTER_SIZE, Bitmap.Config.ARGB_8888)
                Utils.matToBitmap(markerMat, markerBitmap)
                val rect = transform.map(fiducial.bounds)
                canvas.drawBitmap(
                    markerBitmap,
                    null,
                    RectF(rect.left.toFloat(), rect.top.toFloat(), rect.right.toFloat(), rect.bottom.toFloat()),
                    markerPaint
                )
            } finally {
                markerBitmap?.recycle()
                markerMat.release()
            }
        }
    }

    private const val MARKER_RASTER_SIZE = 256
}
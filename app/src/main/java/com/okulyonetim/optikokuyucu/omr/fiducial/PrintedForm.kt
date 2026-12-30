package com.okulyonetim.optikokuyucu.omr.fiducial

import com.okulyonetim.optikokuyucu.omr.template.FiducialCorner
import com.okulyonetim.optikokuyucu.omr.template.FiducialSpec
import com.okulyonetim.optikokuyucu.omr.template.TemplatePoint
import com.okulyonetim.optikokuyucu.omr.template.TemplateRect
import com.okulyonetim.optikokuyucu.omr.template.TemplateSize

/**
 * A form bought ready-made. It has none of the app's corner markers, so its own print locates it:
 * the column of black timing marks at the left edge and the solid header bars.
 *
 * Publishers place everything on one grid whose step is the distance between two timing marks.
 * Positions are given in that step: x = 0 is the first choice of the first lesson, y = 0 is the first
 * timing mark.
 */
class PrintedForm internal constructor(
    val id: Int,
    val name: String,
    /** Canonical units per grid step. */
    val step: Double,
    private val originX: Double,
    private val originY: Double,
    val space: TemplateSize,
    val timingMarkCount: Int,
    timingMarkX: Double,
    timingMarkWidth: Double,
    timingMarkHeight: Double,
    bars: List<Bar>,
    bubbleRadius: Double,
    bubbleBlocks: List<BubbleBlock>
) {
    /** Edges in grid steps. */
    internal class Bar(val left: Double, val top: Double, val right: Double, val bottom: Double)

    /** A printed rectangle of bubbles one grid step apart, whether the app reads them or not. */
    internal class BubbleBlock(val left: Int, val top: Int, val columns: Int, val rows: Int)

    fun x(grid: Double): Double = (grid + originX) * step
    fun y(grid: Double): Double = (grid + originY) * step

    val timingMarks: List<TemplateRect> = List(timingMarkCount) { index ->
        TemplateRect(
            left = x(timingMarkX - timingMarkWidth / 2.0),
            top = y(index - timingMarkHeight / 2.0),
            width = timingMarkWidth * step,
            height = timingMarkHeight * step
        )
    }

    val bars: List<TemplateRect> = bars.map { bar ->
        TemplateRect(x(bar.left), y(bar.top), (bar.right - bar.left) * step, (bar.bottom - bar.top) * step)
    }

    /** Canonical radius of the printed circles. */
    val bubbleRadius: Double = bubbleRadius * step

    /** Neighbouring bubbles, grouped so that every part of the sheet has a few groups. */
    val bubblePatches: List<List<TemplatePoint>> = bubbleBlocks.flatMap { block ->
        block.split(block.columns, PATCH_SIZE).flatMap { columns ->
            block.split(block.rows, PATCH_SIZE).map { rows ->
                rows.flatMap { row -> columns.map { TemplatePoint(x((block.left + it).toDouble()), y((block.top + row).toDouble())) } }
            }
        }
    }

    private fun BubbleBlock.split(count: Int, size: Int): List<List<Int>> {
        val parts = maxOf(1, (count + size / 2) / size)
        return List(parts) { part -> (part * count / parts until (part + 1) * count / parts).toList() }
    }

    /**
     * Stands in for the corner markers of the app's own forms. The ids are outside the marker
     * dictionary; being stored with the document they keep a copied or shared form readable.
     */
    val fiducials: List<FiducialSpec> = FiducialCorner.entries.mapIndexed { index, corner ->
        val right = corner == FiducialCorner.TOP_RIGHT || corner == FiducialCorner.BOTTOM_RIGHT
        val bottom = corner == FiducialCorner.BOTTOM_RIGHT || corner == FiducialCorner.BOTTOM_LEFT
        FiducialSpec(
            corner = corner,
            markerId = markerIdBase(id) + index,
            bounds = TemplateRect(
                left = if (right) space.width - CORNER_INSET - CORNER_SIZE else CORNER_INSET,
                top = if (bottom) space.height - CORNER_INSET - CORNER_SIZE else CORNER_INSET,
                width = CORNER_SIZE,
                height = CORNER_SIZE
            )
        )
    }

    companion object {
        private const val PATCH_SIZE = 7
        private const val CORNER_INSET = 10.0
        private const val CORNER_SIZE = 20.0

        internal fun markerIdBase(formId: Int): Int = 1_000 + formId * 10
    }
}

/** Every ready-made form the app can read. Never reuse an id: saved forms refer to it. */
object PrintedForms {
    /** "Zafer Yayınları, İlkokul & Ortaokul Cevap Kâğıdı", form kodu LGS 20-20. */
    val ZAFER_LGS_20_20 = PrintedForm(
        id = 1,
        name = "Zafer LGS 20-20",
        step = 26.0,
        originX = 4.4,
        originY = 8.0,
        space = TemplateSize(width = 1200.0, height = 1732.0),
        timingMarkCount = 55,
        timingMarkX = -2.87,
        timingMarkWidth = 0.92,
        timingMarkHeight = 0.35,
        bars = listOf(
            PrintedForm.Bar(21.46, -2.92, 40.46, -1.46), // Soyadı - Adı
            PrintedForm.Bar(7.56, 13.04, 13.17, 14.91), // Kitapçık türü
            PrintedForm.Bar(-1.54, 15.88, 4.53, 17.48), // Öğrenci no
            PrintedForm.Bar(7.45, 15.92, 18.52, 17.52), // T.C. kimlik no
            PrintedForm.Bar(-1.65, 29.02, 4.57, 30.02), // Sınav numarası
            PrintedForm.Bar(-1.64, 30.48, 24.93, 32.10), // Sözel bölüm
            PrintedForm.Bar(28.15, 30.50, 40.84, 32.10), // Sayısal bölüm
            PrintedForm.Bar(-1.67, 32.50, 3.90, 34.31), // Türkçe
            PrintedForm.Bar(12.40, 32.45, 17.86, 34.26), // Din Kültürü
            PrintedForm.Bar(19.37, 32.45, 24.81, 34.29), // İngilizce
            PrintedForm.Bar(28.40, 32.45, 33.88, 34.29), // Matematik
            PrintedForm.Bar(35.17, 32.51, 40.71, 34.29) // Fen Bilimleri
        ),
        bubbleRadius = 0.36,
        bubbleBlocks = listOf(
            PrintedForm.BubbleBlock(22, 0, columns = 19, rows = 29), // Soyadı - Adı
            PrintedForm.BubbleBlock(20, 0, columns = 1, rows = 29), // Şube
            PrintedForm.BubbleBlock(-1, 6, columns = 3, rows = 10), // Grup no
            PrintedForm.BubbleBlock(-1, 19, columns = 6, rows = 10), // Öğrenci no
            PrintedForm.BubbleBlock(8, 19, columns = 11, rows = 10) // T.C. kimlik no
        ) + listOf(0, 7, 14, 21, 30, 37).map { PrintedForm.BubbleBlock(it, 35, columns = 4, rows = 20) } // Dersler
    )

    val ALL: List<PrintedForm> = listOf(ZAFER_LGS_20_20)

    fun of(fiducials: List<FiducialSpec>): PrintedForm? {
        val ids = fiducials.map { it.markerId }.toSet()
        return ALL.firstOrNull { form -> form.fiducials.all { it.markerId in ids } }
    }
}

/** Center of a rectangle's corner i, clockwise from the top left; matches the detector's order. */
internal fun TemplateRect.corner(index: Int): TemplatePoint = when (index) {
    0 -> TemplatePoint(left, top)
    1 -> TemplatePoint(right, top)
    2 -> TemplatePoint(right, bottom)
    else -> TemplatePoint(left, bottom)
}

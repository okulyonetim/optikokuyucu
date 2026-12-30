package com.okulyonetim.optikokuyucu.omr.fiducial

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Collects the solid printed shapes of a photo or of a straightened sheet. */
internal object SolidMarks {
    fun of(light: PaperLight, width: Int, height: Int): List<SolidMark> {
        val shortSide = min(width, height)
        val black = light.darkerThan(BLACK).regions(minArea = max(12, (shortSide.toDouble() * shortSide * MIN_BLACK_AREA).toInt()))
            .mapNotNull { mark(it, shortSide, grow = 0, fill = 0.8..1.2, coloured = false) }
        val erosion = max(3, (shortSide * EROSION).roundToInt())
        val bars = light.darkerThan(COLOURED).eroded(erosion)
            .regions(minArea = max(20, (shortSide.toDouble() * shortSide * MIN_BAR_AREA).toInt()))
            .mapNotNull { mark(it, shortSide, grow = erosion - 1, fill = 0.5..1.2, coloured = true) }
        return black.largest() + bars.largest()
    }

    private fun mark(region: DarkRegion, shortSide: Int, grow: Int, fill: ClosedFloatingPointRange<Double>, coloured: Boolean): SolidMark? {
        val shape = region.shape()
        if (shape.length > shortSide * 0.95 || shape.thickness < 2.0) return null
        if (region.area / (shape.length * shape.thickness) !in fill) return null
        if (shape.length / shape.thickness > 40) return null
        return SolidMark(
            x = region.centerX,
            y = region.centerY,
            length = shape.length + grow,
            thickness = shape.thickness + grow,
            angle = atan2(shape.axisY, shape.axisX),
            coloured = coloured
        )
    }

    /** A photo of a patterned table cloth has thousands. */
    private fun List<SolidMark>.largest(): List<SolidMark> =
        if (size <= MAX_MARKS) this else sortedByDescending { it.length * it.thickness }.take(MAX_MARKS)

    /** How much two shapes differ: 0 for equal ones, null when they cannot be the same print. */
    fun difference(a: SolidMark, b: SolidMark, scale: Double): Double? {
        if (a.coloured != b.coloured) return null
        val length = b.length / (a.length * scale)
        val thickness = b.thickness / (a.thickness * scale)
        if (length !in 0.68..1.47 || thickness !in 0.6..1.67) return null
        return abs(kotlin.math.ln(length)) + abs(kotlin.math.ln(thickness))
    }

    private const val BLACK = 0.62f
    private const val COLOURED = 0.80f
    private const val MIN_BLACK_AREA = 0.00003
    private const val MIN_BAR_AREA = 0.0002
    private const val EROSION = 0.005
    private const val MAX_MARKS = 700
}

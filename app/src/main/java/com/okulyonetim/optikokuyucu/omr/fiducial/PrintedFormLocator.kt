package com.okulyonetim.optikokuyucu.omr.fiducial

import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import com.okulyonetim.optikokuyucu.omr.geometry.CanonicalHomographySolver
import com.okulyonetim.optikokuyucu.omr.geometry.CanonicalRegistration
import com.okulyonetim.optikokuyucu.omr.geometry.ImagePoint
import com.okulyonetim.optikokuyucu.omr.geometry.PointCorrespondence
import com.okulyonetim.optikokuyucu.omr.template.OmrTemplate
import com.okulyonetim.optikokuyucu.omr.template.TemplateRect
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal class PrintedFormMatch(
    /** Null while only the timing marks are visible; those alone say nothing about the far side. */
    val registration: CanonicalRegistration?
)

/**
 * Finds a [PrintedForm] in a photo, in any rotation.
 *
 * 1. The timing marks form a long, evenly spaced column that nothing else on a desk looks like. They
 *    give the scale, the rotation and the left edge.
 * 2. The solid header bars are looked up from there, nearest first, and pin down the rest of the
 *    sheet. A form with other bars never gets a registration, so it cannot be misread.
 * 3. [PrintedFormRefiner] aligns the printed circles themselves.
 */
internal class PrintedFormLocator(private val form: PrintedForm, private val template: OmrTemplate) {

    fun locate(image: GrayImage): PrintedFormMatch? {
        val light = PaperLight(image)
        val shortSide = min(image.width, image.height)
        val marks = light.darkerThan(BLACK).regions(minArea = max(12, (shortSide * shortSide * MIN_MARK_AREA).toInt()))
            .mapNotNull { asTimingMark(it, shortSide) }
        val column = longestColumn(marks) ?: return null

        val step = hypot(column.last().x - column.first().x, column.last().y - column.first().y) /
            (column.last().index - column.first().index)
        val erosion = max(3, (step * BAR_EROSION_STEPS).roundToInt())
        val bars = light.darkerThan(COLOURED).eroded(erosion).regions(minArea = (step * step * MIN_BAR_AREA_STEPS).toInt())

        val refiner = PrintedFormRefiner(form, template)
        val best = alignments(column)
            .mapNotNull { marksOnForm -> register(marksOnForm, bars, erosion)?.let { marksOnForm to it } }
            .sortedBy { (_, registration) -> registration.normalizedReprojectionError }
            .firstNotNullOfOrNull { (marksOnForm, registration) -> refiner.refine(image, registration, points(marksOnForm)) }
        return PrintedFormMatch(best)
    }

    private class Mark(val x: Double, val y: Double, val shape: RegionShape)
    private class ColumnMark(val index: Int, val x: Double, val y: Double, val shape: RegionShape)

    private fun asTimingMark(region: DarkRegion, shortSide: Int): Mark? {
        val shape = region.shape()
        if (shape.length !in shortSide * 0.007..shortSide * 0.07) return null
        if (shape.thickness < 2.0 || shape.length / shape.thickness !in 1.7..4.4) return null
        if (region.area / (shape.length * shape.thickness) !in 0.8..1.15) return null
        return Mark(region.centerX, region.centerY, shape)
    }

    /** Walks from mark to mark; a few missing ones (a finger, a stain) are bridged. */
    private fun longestColumn(marks: List<Mark>): List<ColumnMark>? {
        if (marks.size < form.timingMarkCount - MAX_MISSING_MARKS) return null
        val sorted = marks.sortedBy { it.y }
        val visited = BooleanArray(sorted.size)
        val order = sorted.indices.associateBy { sorted[it] }
        var best: List<ColumnMark>? = null

        fun nearest(x: Double, y: Double, reach: Double, like: Mark): Mark? {
            var result: Mark? = null
            var distance = reach
            var index = lowerBound(sorted, y - reach)
            while (index < sorted.size && sorted[index].y <= y + reach) {
                val candidate = sorted[index]
                val offset = hypot(candidate.x - x, candidate.y - y)
                if (offset < distance && candidate !== like && candidate.shape.length / like.shape.length in 0.72..1.38) {
                    result = candidate
                    distance = offset
                }
                index += 1
            }
            return result
        }

        for (start in sorted) {
            if (visited[order.getValue(start)]) continue
            val found = sortedMapOf(0 to start)
            // The marks lie across the column, so the column runs along their short side.
            for (direction in intArrayOf(1, -1)) {
                var current = start
                var index = 0
                var stepX = -start.shape.axisY * start.shape.length * STEP_PER_LENGTH * direction
                var stepY = start.shape.axisX * start.shape.length * STEP_PER_LENGTH * direction
                walk@ while (true) {
                    for (skipped in 1..MAX_MISSING_MARKS) {
                        val next = nearest(
                            x = current.x + stepX * skipped,
                            y = current.y + stepY * skipped,
                            reach = current.shape.length * if (index == 0 || skipped > 2) 0.3 else 0.2,
                            like = current
                        ) ?: continue
                        index += skipped * direction
                        if (index in found || abs(index) > form.timingMarkCount) break@walk
                        stepX = (next.x - current.x) / skipped
                        stepY = (next.y - current.y) / skipped
                        found[index] = next
                        current = next
                        continue@walk
                    }
                    break
                }
            }
            found.values.forEach { visited[order.getValue(it)] = true }
            if (found.size > (best?.size ?: 0)) {
                val first = found.firstKey()
                best = found.map { (index, mark) -> ColumnMark(index - first, mark.x, mark.y, mark.shape) }
            }
        }
        return best?.takeIf {
            it.size >= form.timingMarkCount - MAX_MISSING_MARKS && it.last().index < form.timingMarkCount
        }
    }

    private fun lowerBound(marks: List<Mark>, y: Double): Int {
        var low = 0
        var high = marks.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (marks[middle].y < y) low = middle + 1 else high = middle
        }
        return low
    }

    /** The column may be upside down in the photo, and marks may be missing at either end. */
    private fun alignments(column: List<ColumnMark>): List<List<ColumnMark>> {
        val span = column.last().index
        val free = form.timingMarkCount - 1 - span
        val reversed = column.asReversed().map { ColumnMark(span - it.index, it.x, it.y, it.shape) }
        return listOf(column, reversed).flatMap { marks ->
            (0..free).map { shift -> marks.map { ColumnMark(it.index + shift, it.x, it.y, it.shape) } }
        }
    }

    private fun points(marks: List<ColumnMark>): List<PointCorrespondence> =
        marks.map { PointCorrespondence(ImagePoint(it.x, it.y), form.timingMarks[it.index].center) }

    private fun register(marks: List<ColumnMark>, regions: List<DarkRegion>, erosion: Int): CanonicalRegistration? {
        val markPoints = points(marks)
        val length = hypot(marks.last().x - marks.first().x, marks.last().y - marks.first().y)
        val downX = (marks.last().x - marks.first().x) / length
        val downY = (marks.last().y - marks.first().y) / length
        // A photo is never mirrored: with the marks running down, the sheet lies to their right.
        val rightX = downY
        val rightY = -downX
        val grow = (erosion - 1) / 2.0 * (abs(downX) + abs(downY))

        fun corners(region: DarkRegion): List<ImagePoint> = CORNER_SIGNS.map { (right, down) ->
            val (x, y) = region.extreme(rightX * right + downX * down, rightY * right + downY * down)
            ImagePoint(
                x = x + (rightX * right + downX * down) * grow,
                y = y + (rightY * right + downY * down) * grow
            )
        }

        val candidates = regions.map(::corners)
        val matched = HashMap<Int, List<ImagePoint>>()

        fun match(tolerance: (TemplateRect) -> Double, toImage: (Double, Double) -> ImagePoint?) {
            form.bars.forEachIndexed { index, bar ->
                val expected = List(4) { corner -> bar.corner(corner).let { toImage(it.x, it.y) } ?: return@forEachIndexed }
                val width = distance(expected[0], expected[1])
                val height = distance(expected[1], expected[2])
                val reach = tolerance(bar)
                matched.remove(index)
                candidates.filter { points ->
                    distance(points[0], points[1]) / width in 0.8..1.25 && distance(points[1], points[2]) / height in 0.6..1.6
                }.map { points -> points to List(4) { distance(points[it], expected[it]) }.average() }
                    .filter { it.second <= reach }
                    .minByOrNull { it.second }
                    ?.let { matched[index] = it.first }
            }
        }

        fun fit(): CanonicalRegistration? = CanonicalHomographySolver.solveLeastSquares(
            markPoints + matched.flatMap { (index, points) ->
                List(4) { PointCorrespondence(points[it], form.bars[index].corner(it)) }
            },
            template
        )

        val step = length / (marks.last().index - marks.first().index)
        val markColumnX = form.timingMarks.first().center.x
        // First guess from the marks alone: exact at the left edge, vaguer the further right.
        val guess = MarkFrame(marks, rightX, rightY)
        match({ bar -> step * (0.6 + GUESS_DRIFT * (bar.center.x - markColumnX) / form.step) }) { x, y ->
            guess.map((x - markColumnX) / form.step, (y - form.timingMarks.first().center.y) / form.step)
        }
        for (reach in doubleArrayOf(1.2, 0.6, 0.35)) {
            val transform = fit()?.templateToImage ?: return null
            match({ step * reach }) { x, y -> transform.map(x, y)?.let { ImagePoint(it.first, it.second) } }
        }

        val found = matched.keys.map { form.bars[it] }
        if (found.size < form.bars.size * MIN_BAR_SHARE) return null
        // Without any bar on the right the far side would only be guessed.
        if (found.none { it.right > form.space.width * 0.8 }) return null
        // A column counted one mark off does not fit together with the bars.
        return fit()?.takeIf { it.isReliable }
    }

    /** Position on the sheet from the timing marks only: along the column and straight away from it. */
    private class MarkFrame(private val marks: List<ColumnMark>, rightX: Double, rightY: Double) {
        private val slopeX: Double
        private val slopeY: Double
        private val startX: Double
        private val startY: Double

        init {
            // The marks tilt against each other in a perspective photo; a line through all of them
            // is far steadier than the direction of one small mark.
            val xs = marks.map { it.index.toDouble() }
            val signs = marks.map { if (it.shape.axisX * rightX + it.shape.axisY * rightY >= 0.0) 1.0 else -1.0 }
            val spacing = spacingLine()
            val dirX = marks.mapIndexed { i, mark -> mark.shape.axisX * signs[i] * spacing(mark.index) }
            val dirY = marks.mapIndexed { i, mark -> mark.shape.axisY * signs[i] * spacing(mark.index) }
            val (ax, bx) = line(xs, dirX)
            val (ay, by) = line(xs, dirY)
            startX = ax
            slopeX = bx
            startY = ay
            slopeY = by
        }

        fun map(right: Double, down: Double): ImagePoint? {
            val lower = marks.lastOrNull { it.index <= down } ?: marks.first()
            val upper = marks.firstOrNull { it.index > lower.index } ?: marks.last()
            val (from, to) = if (lower.index == upper.index) marks[marks.size - 2] to upper else lower to upper
            val share = (down - from.index) / (to.index - from.index)
            return ImagePoint(
                x = from.x + (to.x - from.x) * share + (startX + slopeX * down) * right,
                y = from.y + (to.y - from.y) * share + (startY + slopeY * down) * right
            )
        }

        private fun spacingLine(): (Int) -> Double {
            val pairs = marks.zipWithNext()
            val (start, slope) = line(
                pairs.map { (a, b) -> (a.index + b.index) / 2.0 },
                pairs.map { (a, b) -> hypot(b.x - a.x, b.y - a.y) / (b.index - a.index) }
            )
            return { index -> start + slope * index }
        }

        private fun line(xs: List<Double>, ys: List<Double>): Pair<Double, Double> {
            val meanX = xs.average()
            val meanY = ys.average()
            val spread = xs.sumOf { (it - meanX) * (it - meanX) }.coerceAtLeast(1e-9)
            val slope = xs.indices.sumOf { (xs[it] - meanX) * (ys[it] - meanY) } / spread
            return meanY - slope * meanX to slope
        }
    }

    private fun distance(a: ImagePoint, b: ImagePoint): Double = hypot(a.x - b.x, a.y - b.y)

    private companion object {
        /** Share of the paper's brightness: black print, sharp or blurred. */
        const val BLACK = 0.62f

        /** Coloured bars as well; magenta has 0.4 to 0.7. */
        const val COLOURED = 0.80f
        const val MIN_MARK_AREA = 0.00002
        const val MAX_MISSING_MARKS = 6
        const val STEP_PER_LENGTH = 1.087
        const val BAR_EROSION_STEPS = 0.24
        const val MIN_BAR_AREA_STEPS = 1.2
        const val MIN_BAR_SHARE = 0.6
        const val GUESS_DRIFT = 0.12
        val CORNER_SIGNS = listOf(-1.0 to -1.0, 1.0 to -1.0, 1.0 to 1.0, -1.0 to 1.0)
    }
}

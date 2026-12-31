package com.okulyonetim.optikokuyucu.omr.bubble

import com.okulyonetim.optikokuyucu.omr.fiducial.TaughtForm
import com.okulyonetim.optikokuyucu.omr.fiducial.isBought
import com.okulyonetim.optikokuyucu.omr.geometry.ImagePoint
import com.okulyonetim.optikokuyucu.omr.template.OmrTemplate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Measures the marks on a bought form, whose print the app did not choose.
 *
 * - Its letters can be so large and dark that an empty "B" looks like a faint mark. A taught form
 *   shows the empty sheet; what the print alone scores there is taken off again.
 * - A sheet that is not quite flat lies a few units beside its place here and there. Every line of
 *   bubbles is moved onto its printed circles before it is measured.
 */
internal class PrintedGround private constructor(private val areas: List<Area>, private val printed: List<Spot>, blank: GrayImage?) {
    /** One bubble; [name] is unique within the form. */
    class Spot(val name: String, val x: Double, val y: Double, val radius: Double)

    /** Lines of one lesson or number, from top to bottom. [alike] names the bubbles with the same letter. */
    class Area(val lines: List<List<Spot>>, val alike: (Spot) -> String)

    /**
     * Bubbles that show together where a line lies. The search in steps of [WIDE_STEP] ends before half
     * the way to the next bubble, or it would settle on that one; a field that stands alone may be farther off.
     */
    private class Guides(val spots: List<Spot>) {
        val stepsX = stepsTo(spots.flatMap { a -> spots.filter { abs(it.y - a.y) < a.radius }.map { it.x - a.x } })
        val stepsY = stepsTo(spots.flatMap { a -> spots.filter { abs(it.x - a.x) < a.radius }.map { it.y - a.y } })

        private fun stepsTo(distances: List<Double>): Int =
            (min(FARTHEST, (distances.filter { it > 1.0 }.minOrNull() ?: Double.MAX_VALUE) * 0.42) / WIDE_STEP).toInt().coerceAtLeast(2)
    }

    /** The bubbles that show where a line lies: its own, those of its neighbours or, in a small field, any near it. */
    private val guides: Map<Area, List<Guides>> = areas.associateWith { area ->
        area.lines.indices.map { index ->
            val own = area.lines.subList(max(0, index - 1), min(area.lines.size, index + 2)).flatten()
            Guides(if (own.size >= MIN_GUIDES) own else own + printed.map { it to own.minOf { spot -> hypot(it.x - spot.x, it.y - spot.y) } }
                .filter { (spot, distance) -> distance > spot.radius && distance < spot.radius * GUIDE_REACH }.sortedBy { it.second }.take(MIN_GUIDES).map { it.first })
        }
    }

    /** What the empty print of each bubble scores. */
    private val print: Map<String, Double> = blank?.let(::printOn).orEmpty()

    fun scores(image: GrayImage): Map<String, Double> {
        val raw = rawScores(image)
        if (print.isEmpty()) return raw
        // Light, sharpness and distance change the print of all bubbles alike. At least half of them
        // are empty, so the middle one tells by how much.
        val ratios = print.filterValues { it >= CLEAR_PRINT }.map { (name, ground) -> raw.getValue(name) / ground }.sorted()
        val strength = if (ratios.size < MIN_RATIOS) 1.0 else ratios[ratios.size * 2 / 5].coerceIn(MIN_STRENGTH, MAX_STRENGTH)
        return raw.mapValues { (name, score) -> withoutPrint(score, print.getValue(name) * strength) }
    }

    private fun rawScores(image: GrayImage): Map<String, Double> = buildMap {
        areas.forEach { area ->
            val moves = movesOf(area, image)
            area.lines.forEachIndexed { index, line ->
                val (dx, dy) = moves[index]
                line.forEach { put(it.name, BubbleInkScorer.score(image, ImagePoint(it.x + dx, it.y + dy), it.radius)) }
            }
        }
    }

    private fun printOn(blank: GrayImage): Map<String, Double> {
        val raw = rawScores(blank)
        return areas.flatMap { area ->
            // The same letter is printed alike in every line; a speck on the photo is not.
            area.lines.flatten().groupBy(area.alike).values.flatMap { spots ->
                val middle = spots.map { raw.getValue(it.name) }.sorted()[spots.size / 2]
                spots.map { it.name to middle.coerceIn(0.0, MAX_PRINT) }
            }
        }.toMap()
    }

    // region Lines on their place

    private fun movesOf(area: Area, image: GrayImage): List<Pair<Double, Double>> {
        val guides = guides.getValue(area)
        val seen = guides.map { moveOf(it, image, 0.0 to 0.0) }.toMutableList()
        // Where the paper bends far away from its place, each line starts from the one before.
        for (index in 1..seen.lastIndex) if (seen[index] == null) seen[index] = seen[index - 1]?.let { moveOf(guides[index], image, it) }
        for (index in seen.lastIndex - 1 downTo 0) if (seen[index] == null) seen[index] = seen[index + 1]?.let { moveOf(guides[index], image, it) }
        return area.lines.indices.map { index ->
            // The neighbours know better than a line full of scribbles.
            val near = (max(0, index - 1)..min(seen.lastIndex, index + 1)).mapNotNull { seen[it] }
            if (near.isEmpty()) 0.0 to 0.0
            else near.map { it.first }.sorted()[near.size / 2] to near.map { it.second }.sorted()[near.size / 2]
        }
    }

    /** By how much the printed circles lie beside their place, looked for around [start]; null when they do not show it. */
    private fun moveOf(guides: Guides, image: GrayImage, start: Pair<Double, Double>): Pair<Double, Double>? {
        val near = bestMove(guides.spots, image, start, guides.stepsX, guides.stepsY, WIDE_STEP) ?: return null
        return bestMove(guides.spots, image, near, FINE_REACH, FINE_REACH, FINE_STEP)
    }

    private fun bestMove(spots: List<Spot>, image: GrayImage, start: Pair<Double, Double>, reachX: Int, reachY: Int, step: Double): Pair<Double, Double>? {
        val wide = 2 * reachX + 1
        val high = 2 * reachY + 1
        val fits = DoubleArray(wide * high) { index ->
            circlesAt(spots, image, start.first + (index % wide - reachX) * step, start.second + (index / wide - reachY) * step)
        }
        val best = fits.indices.maxBy { fits[it] }
        val row = best / wide
        val column = best % wide
        // A best value at the rim means the circles are somewhere else.
        if (fits[best] < MIN_CIRCLE || row == 0 || column == 0 || row == high - 1 || column == wide - 1) return null
        val x = column - reachX + peak(fits[best - 1], fits[best], fits[best + 1])
        val y = row - reachY + peak(fits[best - wide], fits[best], fits[best + wide])
        return start.first + x * step to start.second + y * step
    }

    private fun peak(before: Double, middle: Double, after: Double): Double {
        val bend = before - 2 * middle + after
        return if (abs(bend) < 1e-9) 0.0 else ((before - after) / (2 * bend)).coerceIn(-0.5, 0.5)
    }

    /** How much darker the circles are than the paper just around them. */
    private fun circlesAt(spots: List<Spot>, image: GrayImage, dx: Double, dy: Double): Double {
        var sum = 0.0
        for (spot in spots) {
            val paper = meanOn(image, PAPER, spot.x + dx, spot.y + dy, spot.radius)
            val circle = meanOn(image, CIRCLE, spot.x + dx, spot.y + dy, spot.radius)
            // A pencilled bubble counts, but not more than a printed one.
            sum += ((paper - circle) / max(paper, 20.0)).coerceIn(-MAX_CIRCLE, MAX_CIRCLE)
        }
        return sum / spots.size
    }

    /** Runs a million times for a frame, so it works on plain arrays. */
    private fun meanOn(image: GrayImage, points: DoubleArray, x: Double, y: Double, radius: Double): Double {
        var sum = 0
        var index = 0
        while (index < points.size) {
            val column = (x + points[index] * radius).toInt().coerceIn(0, image.width - 1)
            val row = (y + points[index + 1] * radius).toInt().coerceIn(0, image.height - 1)
            sum += image.pixels[row * image.width + column].toInt() and 0xFF
            index += 2
        }
        return sum * 2.0 / points.size
    }

    // endregion

    companion object {
        /** Null for the app's own forms, which are printed the way the scorer expects. */
        fun ofQuestions(template: OmrTemplate): PrintedGround? = of(template) {
            template.bubbleRows.groupBy { it.id.substringBeforeLast(':') }.values.map { rows ->
                val answers = rows.associate { row -> row.id to row.bubbles.map { Spot("${row.id}/${it.id}", it.center.x, it.center.y, it.radius) } }
                Area(answers.values.sortedBy { line -> line.sumOf { it.y } / line.size }) { it.name.substringAfterLast('/') }
            }
        }

        fun ofGrids(template: OmrTemplate): PrintedGround? = of(template) {
            template.markGrids.map { grid ->
                val spots = grid.columns.flatMap { column -> column.marks.map { Spot("${grid.id}/${column.id}/${it.id}", it.center.x, it.center.y, it.radius) } }
                val lines = mutableListOf<MutableList<Spot>>()
                spots.sortedBy { it.y }.forEach { spot ->
                    val line = lines.lastOrNull()
                    if (line != null && spot.y - line.last().y < spot.radius * 0.7) line += spot else lines += mutableListOf(spot)
                }
                Area(lines) { it.name.substringAfterLast('/') }
            }
        }

        private fun of(template: OmrTemplate, areas: () -> List<Area>): PrintedGround? =
            if (!template.isBought) null else PrintedGround(
                areas = areas().filter { it.lines.isNotEmpty() },
                printed = template.taughtForm?.bubbles.orEmpty().map { Spot("", it.x, it.y, TaughtForm.BUBBLE_RADIUS) },
                blank = template.taughtForm?.enlargedPicture()
            )

        /** A full mark covers the print and keeps its score; what is less than the print is empty. */
        private fun withoutPrint(score: Double, print: Double): Double =
            if (score >= FULL_MARK) score else ((score - print) * FULL_MARK / (FULL_MARK - print)).coerceAtLeast(0.0)

        private const val FULL_MARK = 0.30
        private const val MAX_PRINT = 0.18
        private const val CLEAR_PRINT = 0.04
        private const val MIN_RATIOS = 12
        private const val MIN_STRENGTH = 0.5
        private const val MAX_STRENGTH = 1.5

        private const val MIN_GUIDES = 8
        private const val GUIDE_REACH = 16.0
        private const val FARTHEST = 18.0
        private const val WIDE_STEP = 2.2
        private const val FINE_REACH = 2
        private const val FINE_STEP = 1.1
        private const val MIN_CIRCLE = 0.012
        private const val MAX_CIRCLE = 0.25
        private val CIRCLE = circle(1.0, 16)
        private val PAPER = circle(1.32, 8)

        /** x, y, x, y… in radii of the bubble. */
        private fun circle(share: Double, points: Int) = DoubleArray(points * 2) {
            val turn = 2 * PI * (it / 2 + 0.5) / points
            share * if (it % 2 == 0) cos(turn) else sin(turn)
        }
    }
}

package com.okulyonetim.optikokuyucu.omr.fiducial

import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Lays a grid of bubbles over a frame that a teacher drew around them, for print the search could not
 * read. A finger is only accurate to about a bubble, so the grid is moved until its circles lie on
 * printed ones. [print] has one pixel per unit of the form.
 */
internal class BubbleLattice(print: GrayImage, private val left: Double, private val top: Double, private val right: Double, private val bottom: Double) {
    private val originX = left.toInt() - MARGIN
    private val originY = top.toInt() - MARGIN
    private val wide = (right - left).toInt() + 2 * MARGIN
    private val high = (bottom - top).toInt() + 2 * MARGIN

    /** How well a circle fits around every place. */
    private val exactFits = BubbleFinder(darkened(print)).ringsAt(TaughtForm.BUBBLE_RADIUS, EDGE, EDGE, wide, high)

    /** The same up to two units beside it, so that a grid that is nearly right is noticed. */
    private val fits = exactFits.highest(2, 0).highest(0, 2)

    /** The same anywhere within half the way to the next column: shows the rows before the columns are known. */
    private val rowFits = fits.highest(HALF_STEP, 0)

    /** The frame and its surroundings with pale print made as dark as any other. */
    private fun darkened(print: GrayImage): GrayImage {
        val width = wide + 2 * EDGE
        val height = high + 2 * EDGE
        val values = IntArray(width * height) { index ->
            val x = (originX - EDGE + index % width).coerceIn(0, print.width - 1)
            val y = (originY - EDGE + index / width).coerceIn(0, print.height - 1)
            print.pixels[y * print.width + x].toInt() and 0xFF
        }
        val sorted = values.sortedArray()
        val ink = sorted[values.size / 20]
        val paper = sorted[values.size * 9 / 10]
        // An empty place has no print to bring out, only the grain of the paper.
        val range = (paper - ink).coerceAtLeast(8)
        return GrayImage(width, height, ByteArray(values.size) { (235 - (paper - values[it]) * 170 / range).coerceIn(0, 255).toByte() })
    }

    private fun FloatArray.highest(reachX: Int, reachY: Int): FloatArray = FloatArray(size) { index ->
        val x = index % wide
        val y = index / wide
        var best = 0f
        for (row in max(0, y - reachY)..min(high - 1, y + reachY)) for (column in max(0, x - reachX)..min(wide - 1, x + reachX)) {
            best = max(best, this[row * wide + column])
        }
        best
    }

    val mostColumns: Int = most(right - left, MAX_COLUMNS)
    val mostRows: Int = most(bottom - top, MAX_ROWS)

    /** Bubbles cannot lie over each other. */
    private fun most(length: Double, limit: Int): Int = ((length + TaughtForm.BUBBLE_RADIUS) / CLOSEST).toInt().coerceIn(1, limit)

    /** The grid with the most likely number of columns and rows; the blocks of a sheet share their spacing. */
    fun best(form: TaughtForm): BubbleGrid {
        val blocks = form.bubbles.groupBy { it.block }.values.filter { it.size >= 8 }
        fun step(places: (SheetBubble) -> Double): Double = blocks.flatMap { block ->
            val steps = BubbleBlocks.clusters(block.map(places), TaughtForm.BUBBLE_RADIUS * 0.9).map { it.average() }.zipWithNext { a, b -> b - a }
            steps.filter { it < TaughtForm.BUBBLE_RADIUS * 6 }
        }.sorted().let { if (it.isEmpty()) TaughtForm.BUBBLE_RADIUS * 2.7 else it[it.size / 2] }
        fun likely(length: Double, step: Double, most: Int) = (((length - 2 * TaughtForm.BUBBLE_RADIUS - LOOSE_FRAME) / step).roundToInt() + 1).coerceIn(1, most)
        val columns = likely(right - left, step { it.x }, mostColumns)
        val rows = likely(bottom - top, step { it.y }, mostRows)
        fun around(count: Int, most: Int) = (count - 1..count + 1).filter { it in 1..most }
        return around(columns, mostColumns).flatMap { c -> around(rows, mostRows).map { r -> grid(c, r) } }
            .maxBy { (across, down) ->
                // Leaving out a pale column at the edge would make the others look better.
                val size = (across.count * down.count).toDouble().pow(0.25)
                // On very pale print the grain of the paper must not outweigh the usual spacing.
                val doubt = if (across.count == columns && down.count == rows) 1.0 else UNUSUAL
                fitOf(across, down) * size * doubt
            }
            .let { (across, down) -> BubbleGrid(across.places, down.places) }
    }

    fun with(columns: Int, rows: Int): BubbleGrid = grid(columns, rows).let { (across, down) -> BubbleGrid(across.places, down.places) }

    private fun grid(columns: Int, rows: Int): Pair<Span, Span> {
        val radius = TaughtForm.BUBBLE_RADIUS
        val startX = Span(left + radius, right - radius, columns)
        val startY = Span(top + radius, bottom - radius, rows)
        var down = startY.near(7, 2.0).maxBy { fitOf(startX, it, rowFits) }
        var across = startX.near(7, 2.0).maxBy { fitOf(it, down) }
        repeat(2) {
            down = down.near(3, 1.0).maxBy { fitOf(across, it) }
            across = across.near(3, 1.0).maxBy { fitOf(it, down) }
        }
        repeat(2) {
            down = down.near(6, 0.5).maxBy { fitOf(across, it, exactFits) }
            across = across.near(6, 0.5).maxBy { fitOf(it, down, exactFits) }
        }
        return across to down
    }

    /** Evenly spaced lines from [from] to [to]. */
    private class Span(val from: Double, val to: Double, val count: Int) {
        val places: List<Double> = if (count == 1) listOf((from + to) / 2) else List(count) { from + it * (to - from) / (count - 1) }

        fun moved(start: Double, end: Double) = Span(from + start, to + end, count)

        /** The nearest first, so that a frame without any ink stays where it was drawn. */
        fun near(reach: Int, step: Double): List<Span> {
            val shifts = (-reach..reach).map { it * step }
            val pairs = if (count == 1) shifts.map { it to it } else shifts.flatMap { a -> shifts.map { b -> a to b } }
            return pairs.sortedBy { (a, b) -> abs(a) + abs(b) }.map { (a, b) -> moved(a, b) }
                .filter { count == 1 || (it.to - it.from) / (count - 1) >= CLOSEST }.ifEmpty { listOf(this) }
        }
    }

    private fun fitOf(across: Span, down: Span, map: FloatArray = fits): Double {
        var sum = 0.0
        across.places.forEach { x ->
            val column = (x - originX).roundToInt()
            if (column in 0 until wide) down.places.forEach { y ->
                val row = (y - originY).roundToInt()
                if (row in 0 until high) sum += map[row * wide + column]
            }
        }
        return sum / (across.count * down.count)
    }

    private companion object {
        /** A finger may leave out half a bubble. */
        const val MARGIN = 16
        const val HALF_STEP = 13
        /** Room for the circles at the edge of the searched places. */
        const val EDGE = 16
        const val UNUSUAL = 0.95
        /** A frame is drawn around the bubbles, not on them. */
        const val LOOSE_FRAME = 8.0
        const val MAX_COLUMNS = 12
        const val MAX_ROWS = 60
        const val CLOSEST = TaughtForm.BUBBLE_RADIUS * 1.9
    }
}

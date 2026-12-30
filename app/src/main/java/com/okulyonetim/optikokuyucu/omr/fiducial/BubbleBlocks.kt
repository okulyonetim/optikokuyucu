package com.okulyonetim.optikokuyucu.omr.fiducial

import kotlin.math.abs

/** A bubble of a taught form; bubbles of one printed block share [block]. */
data class SheetBubble(val x: Double, val y: Double, val block: Int)

/** Bubbles in straight rows and columns: [columns] and [rows] hold their places on the sheet. */
data class BubbleGrid(val columns: List<Double>, val rows: List<Double>) {
    val left: Double get() = columns.first()
    val right: Double get() = columns.last()
    val top: Double get() = rows.first()
    val bottom: Double get() = rows.last()
}

/**
 * Sorts the found rings of a straightened sheet into printed blocks. Rings that belong to no row and no
 * column are letters or drawings and are dropped; a bubble the search missed is filled in when the
 * print shows at least a trace of it.
 */
internal class BubbleBlocks(private val radius: Double, private val trace: (x: Double, y: Double) -> Boolean) {

    fun arrange(found: List<FoundBubble>): List<SheetBubble> {
        val groups = groups(found)
        val result = mutableListOf<SheetBubble>()
        val single = mutableListOf<FoundBubble>()
        var block = 0
        groups.forEach { members ->
            val grid = gridOf(members)
            val nodes = grid?.nodes(members).orEmpty()
            if (nodes.size < MIN_BLOCK) single += members
            else {
                nodes.forEach { (x, y) -> result += SheetBubble(x, y, block) }
                block += 1
            }
        }
        // "A   B" of a booklet field stand too far apart for a block, but on one line.
        val typical = found.map { it.score }.sorted().let { it.getOrElse(it.size / 2) { 0.0 } }
        val strong = single.filter { it.score >= typical * 0.6 }
        strong.filter { bubble ->
            strong.any { other ->
                other !== bubble &&
                    (abs(other.y - bubble.y) < radius * 0.35 && abs(other.x - bubble.x) < radius * SINGLE_REACH ||
                        abs(other.x - bubble.x) < radius * 0.35 && abs(other.y - bubble.y) < radius * SINGLE_REACH)
            }
        }.forEach { result += SheetBubble(it.x, it.y, block++) }
        return result
    }

    private fun groups(found: List<FoundBubble>): List<List<FoundBubble>> {
        val parent = IntArray(found.size) { it }
        fun root(index: Int): Int {
            var current = index
            while (parent[current] != current) {
                parent[current] = parent[parent[current]]
                current = parent[current]
            }
            return current
        }
        val order = found.indices.sortedBy { found[it].y }
        for (position in order.indices) {
            val a = found[order[position]]
            var k = position + 1
            while (k < order.size && found[order[k]].y - a.y < radius * LINK) {
                val b = found[order[k]]
                val dx = abs(b.x - a.x)
                val dy = b.y - a.y
                if (dy < radius * ALIGNED && dx < radius * LINK || dx < radius * ALIGNED) parent[root(order[k])] = root(order[position])
                k += 1
            }
        }
        return found.indices.groupBy(::root).values.map { indices -> indices.map { found[it] } }
    }

    private fun gridOf(members: List<FoundBubble>): BubbleGrid? {
        val columns = lines(members.map { it.x })
        val rows = lines(members.map { it.y })
        return if (columns.isEmpty() || rows.isEmpty()) null else BubbleGrid(columns, rows)
    }

    /** Places where enough bubbles stand; two lines closer than the usual step cannot both be real. */
    private fun lines(values: List<Double>): List<Double> {
        val clusters = clusters(values, radius * 0.9)
        val fullest = clusters.maxOf { it.size }
        val kept = clusters.filter { it.size >= fullest * MIN_LINE_SHARE }.toMutableList()
        while (kept.size > 2) {
            val gaps = kept.zipWithNext { a, b -> b.average() - a.average() }
            val step = gaps.sorted()[gaps.size / 2]
            val tight = gaps.indices.minBy { gaps[it] }
            if (gaps[tight] >= step * 0.8) break
            kept.removeAt(if (kept[tight].size < kept[tight + 1].size) tight else tight + 1)
        }
        return kept.map { it.sorted()[it.size / 2] }
    }

    private fun BubbleGrid.nodes(members: List<FoundBubble>): List<Pair<Double, Double>> = columns.flatMap { x ->
        rows.mapNotNull { y ->
            (x to y).takeIf {
                members.any { abs(it.x - x) < radius * 0.6 && abs(it.y - y) < radius * 0.6 } || trace(x, y)
            }
        }
    }

    companion object {
        private const val LINK = 3.8
        private const val ALIGNED = 0.4
        private const val SINGLE_REACH = 9.0
        private const val MIN_BLOCK = 4
        private const val MIN_LINE_SHARE = 0.2

        internal fun clusters(values: List<Double>, gap: Double): List<List<Double>> {
            val result = mutableListOf<MutableList<Double>>()
            values.sorted().forEach { value ->
                val last = result.lastOrNull()
                if (last != null && value - last.last() < gap) last += value else result += mutableListOf(value)
            }
            return result
        }

        /** The rows and columns of the bubbles inside a frame, or null when they do not fill a grid. */
        fun gridIn(bubbles: List<SheetBubble>, radius: Double): BubbleGrid? {
            if (bubbles.size < 2) return null
            val columns = clusters(bubbles.map { it.x }, radius * 0.9).map { it.average() }
            val rows = clusters(bubbles.map { it.y }, radius * 0.9).map { it.average() }
            return BubbleGrid(columns, rows).takeIf { bubbles.size >= columns.size * rows.size * 0.95 }
        }
    }
}

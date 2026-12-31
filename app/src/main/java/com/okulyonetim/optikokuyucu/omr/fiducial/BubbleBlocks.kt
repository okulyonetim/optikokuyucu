package com.okulyonetim.optikokuyucu.omr.fiducial

import kotlin.math.abs
import kotlin.math.max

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
 * column are letters, drawings or the gaps between four bubbles and are dropped. On a pale or small
 * picture the search misses many bubbles and tears a block apart; the rows and columns that are left
 * tell where the others have to be, and [strength] says how clearly a ring, or a whole one, is printed there.
 */
internal class BubbleBlocks(private val radius: Double, private val strength: (x: Double, y: Double, whole: Boolean) -> Double) {

    fun arrange(found: List<FoundBubble>): List<SheetBubble> {
        val result = mutableListOf<SheetBubble>()
        val single = mutableListOf<FoundBubble>()
        val taken = mutableListOf<Block>()
        var block = 0
        groups(found).sortedByDescending { it.size }.forEach { group ->
            val members = group.filter { bubble -> taken.none { it.covers(bubble) } }
            if (members.isEmpty()) return@forEach
            val nodes = blockOf(members)
            if (nodes == null || nodes.places.size < MIN_BLOCK) single += members
            else {
                taken += nodes
                nodes.places.forEach { (x, y) -> result += SheetBubble(x, y, block) }
                block += 1
            }
        }
        // "A   B" of a booklet field stand too far apart for a block, but on one line.
        val typical = found.map { it.score }.sorted().let { it.getOrElse(it.size / 2) { 0.0 } }
        val strong = single.filter { bubble -> bubble.score >= typical * 0.6 && taken.none { it.covers(bubble) } }
        strong.filter { bubble ->
            strong.any { other ->
                other !== bubble &&
                    (abs(other.y - bubble.y) < radius * 0.35 && abs(other.x - bubble.x) < radius * SINGLE_REACH ||
                        abs(other.x - bubble.x) < radius * 0.35 && abs(other.y - bubble.y) < radius * SINGLE_REACH)
            }
        }.forEach { result += SheetBubble(it.x, it.y, block++) }
        return result
    }

    private inner class Block(val places: List<Pair<Double, Double>>) {
        /** Two rings this close cannot both be printed. */
        fun covers(bubble: FoundBubble): Boolean =
            places.any { (x, y) -> abs(x - bubble.x) < radius * TOUCHING && abs(y - bubble.y) < radius * TOUCHING }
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

    private fun blockOf(members: List<FoundBubble>): Block? {
        val columns = lines(members) { it.x }.toMutableList()
        val rows = lines(members) { it.y }.toMutableList()
        if (columns.isEmpty() || rows.isEmpty()) return null
        fun shown(x: Double, y: Double): Double =
            max(strength(x, y, false), members.filter { abs(it.x - x) < radius * 0.6 && abs(it.y - y) < radius * 0.6 }.maxOfOrNull { it.score } ?: 0.0)

        val usual = columns.flatMap { x -> rows.map { y -> shown(x, y) } }.filter { it > 0.0 }.sorted().let { it.getOrNull(it.size / 2) } ?: return null
        val clear = usual * CLEAR
        // A line of a block is one on which most places show a clear ring.
        fun column(x: Double, share: Double) = rows.count { shown(x, it) >= clear } >= rows.size * share
        fun row(y: Double, share: Double) = columns.count { shown(it, y) >= clear } >= columns.size * share
        // The letters of a heading right above the block look like rings too, but like broken ones.
        fun wholeInRow(y: Double) = share(columns.map { it to y }, clear)
        fun wholeInColumn(x: Double) = share(rows.map { x to it }, clear)
        if (columns.size * rows.size >= MIN_LATTICE) {
            // Between the bubbles of a crowded block there are rings too; the real ones are printed all the way round.
            fun whole(byX: Double, byY: Double) = columns.sumOf { x -> rows.sumOf { y -> strength(x + byX, y + byY, true) } }
            val byX = if (columns.size < 3) 0.0 else columns.zipWithNext { a, b -> b - a }.middle() / 2
            val byY = if (rows.size < 3) 0.0 else rows.zipWithNext { a, b -> b - a }.middle() / 2
            val (moveX, moveY) = listOf(0.0 to 0.0, byX to 0.0, 0.0 to byY, byX to byY).maxBy { (x, y) -> whole(x, y) * if (x == 0.0 && y == 0.0) 1.2 else 1.0 }
            for (index in columns.indices) columns[index] += moveX
            for (index in rows.indices) rows[index] += moveY
        }
        if (columns.size * rows.size >= MIN_LATTICE) repeat(2) {
            fillGaps(rows) { row(it, 0.5) }
            fillGaps(columns) { column(it, 0.5) }
            val inRows = rows.map(::wholeInRow).middle() * WHOLE_SHARE
            val inColumns = columns.map(::wholeInColumn).middle() * WHOLE_SHARE
            extend(rows) { row(it, 0.7) && wholeInRow(it) >= inRows }
            extend(columns) { column(it, 0.7) && wholeInColumn(it) >= inColumns }
        }
        dropHeading(rows, ::wholeInRow)
        dropHeading(columns, ::wholeInColumn)
        // Printed question numbers below each other look like a column of poor rings.
        if (columns.size == 1 && wholeInColumn(columns[0]) < WHOLE_SHARE || rows.size == 1 && wholeInRow(rows[0]) < WHOLE_SHARE) return null
        val present = columns.map { x -> rows.map { y -> shown(x, y) >= clear } }
        val fullColumns = present.map { places -> places.count { it } >= rows.size * NEARLY_FULL }
        val fullRows = rows.indices.map { r -> present.count { it[r] } >= columns.size * NEARLY_FULL }
        return Block(columns.indices.flatMap { c ->
            rows.indices.mapNotNull { r ->
                // Nobody prints a grid with a hole in it.
                (columns[c] to rows[r]).takeIf { shown(columns[c], rows[r]) > 0.0 || fullColumns[c] && fullRows[r] }
            }
        })
    }

    /** Lines that were missed between two others. */
    private fun fillGaps(lines: MutableList<Double>, isLine: (Double) -> Boolean) {
        var index = 0
        while (index < lines.size - 1) {
            val gap = lines[index + 1] - lines[index]
            val parts = (2..(gap / (radius * CLOSEST)).toInt()).firstOrNull { parts ->
                (1 until parts).all { isLine(lines[index] + gap * it / parts) }
            }
            if (parts != null) lines.addAll(index + 1, (1 until parts).map { lines[index] + gap * it / parts })
            index += parts ?: 1
        }
    }

    /** Lines that were missed at the edges of the block. */
    private fun extend(lines: MutableList<Double>, isLine: (Double) -> Boolean) {
        if (lines.size < 2) return
        val step = lines.zipWithNext { a, b -> b - a }.middle()
        while (isLine(lines.first() - step)) lines.add(0, lines.first() - step)
        while (isLine(lines.last() + step)) lines.add(lines.last() + step)
    }

    private fun dropHeading(lines: MutableList<Double>, whole: (Double) -> Double) {
        val shares = lines.map(whole).toMutableList()
        val limit = shares.middle() * WHOLE_SHARE
        while (lines.size > 3 && shares.first() < limit) {
            lines.removeAt(0)
            shares.removeAt(0)
        }
        while (lines.size > 3 && shares.last() < limit) {
            lines.removeAt(lines.lastIndex)
            shares.removeAt(shares.lastIndex)
        }
    }

    /** How many of the rings that show at [places] are printed all the way round. */
    private fun share(places: List<Pair<Double, Double>>, clear: Double): Double {
        val seen = places.filter { (x, y) -> strength(x, y, false) >= clear }
        return if (seen.isEmpty()) 0.0 else seen.count { (x, y) -> strength(x, y, true) > 0.0 }.toDouble() / seen.size
    }

    private fun List<Double>.middle(): Double = sorted()[size / 2]

    /** Places where enough bubbles stand; two lines closer than a bubble is wide cannot both be real. */
    private fun lines(members: List<FoundBubble>, place: (FoundBubble) -> Double): List<Double> {
        val clusters = mutableListOf<MutableList<FoundBubble>>()
        members.sortedBy(place).forEach { bubble ->
            val last = clusters.lastOrNull()
            if (last != null && place(bubble) - place(last.last()) < radius * 0.9) last += bubble else clusters += mutableListOf(bubble)
        }
        val fullest = clusters.maxOf { it.size }
        val kept = clusters.filter { it.size >= fullest * MIN_LINE_SHARE }.toMutableList()
        fun List<FoundBubble>.center() = sumOf(place) / size
        while (kept.size > 1) {
            val gaps = kept.zipWithNext { a, b -> b.center() - a.center() }
            val step = gaps.middle()
            val tight = gaps.indices.minBy { gaps[it] }
            if (gaps[tight] >= max(step * 0.8, radius * CLOSEST)) break
            kept.removeAt(if (kept[tight].sumOf { it.score } < kept[tight + 1].sumOf { it.score }) tight else tight + 1)
        }
        return kept.map { line -> line.map(place).sorted()[line.size / 2] }
    }

    companion object {
        private const val LINK = 3.8
        private const val ALIGNED = 0.4
        private const val SINGLE_REACH = 9.0
        private const val MIN_BLOCK = 4
        private const val MIN_LINE_SHARE = 0.2
        private const val MIN_LATTICE = 8
        private const val CLOSEST = 1.9
        private const val TOUCHING = 1.6
        private const val CLEAR = 0.45
        private const val NEARLY_FULL = 0.6
        private const val WHOLE_SHARE = 0.5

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

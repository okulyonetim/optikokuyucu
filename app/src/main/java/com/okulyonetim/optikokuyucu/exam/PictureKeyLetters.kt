package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Checks the answers that were recognised on a picture against the print itself. A small picture makes
 * the recognition miss answers and take a "D" for a "0". But one key prints all its letters in one
 * type: the letters that were read show what an A, B, C, D and E look like here, and every answer of a
 * line such as "1. D  2. B  3. A" is compared with them. The place in the line gives its number.
 *
 * The words are in pixels of the picture. A letter that is like none or like two of the others becomes
 * "#", an unreadable answer the teacher has to fill in.
 */
internal class PictureKeyLetters(private val image: GrayImage) {
    /** A connected piece of ink. */
    private class Piece(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width get() = right - left + 1
        val height get() = bottom - top + 1
        val centerX get() = (left + right) / 2f
        val centerY get() = (top + bottom) / 2f
    }

    /** "12. D": digits, a sign and the answer as the last piece. */
    private class Cell(val pieces: List<Piece>, val answer: Piece, val digits: Int) {
        val left get() = pieces.first().left
        val right get() = pieces.last().right
        var number = 0
        var read: Char? = null
    }

    private class Row(val cells: List<Cell>, val centerY: Float)

    fun checked(words: List<PdfWord>): List<PdfWord> {
        val rows = rowsOf(words)
        if (rows.isEmpty()) return words
        val cells = rows.flatMap { it.cells }
        val high = cells.map { it.answer.height }.sorted()[cells.size / 2].toFloat()
        val looks = cells.associateWith { looks(it.answer, high) }
        val shapes = shapesOf(looks)
        if (shapes.size < 2) return words
        val exact = rows.flatMap { row ->
            row.cells.flatMap { cell ->
                val page = words.first().page
                val letter = letterOf(cell, looks.getValue(cell), shapes)
                listOf(
                    PdfWord(cell.number.toString(), page, cell.left.toFloat(), cell.answer.left - 1f, row.centerY, cell.answer.height.toFloat()),
                    PdfWord(letter?.toString() ?: "#", page, cell.answer.left.toFloat(), cell.answer.right.toFloat(), row.centerY, cell.answer.height.toFloat())
                )
            }
        }
        return words.filterNot { word -> rows.any { row -> row.cells.any { it.holds(word, row) } } } + exact
    }

    private fun Cell.holds(word: PdfWord, row: Row): Boolean =
        abs(word.baseline - row.centerY) < answer.height && word.center >= left - 1 && word.center <= right + 1

    // region Lines of answers

    private fun rowsOf(words: List<PdfWord>): List<Row> {
        val cells = words.filter { CELL.matches(it.text) }
        if (cells.size < MIN_CELLS) return emptyList()
        // Letters are as high as most pieces of ink around the recognised answers.
        val pieces = pieces()
        val heights = pieces.filter { piece -> cells.any { it.left - 1 <= piece.centerX && piece.centerX <= it.right + 1 && abs(it.baseline - piece.centerY) < piece.height } }
            .map { it.height }.filter { it >= MIN_HEIGHT }.sorted()
        if (heights.size < MIN_CELLS) return emptyList()
        val high = heights[heights.size / 2].toFloat()
        // The lines come from the print, so that one of which hardly a word was recognised is there too.
        val lines = mutableListOf<MutableList<Piece>>()
        pieces.filter { it.height >= high * 0.7f && it.height <= high * 1.5f && it.width <= high * 2.2f }.sortedBy { it.centerY }.forEach { piece ->
            val line = lines.lastOrNull()
            if (line != null && piece.centerY - line.map { it.centerY }.average() < high * 0.6) line += piece else lines += mutableListOf(piece)
        }
        val rows = mutableListOf<Row>()
        lines.filter { it.size >= MIN_IN_ROW * 2 }.forEach { line ->
            val centerY = line.map { it.centerY }.sorted()[line.size / 2]
            val near = cells.filter { abs(it.baseline - centerY) < high * 0.6f }
            rowAt(centerY, high, pieces, near, rows.lastOrNull())?.let { rows += it }
        }
        return rows
    }

    private fun rowAt(centerY: Float, high: Float, pieces: List<Piece>, words: List<PdfWord>, above: Row?): Row? {
        val inLine = whole(pieces.filter { abs(it.centerY - centerY) < high * 0.9f && it.height <= high * 1.5f && it.width <= high * 2.2f }.sortedBy { it.left }, high)
        val groups = mutableListOf<MutableList<Piece>>()
        inLine.forEach { piece ->
            val group = groups.lastOrNull()
            if (group != null && piece.left - group.maxOf { it.right } < high * CELL_GAP) group += piece else groups += mutableListOf(piece)
        }
        val cells = groups.mapNotNull { group ->
            val large = group.filter { it.height >= high * 0.7f }
            val answer = large.lastOrNull()?.takeIf { it.width <= high * 1.4f } ?: return@mapNotNull null
            // Specks behind the answer come from the packing of the picture.
            Cell(group.take(group.indexOf(answer) + 1), answer, large.size - 1).takeIf { large.size in 2..4 }
        }
        if (cells.size < MIN_IN_ROW) return null
        // Something between the cells that was not taken for one would move all numbers after it.
        val steps = cells.zipWithNext { a, b -> b.answer.centerX - a.answer.centerX }
        val step = steps.sorted()[steps.size / 2]
        if (steps.any { abs(it - step) > step * 0.35f }) return null
        val start = startOf(cells, words, above?.takeIf { centerY - it.centerY < high * 5 }) ?: return null
        cells.forEachIndexed { index, cell ->
            cell.number = start + index
            cell.read = words.firstOrNull { word -> word.right > cell.answer.left && word.left < cell.answer.right && word.text.last() in ANSWERS }?.text?.last()
        }
        return Row(cells, centerY)
    }

    /** The numbers go up by one from cell to cell; this is the first of them. */
    private fun startOf(cells: List<Cell>, words: List<PdfWord>, above: Row?): Int? {
        // Nine short numbers and then longer ones can only be 1 to 9 and 10.
        if (cells.size >= 10 && cells.withIndex().all { (index, cell) -> cell.digits == if (index < 9) 1 else 2 }) return 1
        val votes = cells.mapIndexedNotNull { index, cell ->
            words.firstOrNull { it.left < cell.answer.left && it.right > cell.left && it.text.first().isDigit() }
                ?.text?.takeWhile(Char::isDigit)?.toIntOrNull()?.minus(index)
        }
        val start = votes.groupingBy { it }.eachCount().maxByOrNull { it.value }
        if (start != null && start.key >= 1 && start.value >= MIN_IN_ROW && start.value >= votes.size * 0.6) return start.key
        // The second line of a lesson goes on where the one right above it ended.
        val aligned = above != null && above.cells.size == cells.size && above.cells.zip(cells).all { (a, b) -> abs(a.answer.centerX - b.answer.centerX) < b.answer.height }
        if (above == null || !aligned) return null
        val next = above.cells.last().number + 1
        return next.takeIf { cells.withIndex().all { (index, cell) -> cell.digits == (next + index).toString().length } }
    }

    /** A thin letter falls apart into an upper and a lower half. */
    private fun whole(pieces: List<Piece>, high: Float): List<Piece> {
        val result = mutableListOf<Piece>()
        pieces.forEach { piece ->
            val other = result.lastOrNull()
            val shared = if (other == null) 0 else min(other.right, piece.right) - max(other.left, piece.left) + 1
            if (other != null && shared >= min(other.width, piece.width) * 0.6 && max(other.bottom, piece.bottom) - min(other.top, piece.top) < high * 1.3f) {
                result[result.lastIndex] = Piece(min(other.left, piece.left), min(other.top, piece.top), max(other.right, piece.right), max(other.bottom, piece.bottom))
            } else result += piece
        }
        return result
    }

    // endregion

    // region Letters

    /** The looks of a letter at several small shifts, because its edges are only known to a pixel. */
    private class Looks(val shifted: List<FloatArray>) {
        fun best(shape: FloatArray): FloatArray = shifted.maxBy { likeness(it, shape) }
        fun like(shape: FloatArray): Float = shifted.maxOf { likeness(it, shape) }
    }

    /** What a letter looks like on this page; its own samples are at least [usual] like it. */
    private class Shape(val mean: FloatArray, val usual: Float)

    private fun shapesOf(cells: Map<Cell, Looks>): Map<Char, Shape> = ANSWERS.mapNotNull { letter ->
        val samples = cells.filterKeys { it.read == letter }.values.toList()
        // Two that look the same are enough for a rare letter; one alone may be misread.
        val pair = samples.size == 2 && samples[0].like(samples[1].shifted.first()) >= SAME_LETTER
        if (samples.size < MIN_SAMPLES && !pair) return@mapNotNull null
        // Some were misread; the ones close to the middle of all are the letter.
        var mean = mean(samples.map { it.shifted.first() })
        val kept = if (pair) 2 else max(MIN_SAMPLES, samples.size * 2 / 3)
        repeat(4) { mean = mean(samples.sortedByDescending { it.like(mean) }.take(kept).map { it.best(mean) }) }
        letter to Shape(mean, samples.map { it.like(mean) }.sortedDescending()[kept - 1])
    }.toMap()

    private fun letterOf(cell: Cell, looks: Looks, shapes: Map<Char, Shape>): Char? {
        // Without a shape of its own a rare letter would be taken for the one it resembles most.
        if (cell.read != null && cell.read !in shapes) return cell.read
        val ranked = shapes.map { (letter, shape) -> letter to looks.like(shape.mean) }.sortedByDescending { it.second }
        val (best, first) = ranked.first()
        val (other, second) = ranked[1]
        val shape = shapes.getValue(best)
        // How far this is from the middle between the two letters, which may differ in one stroke only.
        val apart = 1f - likeness(shape.mean, shapes.getValue(other).mean)
        val clear = (first - second) / apart.coerceAtLeast(0.02f)
        return when {
            first >= max(MIN_LIKE, shape.usual - LESS_THAN_USUAL) && clear >= CLEAR -> best
            // Both ways of reading agree on a blurred letter.
            cell.read == best && first >= MIN_LIKE_READ && clear >= CLEAR_READ -> best
            else -> null
        }
    }

    private fun looks(piece: Piece, high: Float): Looks {
        val step = high / SIDE
        val shifts = (-2..2).flatMap { y -> (-2..2).map { x -> x * step to y * step } }.sortedBy { (x, y) -> abs(x) + abs(y) }
        return Looks(shifts.map { (x, y) -> looks(piece, high, x, y) })
    }

    /** The piece at a fixed size, lighter and darker print made alike. */
    private fun looks(piece: Piece, high: Float, shiftX: Float, shiftY: Float): FloatArray {
        val result = FloatArray(SIDE * SIDE)
        val scale = high / (SIDE - 4f)
        for (y in 0 until SIDE) for (x in 0 until SIDE) {
            val sx = piece.centerX + shiftX + (x - (SIDE - 1) / 2f) * scale
            val sy = piece.centerY + shiftY + (y - (SIDE - 1) / 2f) * scale
            // Ink of the neighbours does not belong to this letter.
            result[y * SIDE + x] = if (sx < piece.left - 2 || sx > piece.right + 2) 255f else valueAt(sx, sy)
        }
        val paper = result.sortedArray()[SIDE * SIDE * 3 / 4]
        for (index in result.indices) result[index] = min(result[index], paper)
        return normal(result)
    }

    private fun mean(samples: List<FloatArray>): FloatArray = normal(FloatArray(SIDE * SIDE) { index -> samples.sumOf { it[index].toDouble() }.toFloat() / samples.size })

    private fun normal(values: FloatArray): FloatArray {
        val mean = values.average().toFloat()
        val length = sqrt(values.sumOf { ((it - mean) * (it - mean)).toDouble() }).toFloat().coerceAtLeast(1e-3f)
        return FloatArray(values.size) { (values[it] - mean) / length }
    }

    private fun valueAt(x: Float, y: Float): Float {
        val sx = x.coerceIn(0f, image.width - 1.001f)
        val sy = y.coerceIn(0f, image.height - 1.001f)
        val column = sx.toInt()
        val row = sy.toInt()
        val fx = sx - column
        val fy = sy - row
        return (image.valueAt(column, row) * (1 - fx) + image.valueAt(column + 1, row) * fx) * (1 - fy) +
            (image.valueAt(column, row + 1) * (1 - fx) + image.valueAt(column + 1, row + 1) * fx) * fy
    }

    // endregion

    // region Ink

    /** Pieces that are darker than the paper or the coloured cell around them. */
    private fun pieces(): List<Piece> {
        val width = image.width
        val height = image.height
        val ink = ink()
        val seen = BooleanArray(ink.size)
        var stack = IntArray(4096)
        val result = mutableListOf<Piece>()
        for (start in ink.indices) {
            if (!ink[start] || seen[start]) continue
            var size = 0
            stack[size++] = start
            seen[start] = true
            var left = width
            var right = 0
            var top = height
            var bottom = 0
            while (size > 0) {
                val at = stack[--size]
                val x = at % width
                val y = at / width
                left = min(left, x)
                right = max(right, x)
                top = min(top, y)
                bottom = max(bottom, y)
                for (ny in max(0, y - 1)..min(height - 1, y + 1)) for (nx in max(0, x - 1)..min(width - 1, x + 1)) {
                    val next = ny * width + nx
                    if (ink[next] && !seen[next]) {
                        seen[next] = true
                        if (size == stack.size) stack = stack.copyOf(size * 2)
                        stack[size++] = next
                    }
                }
            }
            result += Piece(left, top, right, bottom)
        }
        return result
    }

    private fun ink(): BooleanArray {
        val width = image.width
        val height = image.height
        val sums = IntArray((width + 1) * (height + 1))
        for (y in 0 until height) {
            var line = 0
            for (x in 0 until width) {
                line += image.pixels[y * width + x].toInt() and 0xFF
                sums[(y + 1) * (width + 1) + x + 1] = sums[y * (width + 1) + x + 1] + line
            }
        }
        val reach = (min(width, height) * INK_WINDOW).roundToInt().coerceAtLeast(6)
        return BooleanArray(width * height) { index ->
            val x = index % width
            val y = index / width
            val x0 = max(0, x - reach)
            val x1 = min(width, x + reach + 1)
            val y0 = max(0, y - reach)
            val y1 = min(height, y + reach + 1)
            val sum = sums[y1 * (width + 1) + x1] - sums[y0 * (width + 1) + x1] - sums[y1 * (width + 1) + x0] + sums[y0 * (width + 1) + x0]
            image.valueAt(x, y) < sum.toDouble() / ((x1 - x0) * (y1 - y0)) * INK_SHARE
        }
    }

    // endregion

    private companion object {
        private fun likeness(a: FloatArray, b: FloatArray): Float {
            var sum = 0f
            for (index in a.indices) sum += a[index] * b[index]
            return sum
        }

        const val ANSWERS = "ABCDE"
        const val SIDE = 18
        const val MIN_CELLS = 8
        const val MIN_IN_ROW = 3
        const val MIN_HEIGHT = 7
        const val MIN_SAMPLES = 3
        const val CELL_GAP = 1.1f
        const val INK_WINDOW = 0.012f
        const val INK_SHARE = 0.72f
        const val MIN_LIKE = 0.8f
        const val MIN_LIKE_READ = 0.65f
        const val SAME_LETTER = 0.9f
        const val LESS_THAN_USUAL = 0.05f
        const val CLEAR = 0.2f
        const val CLEAR_READ = 0.04f

        /** A number, an answer or both, the way the recognition gives them. */
        val CELL = Regex("\\d{1,3}\\s*[.):\\-–]*\\s*[A-E]?|[A-E]")
    }
}

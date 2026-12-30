package com.okulyonetim.optikokuyucu.omr.fiducial

import com.okulyonetim.optikokuyucu.omr.geometry.ProjectiveTransform
import kotlin.math.abs

/**
 * The corners that a finger puts on a photo are off by millimetres, and the sheet stays slightly
 * crooked. The printed bubbles know better: every row of them is level and every column upright.
 * This finds the transform that makes them so.
 */
internal object SheetStraightener {

    fun straighten(found: FoundBubbles): ProjectiveTransform {
        val rows = lines(found, horizontal = true)
        val columns = lines(found, horizontal = false)
        val bubbles = found.bubbles
        val centerX = bubbles.sumOf { it.x } / bubbles.size
        val centerY = bubbles.sumOf { it.y } / bubbles.size
        val size = bubbles.maxOf { maxOf(abs(it.x - centerX), abs(it.y - centerY)) }.coerceAtLeast(1.0)
        // Coordinates around the middle of the sheet, about -1..1.
        val x = DoubleArray(bubbles.size) { (bubbles[it].x - centerX) / size }
        val y = DoubleArray(bubbles.size) { (bubbles[it].y - centerY) / size }

        var total = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)
        var limit = Double.MAX_VALUE
        repeat(ROUNDS) {
            val equations = mutableListOf<DoubleArray>()
            // Small changes: x' = x + a*y + (c*x + d*y)*x and y' = y + b*x + (c*x + d*y)*y.
            for (line in rows) line.deviations(equations, limit) { i -> doubleArrayOf(0.0, x[i], x[i] * y[i], y[i] * y[i], -y[i]) }
            for (line in columns) line.deviations(equations, limit) { i -> doubleArrayOf(y[i], 0.0, x[i] * x[i], x[i] * y[i], -x[i]) }
            val (a, b, c, d) = solve(equations) ?: return@repeat
            val step = doubleArrayOf(1.0, a, 0.0, b, 1.0, 0.0, -c, -d, 1.0)
            for (i in x.indices) {
                val w = step[6] * x[i] + step[7] * y[i] + 1.0
                val nx = (x[i] + a * y[i]) / w
                val ny = (b * x[i] + y[i]) / w
                x[i] = nx
                y[i] = ny
            }
            total = multiply(step, total)
            // Letters that were taken for bubbles stand between the lines; they are left out next time.
            val rests = rows.flatMap { it.rests(y) } + columns.flatMap { it.rests(x) }
            if (rests.isNotEmpty()) limit = maxOf(rests.map(::abs).sorted()[rests.size / 2] * 4.0, 1e-4)
        }
        val toUnit = doubleArrayOf(1.0 / size, 0.0, -centerX / size, 0.0, 1.0 / size, -centerY / size, 0.0, 0.0, 1.0)
        val back = doubleArrayOf(size, 0.0, centerX, 0.0, size, centerY, 0.0, 0.0, 1.0)
        val h = multiply(back, multiply(total, toUnit))
        return ProjectiveTransform(DoubleArray(9) { h[it] / h[8] })
    }

    private operator fun DoubleArray.component5(): Double = this[4]

    /** Bubbles that stand in one row or column of the print. */
    private class Line(val members: List<Int>) {
        fun deviations(target: MutableList<DoubleArray>, limit: Double, terms: (Int) -> DoubleArray) {
            val each = members.map(terms)
            val mean = DoubleArray(5) { term -> each.sumOf { it[term] } / each.size }
            each.forEach { values ->
                val row = DoubleArray(5) { values[it] - mean[it] }
                if (abs(row[4]) <= limit) target += row
            }
        }

        fun rests(values: DoubleArray): List<Double> {
            val mean = members.sumOf { values[it] } / members.size
            return members.map { values[it] - mean }
        }
    }

    /** Chains neighbours: the next bubble to the right (or below) at nearly the same height (or place). */
    private fun lines(found: FoundBubbles, horizontal: Boolean): List<Line> {
        val along = if (horizontal) found.radiusX else found.radiusY
        val across = if (horizontal) found.radiusY else found.radiusX
        val order = found.bubbles.indices.sortedBy { if (horizontal) found.bubbles[it].y else found.bubbles[it].x }
        fun main(i: Int) = found.bubbles[i].let { if (horizontal) it.x else it.y }
        fun side(i: Int) = found.bubbles[i].let { if (horizontal) it.y else it.x }

        val next = IntArray(found.bubbles.size) { -1 }
        val hasPrevious = BooleanArray(found.bubbles.size)
        for (position in order.indices) {
            val current = order[position]
            var best = -1
            fun consider(other: Int) {
                val distance = main(other) - main(current)
                if (distance > along * 1.6 && distance < along * MAX_NEIGHBOUR && (best < 0 || main(other) < main(best))) best = other
            }
            var k = position + 1
            while (k < order.size && side(order[k]) - side(current) < across * MAX_SLOPE_SHIFT) consider(order[k++])
            k = position - 1
            while (k >= 0 && side(current) - side(order[k]) < across * MAX_SLOPE_SHIFT) consider(order[k--])
            if (best >= 0 && !hasPrevious[best]) {
                next[current] = best
                hasPrevious[best] = true
            }
        }
        return found.bubbles.indices.filter { !hasPrevious[it] }
            .map { start -> Line(generateSequence(start) { next[it].takeIf { index -> index >= 0 } }.toList()) }
            .filter { it.members.size >= 3 }
    }

    /** Least squares for the four unknowns; each equation ends with its right-hand side. */
    private fun solve(equations: List<DoubleArray>): DoubleArray? {
        if (equations.size < 8) return null
        val m = Array(4) { DoubleArray(5) }
        equations.forEach { e -> for (r in 0 until 4) for (c in 0 until 5) m[r][c] += e[r] * e[c] }
        for (pivot in 0 until 4) {
            m[pivot][pivot] += 1e-9
            for (r in 0 until 4) if (r != pivot) {
                val share = m[r][pivot] / m[pivot][pivot]
                for (c in pivot until 5) m[r][c] -= share * m[pivot][c]
            }
        }
        return DoubleArray(4) { m[it][4] / m[it][it] }.takeIf { values -> values.all { it.isFinite() } }
    }

    private const val ROUNDS = 8
    private const val MAX_NEIGHBOUR = 6.0
    private const val MAX_SLOPE_SHIFT = 0.45
}

internal fun multiply(a: DoubleArray, b: DoubleArray): DoubleArray = DoubleArray(9) { index ->
    val row = index / 3
    val column = index % 3
    a[row * 3] * b[column] + a[row * 3 + 1] * b[3 + column] + a[row * 3 + 2] * b[6 + column]
}

internal fun inverted(m: DoubleArray): DoubleArray {
    val c0 = m[4] * m[8] - m[5] * m[7]
    val c1 = m[5] * m[6] - m[3] * m[8]
    val c2 = m[3] * m[7] - m[4] * m[6]
    val determinant = m[0] * c0 + m[1] * c1 + m[2] * c2
    require(abs(determinant) > 1e-18) { "Kağıdın köşeleri bir dörtgen oluşturmuyor." }
    return doubleArrayOf(
        c0, m[2] * m[7] - m[1] * m[8], m[1] * m[5] - m[2] * m[4],
        c1, m[0] * m[8] - m[2] * m[6], m[2] * m[3] - m[0] * m[5],
        c2, m[1] * m[6] - m[0] * m[7], m[0] * m[4] - m[1] * m[3]
    ).also { for (i in it.indices) it[i] /= determinant }
}

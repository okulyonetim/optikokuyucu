package com.okulyonetim.optikokuyucu.omr.fiducial

import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import com.okulyonetim.optikokuyucu.omr.geometry.CanonicalHomographySolver
import com.okulyonetim.optikokuyucu.omr.geometry.ImagePoint
import com.okulyonetim.optikokuyucu.omr.geometry.ImageQuadrilateral
import com.okulyonetim.optikokuyucu.omr.geometry.ProjectiveTransform
import com.okulyonetim.optikokuyucu.omr.template.TemplateSize
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** The sheet as a light area in front of a darker table. Good for a first guess, not for reading. */
object PaperEdges {

    /** Corners clockwise from the top left of the photo, or null when no light four-sided area stands out. */
    fun find(image: GrayImage): ImageQuadrilateral? {
        val factor = max(1, max(image.width, image.height) / 320)
        val small = image.shrunk(factor)
        val limit = threshold(small)
        val area = largestLightArea(small, limit) ?: return null
        val hull = hull(area)
        val corners = fourCorners(hull) ?: return null
        if (polygonArea(corners) < small.width.toDouble() * small.height * MIN_AREA) return null
        // Clockwise in the photo (y points down), beginning at the corner nearest to the top left.
        val start = corners.indices.minBy { corners[it].first + corners[it].second }
        val ordered = List(4) { corners[(start + it) % 4] }.map { ImagePoint(it.first * factor, it.second * factor) }
        return ImageQuadrilateral(ordered[0], ordered[1], ordered[2], ordered[3])
    }

    /** The sheet laid into those corners, in each way that fits its proportions. */
    internal fun guesses(image: GrayImage, space: TemplateSize, aspectRatio: Double): List<ProjectiveTransform> {
        val points = find(image)?.points ?: return emptyList()
        val across = distance(points[0], points[1]) + distance(points[3], points[2])
        val down = distance(points[0], points[3]) + distance(points[1], points[2])
        val sheet = listOf(0.0 to 0.0, space.width to 0.0, space.width to space.height, 0.0 to space.height)
        return (0 until 4).filter { turn ->
            val seen = if (turn % 2 == 0) across / down else down / across
            seen / aspectRatio in 0.72..1.39
        }.mapNotNull { turn ->
            CanonicalHomographySolver.solveFourPointTransform(sheet, List(4) { points[(it + turn) % 4] }.map { it.x to it.y })
        }
    }

    /** Splits the brightness into two groups that are as far apart as possible (Otsu). */
    private fun threshold(image: GrayImage): Int {
        val histogram = IntArray(256)
        image.pixels.forEach { histogram[it.toInt() and 0xFF] += 1 }
        val total = image.pixels.size.toDouble()
        val sum = histogram.indices.sumOf { it.toDouble() * histogram[it] }
        var count = 0.0
        var part = 0.0
        var best = 0.0
        var result = 128
        for (level in 0 until 255) {
            count += histogram[level]
            part += level.toDouble() * histogram[level]
            if (count == 0.0 || count == total) continue
            val difference = part / count - (sum - part) / (total - count)
            val value = count * (total - count) * difference * difference
            if (value > best) {
                best = value
                result = level
            }
        }
        return result
    }

    /** Left and right end of every row of the largest light area; print inside the sheet does not matter. */
    private fun largestLightArea(image: GrayImage, limit: Int): List<Pair<Double, Double>>? {
        val seen = BooleanArray(image.pixels.size)
        val queue = IntArray(image.pixels.size)
        var best = 0 to 0
        var bestCells = IntArray(0)
        for (start in image.pixels.indices) {
            if (seen[start] || (image.pixels[start].toInt() and 0xFF) <= limit) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            seen[start] = true
            while (head < tail) {
                val index = queue[head++]
                val x = index % image.width
                fun visit(next: Int) {
                    if (!seen[next] && (image.pixels[next].toInt() and 0xFF) > limit) {
                        seen[next] = true
                        queue[tail++] = next
                    }
                }
                if (x > 0) visit(index - 1)
                if (x < image.width - 1) visit(index + 1)
                if (index >= image.width) visit(index - image.width)
                if (index < image.pixels.size - image.width) visit(index + image.width)
            }
            if (tail > best.second) {
                best = start to tail
                bestCells = queue.copyOf(tail)
            }
        }
        if (bestCells.size < 200) return null
        val left = IntArray(image.height) { Int.MAX_VALUE }
        val right = IntArray(image.height) { -1 }
        bestCells.forEach { index ->
            val x = index % image.width
            val y = index / image.width
            left[y] = min(left[y], x)
            right[y] = max(right[y], x + 1)
        }
        return (0 until image.height).filter { right[it] >= 0 }.flatMap { y ->
            listOf(left[y].toDouble() to y.toDouble(), right[y].toDouble() to y.toDouble(), left[y].toDouble() to y + 1.0, right[y].toDouble() to y + 1.0)
        }
    }

    private fun cross(o: Pair<Double, Double>, a: Pair<Double, Double>, b: Pair<Double, Double>): Double =
        (a.first - o.first) * (b.second - o.second) - (a.second - o.second) * (b.first - o.first)

    private fun hull(points: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
        val sorted = points.distinct().sortedWith(compareBy({ it.first }, { it.second }))
        fun half(list: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
            val chain = mutableListOf<Pair<Double, Double>>()
            list.forEach { point ->
                while (chain.size >= 2 && cross(chain[chain.size - 2], chain.last(), point) <= 0) chain.removeAt(chain.lastIndex)
                chain += point
            }
            return chain.dropLast(1)
        }
        return half(sorted) + half(sorted.asReversed())
    }

    /** Removes the edge whose loss adds the least area until four are left, so rounded corners become sharp. */
    private fun fourCorners(hull: List<Pair<Double, Double>>): List<Pair<Double, Double>>? {
        val points = hull.toMutableList()
        while (points.size > 4) {
            var best = -1
            var bestGrowth = Double.MAX_VALUE
            var bestPoint = 0.0 to 0.0
            for (index in points.indices) {
                val a = points[(index + points.size - 1) % points.size]
                val b = points[index]
                val c = points[(index + 1) % points.size]
                val d = points[(index + 2) % points.size]
                val meeting = meeting(a, b, d, c) ?: continue
                val growth = abs(cross(b, meeting, c)) / 2
                if (growth < bestGrowth) {
                    best = index
                    bestGrowth = growth
                    bestPoint = meeting
                }
            }
            if (best < 0) return null
            val after = (best + 1) % points.size
            points[best] = bestPoint
            points.removeAt(after)
        }
        return points.takeIf { it.size == 4 }
    }

    /** Where a-b, prolonged beyond b, meets d-c prolonged beyond c. */
    private fun meeting(a: Pair<Double, Double>, b: Pair<Double, Double>, d: Pair<Double, Double>, c: Pair<Double, Double>): Pair<Double, Double>? {
        val x1 = b.first - a.first
        val y1 = b.second - a.second
        val x2 = c.first - d.first
        val y2 = c.second - d.second
        val denominator = x1 * y2 - y1 * x2
        if (abs(denominator) < 1e-9) return null
        val t = ((d.first - a.first) * y2 - (d.second - a.second) * x2) / denominator
        val s = ((d.first - a.first) * y1 - (d.second - a.second) * x1) / denominator
        if (t < 1.0 || s < 1.0) return null
        return a.first + x1 * t to a.second + y1 * t
    }

    private fun polygonArea(points: List<Pair<Double, Double>>): Double =
        abs(points.indices.sumOf { points[it].first * points[(it + 1) % points.size].second - points[(it + 1) % points.size].first * points[it].second }) / 2

    private fun distance(a: ImagePoint, b: ImagePoint): Double = hypot(a.x - b.x, a.y - b.y)

    private const val MIN_AREA = 0.12
}

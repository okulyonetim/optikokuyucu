package com.okulyonetim.optikokuyucu.omr.fiducial

import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Printed areas of a photo as plain arrays, so the search can be tested without a phone.
 * "Dark" is judged against the paper around it; a shadow over half the sheet changes nothing.
 */
internal class DarkMask(val width: Int, val height: Int, val dark: BooleanArray) {

    /** Keeps only what is at least [size] pixels thick in both directions: bars, not lines or letters. */
    fun eroded(size: Int): DarkMask {
        val before = size / 2
        val after = size - 1 - before
        val rows = BooleanArray(dark.size)
        for (y in 0 until height) {
            val base = y * width
            var run = 0
            for (x in 0 until width) {
                run = if (dark[base + x]) run + 1 else 0
                val center = x - after
                if (run >= size && center >= 0) rows[base + center] = true
            }
        }
        val result = BooleanArray(dark.size)
        val runs = IntArray(width)
        for (y in 0 until height) {
            val base = y * width
            val target = (y - after) * width
            for (x in 0 until width) {
                runs[x] = if (rows[base + x]) runs[x] + 1 else 0
                if (runs[x] >= size && target >= 0) result[target + x] = true
            }
        }
        return DarkMask(width, height, result)
    }

    /** Connected dark areas of at least [minArea] pixels. */
    fun regions(minArea: Int): List<DarkRegion> {
        val runStart = IntList()
        val runEnd = IntList()
        val runRow = IntList()
        val parent = IntList()

        fun root(index: Int): Int {
            var current = index
            while (parent[current] != current) {
                parent[current] = parent[parent[current]]
                current = parent[current]
            }
            return current
        }

        var previousFrom = 0
        var previousTo = 0
        for (y in 0 until height) {
            val base = y * width
            val from = runStart.size
            var above = previousFrom
            var x = 0
            while (x < width) {
                if (!dark[base + x]) {
                    x += 1
                    continue
                }
                val start = x
                while (x < width && dark[base + x]) x += 1
                val index = runStart.size
                runStart.add(start)
                runEnd.add(x)
                runRow.add(y)
                parent.add(index)
                // Touching corners count as connected.
                while (above < previousTo && runEnd[above] < start) above += 1
                var other = above
                while (other < previousTo && runStart[other] <= x) {
                    val a = root(index)
                    val b = root(other)
                    if (a != b) parent[max(a, b)] = min(a, b)
                    other += 1
                }
            }
            previousFrom = from
            previousTo = runStart.size
        }

        val byRoot = HashMap<Int, DarkRegion>()
        for (index in 0 until runStart.size) {
            byRoot.getOrPut(root(index)) { DarkRegion() }.add(runStart[index], runEnd[index], runRow[index])
        }
        return byRoot.values.filter { it.area >= minArea }
    }
}

/** How bright the paper is at every place of a photo: the reference for "dark". */
internal class PaperLight(private val image: GrayImage) {
    private val tile = max(8, min(image.width, image.height) / 64)
    private val columns = (image.width + tile - 1) / tile
    private val rows = (image.height + tile - 1) / tile
    private val paper = average(spread(brightLevels()))

    fun at(x: Double, y: Double): Float {
        val row = (y / tile).toInt().coerceIn(0, rows - 1)
        return paper[row * columns + (x / tile).toInt().coerceIn(0, columns - 1)]
    }

    fun darkerThan(ratio: Float): DarkMask {
        val dark = BooleanArray(image.pixels.size)
        val spans = (image.width + SPAN - 1) / SPAN
        val limits = IntArray(spans)
        for (y in 0 until image.height) {
            // The light changes slowly; one limit for a few neighbouring pixels is exact enough.
            if (y % SPAN == 0) {
                val ty = ((y + SPAN / 2f) / tile - 0.5f).coerceIn(0f, rows - 1f)
                val top = ty.toInt()
                val bottom = min(top + 1, rows - 1)
                val down = ty - top
                for (span in 0 until spans) {
                    val tx = ((span * SPAN + SPAN / 2f) / tile - 0.5f).coerceIn(0f, columns - 1f)
                    val left = tx.toInt()
                    val right = min(left + 1, columns - 1)
                    val across = tx - left
                    val upper = paper[top * columns + left] * (1f - across) + paper[top * columns + right] * across
                    val lower = paper[bottom * columns + left] * (1f - across) + paper[bottom * columns + right] * across
                    limits[span] = ((upper * (1f - down) + lower * down) * ratio).toInt()
                }
            }
            val base = y * image.width
            for (span in 0 until spans) {
                val limit = limits[span]
                val from = base + span * SPAN
                val to = min(from + SPAN, base + image.width)
                for (index in from until to) dark[index] = (image.pixels[index].toInt() and 0xFF) < limit
            }
        }
        return DarkMask(image.width, image.height, dark)
    }

    /** Level that one pixel in eight of a tile exceeds: paper, not a glint. */
    private fun brightLevels(): FloatArray {
        val histogram = IntArray(256)
        return FloatArray(columns * rows) { index ->
            histogram.fill(0)
            var count = 0
            val yEnd = min((index / columns + 1) * tile, image.height)
            val xEnd = min((index % columns + 1) * tile, image.width)
            for (y in index / columns * tile until yEnd step 2) for (x in index % columns * tile until xEnd step 2) {
                histogram[image.pixels[y * image.width + x].toInt() and 0xFF] += 1
                count += 1
            }
            var rest = count / 8
            var level = 255
            while (level > 0 && rest >= histogram[level]) {
                rest -= histogram[level]
                level -= 1
            }
            level.toFloat()
        }
    }

    /** The brightest neighbour counts, so that a tile inside a solid bar still knows its paper. */
    private fun spread(values: FloatArray): FloatArray = FloatArray(values.size) { index ->
        var value = 0f
        neighbours(index, PAPER_REACH) { value = max(value, values[it]) }
        value
    }

    private fun average(values: FloatArray): FloatArray = FloatArray(values.size) { index ->
        var sum = 0f
        var count = 0
        neighbours(index, 1) {
            sum += values[it]
            count += 1
        }
        sum / count
    }

    private inline fun neighbours(index: Int, reach: Int, visit: (Int) -> Unit) {
        val row = index / columns
        val column = index % columns
        for (r in max(0, row - reach)..min(rows - 1, row + reach)) {
            for (c in max(0, column - reach)..min(columns - 1, column + reach)) visit(r * columns + c)
        }
    }

    private companion object {
        const val SPAN = 4
        const val PAPER_REACH = 3
    }
}

/** One connected dark area; coordinates are pixel centres. */
internal class DarkRegion {
    private val runs = IntList(capacity = 48)
    private var sumX = 0.0
    private var sumY = 0.0
    private var sumXX = 0.0
    private var sumYY = 0.0
    private var sumXY = 0.0

    var area = 0
        private set

    fun add(start: Int, end: Int, row: Int) {
        runs.add(start)
        runs.add(end)
        runs.add(row)
        val count = end - start
        val mean = (start + end) / 2.0
        val y = row + 0.5
        area += count
        sumX += mean * count
        sumY += y * count
        // Exact for unit pixels: spread of the pixels in the run plus that of one pixel.
        sumXX += mean * mean * count + count.toDouble() * count * count / 12.0
        sumYY += (y * y + 1.0 / 12.0) * count
        sumXY += mean * y * count
    }

    val centerX: Double get() = sumX / area
    val centerY: Double get() = sumY / area

    /** Length, thickness and direction of the rectangle with the same spread as this area. */
    fun shape(): RegionShape {
        val xx = sumXX / area - centerX * centerX
        val yy = sumYY / area - centerY * centerY
        val xy = sumXY / area - centerX * centerY
        val middle = (xx + yy) / 2.0
        val difference = sqrt((xx - yy) * (xx - yy) / 4.0 + xy * xy)
        val angle = kotlin.math.atan2(2.0 * xy, xx - yy) / 2.0
        return RegionShape(
            length = sqrt(12.0 * (middle + difference)),
            thickness = sqrt(12.0 * max(0.0, middle - difference)),
            axisX = kotlin.math.cos(angle),
            axisY = kotlin.math.sin(angle)
        )
    }

    /** The outermost point in the given direction, on the edge of its pixel. */
    fun extreme(directionX: Double, directionY: Double): Pair<Double, Double> {
        var best = Double.NEGATIVE_INFINITY
        var bestX = 0.0
        var bestY = 0.0
        var index = 0
        while (index < runs.size) {
            val x = (if (directionX >= 0.0) runs[index + 1] else runs[index]).toDouble()
            val y = (if (directionY >= 0.0) runs[index + 2] + 1 else runs[index + 2]).toDouble()
            val value = x * directionX + y * directionY
            if (value > best) {
                best = value
                bestX = x
                bestY = y
            }
            index += 3
        }
        return bestX to bestY
    }
}

internal class RegionShape(val length: Double, val thickness: Double, val axisX: Double, val axisY: Double)

/** Growing int array; boxing hundreds of thousands of runs per camera frame would stall the reader. */
internal class IntList(capacity: Int = 1024) {
    private var values = IntArray(capacity)
    var size = 0
        private set

    fun add(value: Int) {
        if (size == values.size) values = values.copyOf(size * 2)
        values[size++] = value
    }

    operator fun get(index: Int): Int = values[index]
    operator fun set(index: Int, value: Int) {
        values[index] = value
    }
}

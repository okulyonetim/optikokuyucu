package com.okulyonetim.optikokuyucu.omr.fiducial

import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** One printed ring; [score] is the share by which its line is darker than the paper around it. */
internal class FoundBubble(val x: Double, val y: Double, val score: Double, val paper: Double = 0.0)

/** All rings of the size that the sheet uses for its answers. */
internal class FoundBubbles(val radiusX: Double, val radiusY: Double, val bubbles: List<FoundBubble>)

/**
 * Finds the empty answer bubbles of an unknown form in a straightened photo.
 *
 * Nothing is known beforehand, not even the size of the bubbles. Every size is tried on a small copy;
 * the one that many places on the sheet agree on is the bubble. A bubble is a thin dark line all the
 * way round with paper on both sides, which separates it from letters, frames and filled bars.
 */
internal class BubbleFinder(private val image: GrayImage) {

    fun find(): FoundBubbles? {
        val factor = max(1, (min(image.width, image.height) / COARSE_SHORT_SIDE.toDouble()).roundToInt())
        val small = image.shrunk(factor)
        val best = SIZES.flatMap { radius -> ASPECTS.map { Ring(radius * it, radius) } }
            .map { ring -> ring to peaks(small, ring, stride = 2).take(BEST_COUNT) }
            .filter { it.second.size >= MIN_BUBBLES }
            .sortedByDescending { (_, places) -> places.sumOf { it.score } }
            .take(FINALISTS)
            // The gaps between four bubbles look round on the small copy; the full picture tells.
            .mapNotNull { (ring, places) ->
                val sample = places.map { FoundBubble(it.x * factor, it.y * factor, it.score) }
                fitted(Ring(ring.radiusX * factor, ring.radiusY * factor), sample)?.let { it to quality(it, sample) }
            }
            .maxByOrNull { it.second } ?: return null
        val ring = best.first
        return find(ring.radiusX, ring.radiusY)
    }

    /** The same with a known bubble size. */
    fun find(radiusX: Double, radiusY: Double): FoundBubbles? {
        val ring = Ring(radiusX, radiusY)
        val light = PaperLight(image)
        val all = peaks(image, Ring(radiusX, radiusY, closed = LOOSE), stride = 2)
            .mapNotNull { refined(ring, it.x, it.y, reach = 2) }
            // Letters in a filled heading are rings on a dark ground.
            .filter { it.paper >= light.at(it.x, it.y) * LIGHT_GROUND }
        val typical = all.map { it.score }.sortedDescending().take(BEST_COUNT).let { it.getOrNull(it.size / 2) } ?: return null
        val kept = withoutOverlaps(all.filter { it.score >= max(MIN_SCORE, typical * 0.35) }, ring)
        return FoundBubbles(ring.radiusX, ring.radiusY, kept).takeIf { kept.size >= MIN_BUBBLES }
    }

    /**
     * The size of the rings at [places], when they are about [radius] wide. Measured between the pixels:
     * a bubble ten pixels wide would otherwise be known to a tenth only.
     */
    fun sizeAt(radius: Double, places: List<SheetBubble>): Pair<Double, Double> {
        val spread = max(1, places.size / SIZE_COUNT)
        val some = places.filterIndexed { index, _ -> index % spread == 0 }
        var bestX = radius
        var bestY = radius
        for (share in doubleArrayOf(0.08, 0.04, 0.02, 0.01)) {
            val (x, y) = STEPS.maxBy { (x, y) ->
                val ring = FineRing(bestX * (1 + x * share), bestY * (1 + y * share))
                some.sumOf { place -> (-2..2).maxOf { dy -> (-2..2).maxOf { dx -> ring.score(image, place.x + dx, place.y + dy) } } }
            }
            bestX *= 1 + x * share
            bestY *= 1 + y * share
        }
        return bestX to bestY
    }

    /**
     * How clearly a ring is printed here; 0 where there is none. At least half of the line has to be there,
     * or all of it when [whole] is set. A ring on a grey column counts by its white inside.
     */
    fun strengthAt(radius: Double, x: Double, y: Double, whole: Boolean): Double {
        val ring = Ring(radius, radius, closed = if (whole) WHOLE else LOOSE, shaded = true)
        return (-2..2).maxOf { dy -> (-2..2).maxOf { dx -> ring.score(image, x + dx, y + dy) } }
    }

    /** The same for a field of places from [left] and [top]; a whole ring counts twice. */
    fun ringsAt(radius: Double, left: Int, top: Int, columns: Int, rows: Int): FloatArray {
        val loose = Ring(radius, radius, closed = LOOSE, shaded = true)
        val whole = Ring(radius, radius, closed = WHOLE, shaded = true)
        return FloatArray(columns * rows) { index ->
            val x = left + index % columns + 0.5
            val y = top + index / columns + 0.5
            val any = loose.score(image, x, y)
            if (any <= 0.0) 0f else (any + whole.score(image, x, y)).toFloat()
        }
    }

    /** Sum over the places that show the line all the way round. */
    private fun quality(ring: Ring, places: List<FoundBubble>, reach: Int = 2): Double {
        val whole = Ring(ring.radiusX, ring.radiusY, closed = WHOLE)
        return places.sumOf { refined(whole, it.x, it.y, reach)?.score ?: 0.0 }
    }

    /** Settles the size on the full picture, in steps far smaller than the first search used. */
    private fun fitted(start: Ring, sample: List<FoundBubble>): Ring? {
        // The clearest places alone may be letters; every few of them stand for the whole sheet.
        val spread = max(1, sample.size / FIT_COUNT)
        val some = sample.filterIndexed { index, _ -> index % spread == 0 }
        var best = start
        for (share in doubleArrayOf(0.08, 0.04, 0.02)) {
            val center = best
            // Sizes that fall on the same pixels are equally good; then the one nearest to the last stays.
            best = STEPS.map { (x, y) -> Ring(center.radiusX * (1 + x * share), center.radiusY * (1 + y * share)) }
                .maxByOrNull { ring ->
                    // A slightly wrong size still meets most of a line, only the right one meets all of it.
                    some.sumOf { refined(ring, it.x, it.y, reach = 3)?.score ?: 0.0 } + quality(ring, some, reach = 3)
                } ?: return null
        }
        return best
    }

    private fun refined(ring: Ring, x: Double, y: Double, reach: Int): FoundBubble? {
        val side = 2 * reach + 1
        val scores = DoubleArray(side * side)
        for (row in 0 until side) for (column in 0 until side) {
            scores[row * side + column] = ring.score(image, x + column - reach, y + row - reach)
        }
        val best = scores.indices.maxBy { scores[it] }
        if (scores[best] <= 0.0) return null
        val row = best / side
        val column = best % side
        val fineX = if (column in 1 until side - 1) peak(scores[best - 1], scores[best], scores[best + 1]) else 0.0
        val fineY = if (row in 1 until side - 1) peak(scores[best - side], scores[best], scores[best + side]) else 0.0
        return FoundBubble(
            x = x + column - reach + fineX,
            y = y + row - reach + fineY,
            score = scores[best],
            paper = ring.paper(image, x + column - reach, y + row - reach)
        )
    }

    private fun peak(before: Double, middle: Double, after: Double): Double {
        val bend = before - 2.0 * middle + after
        return if (abs(bend) < 1e-9) 0.0 else ((before - after) / (2.0 * bend)).coerceIn(-0.5, 0.5)
    }

    /** Places where [ring] fits better than anywhere within its own size, best first. */
    private fun peaks(source: GrayImage, ring: Ring, stride: Int): List<FoundBubble> {
        val marginX = (ring.radiusX * OUTSIDE).toInt() + 1
        val marginY = (ring.radiusY * OUTSIDE).toInt() + 1
        val columns = (source.width - 2 * marginX) / stride
        val rows = (source.height - 2 * marginY) / stride
        if (columns < 1 || rows < 1) return emptyList()
        val scores = FloatArray(columns * rows)
        val offsets = ring.offsets(source.width)
        for (row in 0 until rows) {
            val base = (marginY + row * stride) * source.width + marginX
            for (column in 0 until columns) scores[row * columns + column] = ring.score(source.pixels, base + column * stride, offsets).toFloat()
        }
        val reachX = max(1, (ring.radiusX * 1.2 / stride).toInt())
        val reachY = max(1, (ring.radiusY * 1.2 / stride).toInt())
        val found = mutableListOf<FoundBubble>()
        for (row in 0 until rows) for (column in 0 until columns) {
            val index = row * columns + column
            val score = scores[index]
            if (score < MIN_SCORE) continue
            var highest = true
            search@ for (r in max(0, row - reachY)..min(rows - 1, row + reachY)) {
                for (c in max(0, column - reachX)..min(columns - 1, column + reachX)) {
                    val other = r * columns + c
                    if (scores[other] > score || (scores[other] == score && other < index)) {
                        highest = false
                        break@search
                    }
                }
            }
            if (highest) found += FoundBubble(marginX + column * stride + 0.5, marginY + row * stride + 0.5, score.toDouble())
        }
        return found.sortedByDescending { it.score }
    }

    private fun withoutOverlaps(bubbles: List<FoundBubble>, ring: Ring): List<FoundBubble> {
        val kept = mutableListOf<FoundBubble>()
        val byRow = HashMap<Int, MutableList<FoundBubble>>()
        val band = ring.radiusY * 2
        bubbles.sortedByDescending { it.score }.forEach { bubble ->
            val row = (bubble.y / band).toInt()
            val near = (row - 1..row + 1).flatMap { byRow[it].orEmpty() }
            if (near.none { abs(it.x - bubble.x) < ring.radiusX * 1.5 && abs(it.y - bubble.y) < ring.radiusY * 1.5 }) {
                kept += bubble
                byRow.getOrPut(row) { mutableListOf() } += bubble
            }
        }
        return kept
    }

    /** [closed] is the share of the line that has to be there; [shaded] accepts a ground as dark as the line. */
    private class Ring(val radiusX: Double, val radiusY: Double, private val closed: Double = CLOSED, private val shaded: Boolean = false) {
        /** Pixel offsets in one array: first the line, then the paper outside, then the paper inside. */
        fun offsets(width: Int): IntArray = IntArray(LINE_SAMPLES + OUTER_SAMPLES + INNER_SAMPLES) { index ->
            val (share, turn) = when {
                index < LINE_SAMPLES -> 1.0 to index.toDouble() / LINE_SAMPLES
                index < LINE_SAMPLES + OUTER_SAMPLES -> OUTSIDE to (index - LINE_SAMPLES + 0.5) / OUTER_SAMPLES
                else -> INSIDE to (index - LINE_SAMPLES - OUTER_SAMPLES + 0.25) / INNER_SAMPLES
            }
            val x = (share * radiusX * cos(2 * PI * turn)).roundToInt()
            val y = (share * radiusY * sin(2 * PI * turn)).roundToInt()
            y * width + x
        }

        private var cachedWidth = 0
        private var cached = IntArray(0)

        fun score(image: GrayImage, x: Double, y: Double): Double {
            val column = x.toInt()
            val row = y.toInt()
            val marginX = (radiusX * OUTSIDE).toInt() + 1
            val marginY = (radiusY * OUTSIDE).toInt() + 1
            if (column < marginX || row < marginY || column >= image.width - marginX || row >= image.height - marginY) return 0.0
            if (cachedWidth != image.width) {
                cachedWidth = image.width
                cached = offsets(image.width)
            }
            return score(image.pixels, row * image.width + column, cached)
        }

        /** Mean brightness just outside; only for places that have a score. */
        fun paper(image: GrayImage, x: Double, y: Double): Double {
            val center = y.toInt() * image.width + x.toInt()
            return (LINE_SAMPLES until LINE_SAMPLES + OUTER_SAMPLES).sumOf { image.pixels[center + cached[it]].toInt() and 0xFF }.toDouble() / OUTER_SAMPLES
        }

        fun score(pixels: ByteArray, center: Int, offsets: IntArray): Double {
            var line = 0
            for (index in 0 until LINE_SAMPLES) line += pixels[center + offsets[index]].toInt() and 0xFF
            var outer = 0
            for (index in LINE_SAMPLES until LINE_SAMPLES + OUTER_SAMPLES) outer += pixels[center + offsets[index]].toInt() and 0xFF
            // Most places fail here already: no line darker than what surrounds it.
            val outerMean = outer.toDouble() / OUTER_SAMPLES
            val lineMean = line.toDouble() / LINE_SAMPLES
            if (!shaded && outerMean - lineMean < outerMean * MIN_SCORE || outerMean < 25.0) return 0.0
            var inner = 0
            for (index in LINE_SAMPLES + OUTER_SAMPLES until offsets.size) inner += pixels[center + offsets[index]].toInt() and 0xFF
            val innerMean = inner.toDouble() / INNER_SAMPLES
            val paper = if (shaded && outerMean < innerMean) innerMean else min(outerMean, innerMean)
            if (paper - lineMean < outerMean * MIN_SCORE) return 0.0
            // A frame or a letter is dark on some sides only. The lightest quarter of the line decides.
            var dark = 0
            val limit = paper - (paper - lineMean) * 0.35
            for (index in 0 until LINE_SAMPLES) if ((pixels[center + offsets[index]].toInt() and 0xFF) < limit) dark += 1
            if (dark < LINE_SAMPLES * closed) return 0.0
            return (paper - lineMean) / outerMean
        }
    }

    /** A ring sampled between the pixels; the score is how much darker the line is than the paper on its lighter parts. */
    private class FineRing(radiusX: Double, radiusY: Double) {
        private val line = points(radiusX, radiusY, 1.0, LINE_SAMPLES)
        private val outer = points(radiusX, radiusY, OUTSIDE, OUTER_SAMPLES)
        private val inner = points(radiusX, radiusY, INSIDE, INNER_SAMPLES)
        private val values = DoubleArray(LINE_SAMPLES)

        private fun points(radiusX: Double, radiusY: Double, share: Double, count: Int) = DoubleArray(count * 2) { index ->
            val turn = 2 * PI * (index / 2 + if (share == 1.0) 0.0 else 0.5) / count
            if (index % 2 == 0) share * radiusX * cos(turn) else share * radiusY * sin(turn)
        }

        fun score(image: GrayImage, x: Double, y: Double): Double {
            for (index in values.indices) values[index] = value(image, x + line[index * 2], y + line[index * 2 + 1])
            val lineMean = values.average()
            val paper = min(mean(image, outer, x, y), mean(image, inner, x, y))
            if (paper - lineMean < paper * MIN_SCORE) return 0.0
            val limit = paper - (paper - lineMean) * 0.35
            val closed = values.count { it < limit }.toDouble() / LINE_SAMPLES
            return if (closed < CLOSED) 0.0 else (paper - lineMean) / paper * closed
        }

        private fun mean(image: GrayImage, points: DoubleArray, x: Double, y: Double): Double {
            var sum = 0.0
            for (index in points.indices step 2) sum += value(image, x + points[index], y + points[index + 1])
            return sum / (points.size / 2)
        }

        private fun value(image: GrayImage, x: Double, y: Double): Double {
            val sx = (x - 0.5).coerceIn(0.0, image.width - 1.001)
            val sy = (y - 0.5).coerceIn(0.0, image.height - 1.001)
            val column = sx.toInt()
            val row = sy.toInt()
            val fx = sx - column
            val fy = sy - row
            val at = row * image.width + column
            fun pixel(index: Int) = (image.pixels[index].toInt() and 0xFF).toDouble()
            return (pixel(at) * (1 - fx) + pixel(at + 1) * fx) * (1 - fy) + (pixel(at + image.width) * (1 - fx) + pixel(at + image.width + 1) * fx) * fy
        }
    }

    private companion object {
        const val COARSE_SHORT_SIDE = 640
        const val MIN_BUBBLES = 8
        const val BEST_COUNT = 400
        const val MIN_SCORE = 0.03
        const val LINE_SAMPLES = 16
        const val OUTER_SAMPLES = 8
        const val INNER_SAMPLES = 8
        const val OUTSIDE = 1.3
        const val INSIDE = 0.76
        const val CLOSED = 0.68
        const val WHOLE = 0.93
        const val FINALISTS = 14
        const val FIT_COUNT = 80
        const val SIZE_COUNT = 18
        const val LOOSE = 0.5
        const val LIGHT_GROUND = 0.72

        /** Radii on the small copy: from a crowded A4 sheet to a slip with a few large bubbles. */
        val SIZES: List<Double> = generateSequence(3.0) { it * 1.12 }.takeWhile { it < 20.0 }.toList()

        /** Steps to a neighbouring size, the smallest first. */
        val STEPS = (-2..2).flatMap { x -> (-2..2).map { y -> x to y } }.sortedBy { (x, y) -> abs(x) + abs(y) }

        /** Many readers use lying ovals. */
        val ASPECTS = listOf(1.0, 1.25, 1.55)
    }
}

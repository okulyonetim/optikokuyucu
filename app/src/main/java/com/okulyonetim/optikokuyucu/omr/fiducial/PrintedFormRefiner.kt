package com.okulyonetim.optikokuyucu.omr.fiducial

import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import com.okulyonetim.optikokuyucu.omr.geometry.CanonicalHomographySolver
import com.okulyonetim.optikokuyucu.omr.geometry.CanonicalRegistration
import com.okulyonetim.optikokuyucu.omr.geometry.ImagePoint
import com.okulyonetim.optikokuyucu.omr.geometry.PointCorrespondence
import com.okulyonetim.optikokuyucu.omr.geometry.ProjectiveTransform
import com.okulyonetim.optikokuyucu.omr.template.TemplatePoint
import com.okulyonetim.optikokuyucu.omr.template.TemplateSize
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Settles the last few pixels. Header bars locate a sheet to about half a bubble; the printed circles
 * themselves are spread over the whole sheet and show where each part of it really is.
 */
internal class PrintedFormRefiner(
    private val patches: List<List<TemplatePoint>>,
    private val bubbleRadius: Double,
    /** Distance between two neighbouring bubbles. */
    gap: Double,
    private val space: TemplateSize
) {
    constructor(form: PrintedForm) : this(form.bubblePatches, form.bubbleRadius, form.step, form.space)

    // Less than half the distance to the next bubble, or the search would lock onto that one.
    private val passes = listOf(Pass(reach = 6, step = gap / 13.0), Pass(reach = 4, step = gap / 26.0))

    fun refine(
        image: GrayImage,
        start: CanonicalRegistration,
        marks: List<PointCorrespondence>
    ): CanonicalRegistration? {
        var current = start
        for (pass in passes) {
            val transform = current.templateToImage
            val seenPatches = patches.mapNotNull { patch ->
                offsetOf(image, transform, patch, pass)?.let { (dx, dy) ->
                    val center = TemplatePoint(patch.sumOf { it.x } / patch.size, patch.sumOf { it.y } / patch.size)
                    val seen = transform.map(center.x + dx, center.y + dy) ?: return@let null
                    PointCorrespondence(ImagePoint(seen.first, seen.second), center)
                }
            }
            if (seenPatches.size < patches.size * MIN_PATCH_SHARE) return null
            current = fitWithoutOutliers(marks, seenPatches) ?: return null
        }
        return current
    }

    /** A patch under a thumb or full of scribbles must not bend the rest. */
    private fun fitWithoutOutliers(
        marks: List<PointCorrespondence>,
        seen: List<PointCorrespondence>
    ): CanonicalRegistration? {
        val first = CanonicalHomographySolver.solveLeastSquares(marks + seen, space) ?: return null
        val limit = maxOf(bubbleRadius * 0.35, median(seen.map { first.errorOf(it) }) * 3.0)
        val kept = seen.filter { first.errorOf(it) <= limit }
        if (kept.size < patches.size * MIN_PATCH_SHARE) return null
        return CanonicalHomographySolver.solveLeastSquares(marks.filter { first.errorOf(it) <= limit } + kept, space)
    }

    private fun CanonicalRegistration.errorOf(point: PointCorrespondence): Double =
        imageToTemplate.mapImage(point.image)?.let { hypot(it.x - point.template.x, it.y - point.template.y) }
            ?: Double.MAX_VALUE

    private fun median(values: List<Double>): Double = values.sorted()[values.size / 2]

    /** How far, in canonical units, the circles of [patch] lie from where [transform] expects them. */
    private fun offsetOf(
        image: GrayImage,
        transform: ProjectiveTransform,
        patch: List<TemplatePoint>,
        pass: Pass
    ): Pair<Double, Double>? {
        val centers = DoubleArray(patch.size * 2)
        patch.forEachIndexed { index, point ->
            val mapped = transform.map(point.x, point.y) ?: return null
            centers[index * 2] = mapped.first
            centers[index * 2 + 1] = mapped.second
        }
        // Within one patch the perspective is as good as linear.
        val middle = patch[patch.size / 2]
        val origin = transform.map(middle.x, middle.y) ?: return null
        val right = transform.map(middle.x + 1.0, middle.y) ?: return null
        val down = transform.map(middle.x, middle.y + 1.0) ?: return null
        val rightX = right.first - origin.first
        val rightY = right.second - origin.second
        val downX = down.first - origin.first
        val downY = down.second - origin.second

        val offsets = DoubleArray(SAMPLES.size * 2)
        SAMPLES.forEachIndexed { index, sample ->
            val x = sample.x * bubbleRadius
            val y = sample.y * bubbleRadius
            offsets[index * 2] = rightX * x + downX * y
            offsets[index * 2 + 1] = rightY * x + downY * y
        }

        val side = 2 * pass.reach + 1
        val scores = DoubleArray(side * side)
        for (row in 0 until side) for (column in 0 until side) {
            val dx = (column - pass.reach) * pass.step
            val dy = (row - pass.reach) * pass.step
            scores[row * side + column] =
                outlineScore(image, centers, offsets, rightX * dx + downX * dy, rightY * dx + downY * dy) ?: return null
        }
        val best = scores.indices.maxByOrNull { scores[it] } ?: return null
        val row = best / side
        val column = best % side
        // A best value at the rim means the circles are somewhere else.
        if (row == 0 || column == 0 || row == side - 1 || column == side - 1) return null
        if (scores[best] < MIN_OUTLINE_CONTRAST) return null
        val fineX = peak(scores[best - 1], scores[best], scores[best + 1])
        val fineY = peak(scores[best - side], scores[best], scores[best + side])
        return (column - pass.reach + fineX) * pass.step to (row - pass.reach + fineY) * pass.step
    }

    /** Top of the parabola through three neighbouring scores, relative to the middle one. */
    private fun peak(before: Double, middle: Double, after: Double): Double {
        val bend = before - 2.0 * middle + after
        return if (abs(bend) < 1e-9) 0.0 else ((before - after) / (2.0 * bend)).coerceIn(-0.5, 0.5)
    }

    /** Mean share by which the circle lines are darker than the paper just outside them. */
    private fun outlineScore(
        image: GrayImage,
        centers: DoubleArray,
        offsets: DoubleArray,
        shiftX: Double,
        shiftY: Double
    ): Double? {
        var total = 0.0
        var counted = 0
        for (bubble in 0 until centers.size / 2) {
            var line = 0
            var paper = 0
            var inside = true
            for (sample in 0 until OUTLINE_SAMPLES + PAPER_SAMPLES) {
                val x = (centers[bubble * 2] + offsets[sample * 2] + shiftX).toInt()
                val y = (centers[bubble * 2 + 1] + offsets[sample * 2 + 1] + shiftY).toInt()
                if (x < 0 || y < 0 || x >= image.width || y >= image.height) {
                    inside = false
                    break
                }
                val value = image.pixels[y * image.width + x].toInt() and 0xFF
                if (sample < OUTLINE_SAMPLES) line += value else paper += value
            }
            if (!inside) continue
            val paperMean = paper.toDouble() / PAPER_SAMPLES
            val contrast = (paperMean - line.toDouble() / OUTLINE_SAMPLES) / paperMean.coerceAtLeast(20.0)
            // A pencilled bubble is much darker than any outline; it counts, but not more than the others.
            total += contrast.coerceIn(-MAX_OUTLINE_CONTRAST, MAX_OUTLINE_CONTRAST)
            counted += 1
        }
        return if (counted * 2 < centers.size / 2) null else total / counted
    }

    /** [reach] steps to each side, [step] canonical units each. */
    private class Pass(val reach: Int, val step: Double)

    private companion object {
        const val MIN_PATCH_SHARE = 0.6
        const val MIN_OUTLINE_CONTRAST = 0.025
        const val MAX_OUTLINE_CONTRAST = 0.25
        const val OUTLINE_SAMPLES = 16
        const val PAPER_SAMPLES = 8

        /** In bubble radii: first on the printed line, then on the paper around it. */
        val SAMPLES: List<TemplatePoint> =
            List(OUTLINE_SAMPLES) { onCircle(1.0, it.toDouble() / OUTLINE_SAMPLES) } +
                List(PAPER_SAMPLES) { onCircle(1.32, (it + 0.5) / PAPER_SAMPLES) }

        fun onCircle(radius: Double, turn: Double) = TemplatePoint(radius * cos(2 * PI * turn), radius * sin(2 * PI * turn))
    }
}

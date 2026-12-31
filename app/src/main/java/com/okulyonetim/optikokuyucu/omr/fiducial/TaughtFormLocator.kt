package com.okulyonetim.optikokuyucu.omr.fiducial

import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import com.okulyonetim.optikokuyucu.omr.geometry.CanonicalHomographySolver
import com.okulyonetim.optikokuyucu.omr.geometry.CanonicalRegistration
import com.okulyonetim.optikokuyucu.omr.geometry.ImagePoint
import com.okulyonetim.optikokuyucu.omr.geometry.PointCorrespondence
import com.okulyonetim.optikokuyucu.omr.geometry.ProjectiveTransform
import com.okulyonetim.optikokuyucu.omr.template.TemplatePoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Finds a [TaughtForm] in a photo, in any rotation.
 *
 * 1. Two solid shapes far apart on the sheet, seen again in the photo at a fitting distance, give a
 *    first guess; the other shapes vote for the right one. A sheet without such shapes is guessed from
 *    the edges of the paper.
 * 2. [Landmarks] say which guess is right and settle it to about a millimetre. Another form does not
 *    get past this step.
 * 3. [PrintedFormRefiner] aligns the printed bubbles themselves.
 */
internal class TaughtFormLocator(private val form: TaughtForm) {
    private val landmarks = Landmarks.of(form)
    private val patches = bubblePatches(form)
    private val refiner = PrintedFormRefiner(patches, TaughtForm.BUBBLE_RADIUS, bubbleGap(form), form.space)
    private val weights = form.solids.map { mark -> 1.0 / sqrt(form.solids.count { looksLike(mark, it) }.toDouble()) }
    private val pairs = anchorPairs()

    /** Marks along the edge look alike; each may only be taken for itself. */
    private val solidReach = form.solids.minOfOrNull { mark ->
        form.solids.filter { it !== mark && it.coloured == mark.coloured && looksLike(mark, it) }.minOfOrNull { hypot(it.x - mark.x, it.y - mark.y) } ?: CLOSE_REACH * 3
    }?.let { min(CLOSE_REACH, it * 0.4) } ?: CLOSE_REACH

    /** Whether the sheet has enough print of its own to be found again. */
    val isFindable: Boolean get() = landmarks.count >= MIN_LANDMARKS

    private val paperWidth = form.space.width * form.bubbleShape
    private val paperHeight = form.space.height

    @Synchronized
    fun locate(image: GrayImage): CanonicalRegistration? {
        try {
            val seen = SolidMarks.of(PaperLight(image), image.width, image.height)
            val field = Field(seen, min(image.width, image.height) / 24.0)
            // While the camera is held over a sheet, it lies nearly where it lay in the frame before.
            previous?.takeIf { it.first == image.width to image.height }
                ?.let { (_, transform) -> landmarks.fit(image, transform, WIDE_REACH) }
                ?.takeIf { it.share > SURE_SHARE }
                ?.let { finish(image, field, it) }
                ?.let { return remember(image, it) }
            val edges = lazy { PaperEdges.guesses(image, form.space, paperWidth / paperHeight) }
            return remember(image, bestOf(image, field, shapeGuesses(image, seen, field)) ?: bestOf(image, field, edges.value))
        } finally {
            landmarks.forgetPhoto()
        }
    }

    private var previous: Pair<Pair<Int, Int>, ProjectiveTransform>? = null

    private fun remember(image: GrayImage, found: CanonicalRegistration?): CanonicalRegistration? {
        previous = found?.let { (image.width to image.height) to it.templateToImage }
        return found
    }

    private fun bestOf(image: GrayImage, field: Field, guesses: List<ProjectiveTransform>): CanonicalRegistration? {
        var best: LandmarkFit? = null
        for (guess in guesses) {
            val fit = landmarks.fit(image, guess, WIDE_REACH) ?: continue
            if (fit.share > (best?.share ?: 0.0)) best = fit
            if (fit.share > SURE_SHARE) break
        }
        return best?.takeIf { it.share >= MIN_ROUGH_SHARE }?.let { finish(image, field, it) }
    }

    private fun finish(image: GrayImage, field: Field, fit: LandmarkFit): CanonicalRegistration? {
        val rough = fit.registration.templateToImage
        val close = landmarks.fit(image, rough, CLOSE_REACH, solidMatches(rough, field))?.takeIf { it.share >= MIN_SHARE } ?: return null
        val found = refiner.refine(image, close.registration, emptyList()) ?: return null
        // Rows of bubbles look alike. Print of its own shows whether they were taken for their neighbours.
        return found.takeIf { (landmarks.fit(image, it.templateToImage, SURE_REACH)?.share ?: 0.0) >= MIN_SHARE }
    }

    /** Solid shapes where [transform] expects them; on a sheet with little text they steady the fit. */
    private fun solidMatches(transform: ProjectiveTransform, field: Field): List<PointCorrespondence> {
        val onPaper = fromPaper(transform)
        return form.solids.mapNotNull { mark ->
            val scale = scaleAt(onPaper, mark) ?: return@mapNotNull null
            partner(onPaper, field, mark, scale, solidReach)
                ?.let { PointCorrespondence(ImagePoint(it.x, it.y), TemplatePoint(mark.x / form.bubbleShape, mark.y)) }
        }
    }

    /** Shapes are compared in the proportions of the paper, everything else in the space of the form. */
    private fun toPaper(transform: ProjectiveTransform): ProjectiveTransform =
        ProjectiveTransform(transform.coefficients().let { h -> DoubleArray(9) { if (it % 3 == 0) h[it] * form.bubbleShape else h[it] } })

    private fun fromPaper(transform: ProjectiveTransform): ProjectiveTransform =
        ProjectiveTransform(transform.coefficients().let { h -> DoubleArray(9) { if (it % 3 == 0) h[it] / form.bubbleShape else h[it] } })

    // region First guess from solid shapes

    private class Guess(val transform: ProjectiveTransform, val votes: Double)

    private fun looksLike(a: SolidMark, b: SolidMark): Boolean = (SolidMarks.difference(a, b, 1.0) ?: 9.0) < 0.3

    /** Pairs of shapes far apart, the unmistakable ones first. */
    private fun anchorPairs(): List<Pair<SolidMark, SolidMark>> {
        val diagonal = hypot(paperWidth, paperHeight)
        val order = form.solids.indices.sortedByDescending { weights[it] * sqrt(form.solids[it].length * form.solids[it].thickness) }
        // Rare shapes and, for a sheet with timing marks only, marks from all along the column.
        val chosen = order.take(12).map { form.solids[it] }.toMutableList()
        val rest = order.drop(12).map { form.solids[it] }.sortedBy { it.y }
        for (index in 0 until min(8, rest.size)) chosen += rest[index * max(1, rest.size - 1) / 7.coerceAtLeast(1) % rest.size]
        return chosen.flatMap { a -> chosen.map { b -> a to b } }
            .filter { (a, b) -> a !== b && hypot(a.x - b.x, a.y - b.y) > diagonal * 0.3 }
            .sortedByDescending { (a, b) -> weightOf(a) * weightOf(b) * hypot(a.x - b.x, a.y - b.y) }
            .take(MAX_PAIRS)
    }

    private fun weightOf(mark: SolidMark): Double = weights[form.solids.indexOf(mark)]

    private fun shapeGuesses(image: GrayImage, seen: List<SolidMark>, field: Field): List<ProjectiveTransform> {
        if (form.solids.size < MIN_SOLIDS || seen.size < MIN_SOLIDS) return emptyList()
        val shortSheet = min(paperWidth, paperHeight)
        val shortImage = min(image.width, image.height).toDouble()
        val guesses = mutableListOf<Guess>()
        var most = 0.0
        for ((a, b) in pairs) {
            // Enough for a clear winner, or enough time spent on a photo that shows something else.
            if (most >= weights.sum() * CLEAR_VOTES || guesses.size >= MAX_TRIED) break
            val span = hypot(b.x - a.x, b.y - a.y)
            val direction = atan2(b.y - a.y, b.x - a.x)
            for (p in seen) {
                if (p.coloured != a.coloured) continue
                val scale = sqrt(p.length * p.thickness / (a.length * a.thickness))
                if (scale * shortSheet !in shortImage * 0.3..shortImage * 1.6) continue
                if (SolidMarks.difference(a, p, scale) == null) continue
                // A long shape shows the direction, up to a half turn. A square one could lie any way.
                val turns = if (a.length / a.thickness > 1.35) listOf(p.angle - a.angle, p.angle - a.angle + PI)
                else List(4) { p.angle - a.angle + it * PI / 2 }
                for (turn in turns) {
                    val x = p.x + span * scale * kotlin.math.cos(direction + turn)
                    val y = p.y + span * scale * kotlin.math.sin(direction + turn)
                    field.near(x, y, span * scale * PAIR_TOLERANCE) { q ->
                        val exact = hypot(q.x - p.x, q.y - p.y) / span
                        if (q === p || SolidMarks.difference(b, q, exact) == null || SolidMarks.difference(a, p, exact) == null) return@near
                        val rotation = atan2(q.y - p.y, q.x - p.x) - direction
                        val cos = exact * kotlin.math.cos(rotation)
                        val sin = exact * kotlin.math.sin(rotation)
                        val h = doubleArrayOf(cos, -sin, p.x - cos * a.x + sin * a.y, sin, cos, p.y - sin * a.x - cos * a.y, 0.0, 0.0, 1.0)
                        val transform = ProjectiveTransform(h)
                        val votes = votes(transform, field, exact, VOTE_TOLERANCE)
                        most = max(most, votes)
                        guesses += Guess(transform, votes)
                    }
                }
            }
        }
        val different = mutableListOf<Pair<Guess, List<ImagePoint>>>()
        for (guess in guesses.sortedByDescending { it.votes }) {
            if (different.size >= MAX_GUESSES || guess.votes < weights.sum() * MIN_VOTES) break
            val corners = sheetCorners(guess.transform) ?: continue
            if (different.none { (_, other) -> other.zip(corners).all { (m, n) -> hypot(m.x - n.x, m.y - n.y) < shortImage * 0.012 } }) {
                different += guess to corners
            }
        }
        return different.map { (guess, _) -> toPaper(settled(guess.transform, field) ?: guess.transform) }
    }

    private fun sheetCorners(transform: ProjectiveTransform): List<ImagePoint>? = listOf(
        TemplatePoint(0.0, 0.0), TemplatePoint(paperWidth, 0.0), TemplatePoint(paperWidth, paperHeight), TemplatePoint(0.0, paperHeight)
    ).map { transform.mapTemplate(it) ?: return null }

    private fun votes(transform: ProjectiveTransform, field: Field, scale: Double, tolerance: Double): Double {
        var sum = 0.0
        form.solids.forEachIndexed { index, mark ->
            if (partner(transform, field, mark, scale, tolerance) != null) sum += weights[index]
        }
        return sum
    }

    private fun partner(transform: ProjectiveTransform, field: Field, mark: SolidMark, scale: Double, tolerance: Double): SolidMark? {
        val place = transform.map(mark.x, mark.y) ?: return null
        var best: SolidMark? = null
        var distance = tolerance * scale
        field.near(place.first, place.second, distance) { candidate ->
            val offset = hypot(candidate.x - place.first, candidate.y - place.second)
            if (offset < distance && SolidMarks.difference(mark, candidate, scale) != null) {
                best = candidate
                distance = offset
            }
        }
        return best
    }

    /** Follows the shapes with an ever smaller tolerance, so that perspective is taken in. */
    private fun settled(start: ProjectiveTransform, field: Field): ProjectiveTransform? {
        var current = start
        for (tolerance in doubleArrayOf(45.0, 28.0, 16.0)) {
            val matched = form.solids.mapNotNull { mark ->
                val scale = scaleAt(current, mark) ?: return@mapNotNull null
                partner(current, field, mark, scale, tolerance)?.let { PointCorrespondence(ImagePoint(it.x, it.y), TemplatePoint(mark.x, mark.y)) }
            }
            if (matched.size < 8 || !spreadOut(matched)) return current
            current = CanonicalHomographySolver.solveLeastSquares(matched, form.space)?.templateToImage ?: return current
        }
        return current
    }

    private fun scaleAt(transform: ProjectiveTransform, mark: SolidMark): Double? {
        val a = transform.map(mark.x - 10, mark.y) ?: return null
        val b = transform.map(mark.x + 10, mark.y) ?: return null
        return hypot(a.first - b.first, a.second - b.second) / 20.0
    }

    /** Marks along one edge say nothing about the perspective of the rest. */
    private fun spreadOut(points: List<PointCorrespondence>): Boolean {
        val meanX = points.sumOf { it.template.x } / points.size
        val meanY = points.sumOf { it.template.y } / points.size
        val xx = points.sumOf { (it.template.x - meanX) * (it.template.x - meanX) } / points.size
        val yy = points.sumOf { (it.template.y - meanY) * (it.template.y - meanY) } / points.size
        val xy = points.sumOf { (it.template.x - meanX) * (it.template.y - meanY) } / points.size
        val narrow = (xx + yy) / 2 - sqrt((xx - yy) * (xx - yy) / 4 + xy * xy)
        val off = points.count { abs(it.template.x - meanX) > paperWidth * 0.25 || abs(it.template.y - meanY) > paperHeight * 0.25 }
        return sqrt(max(0.0, narrow)) > min(paperWidth, paperHeight) * 0.08 && off >= 4
    }

    /** Shapes of the photo by place. */
    private class Field(marks: List<SolidMark>, private val cell: Double) {
        private val cells = marks.groupBy { key((it.x / cell).toInt(), (it.y / cell).toInt()) }

        inline fun near(x: Double, y: Double, reach: Double, visit: (SolidMark) -> Unit) {
            for (row in ((y - reach) / cell).toInt()..((y + reach) / cell).toInt()) {
                for (column in ((x - reach) / cell).toInt()..((x + reach) / cell).toInt()) {
                    cells[key(column, row)]?.forEach { if (hypot(it.x - x, it.y - y) <= reach) visit(it) }
                }
            }
        }

        private fun key(column: Int, row: Int): Int = row * 4096 + column
    }

    // endregion

    companion object {
        private const val MIN_SOLIDS = 3
        private const val MAX_PAIRS = 60
        private const val MAX_GUESSES = 6
        private const val MAX_TRIED = 2_500
        private const val CLEAR_VOTES = 0.6
        private const val MIN_VOTES = 0.25
        private const val PAIR_TOLERANCE = 0.16
        private const val VOTE_TOLERANCE = 40.0
        private const val WIDE_REACH = 56.0
        private const val CLOSE_REACH = 16.0
        private const val SURE_REACH = 10.0
        private const val MIN_ROUGH_SHARE = 0.3
        private const val SURE_SHARE = 0.75
        private const val MIN_SHARE = 0.45
        private const val MIN_LANDMARKS = 14
        private const val PATCH_SIDE = 170.0

        /** Neighbouring bubbles of one block, a few dozen in each group. */
        internal fun bubblePatches(form: TaughtForm): List<List<TemplatePoint>> = form.bubbles.groupBy { it.block }.values
            .filter { it.size >= 4 }
            .flatMap { block ->
                val left = block.minOf { it.x }
                val top = block.minOf { it.y }
                val columns = max(1.0, ((block.maxOf { it.x } - left) / PATCH_SIDE).let { kotlin.math.round(it) })
                val rows = max(1.0, ((block.maxOf { it.y } - top) / PATCH_SIDE).let { kotlin.math.round(it) })
                val width = (block.maxOf { it.x } - left + 1) / columns
                val height = (block.maxOf { it.y } - top + 1) / rows
                block.groupBy { ((it.x - left) / width).toInt() to ((it.y - top) / height).toInt() }.values
            }
            .filter { it.size >= 4 }
            .map { patch -> patch.map { TemplatePoint(it.x, it.y) } }

        /** The usual distance from a bubble to the next one in its block. */
        internal fun bubbleGap(form: TaughtForm): Double {
            val gaps = form.bubbles.groupBy { it.block }.values.filter { it.size >= 4 }.flatMap { block ->
                listOf(block.map { it.x }, block.map { it.y }).flatMap { values ->
                    values.distinct().sorted().zipWithNext { a, b -> b - a }.filter { it > TaughtForm.BUBBLE_RADIUS }
                }
            }.sorted()
            return gaps.getOrElse(gaps.size / 5) { TaughtForm.BUBBLE_RADIUS * 2.6 }
        }
    }
}

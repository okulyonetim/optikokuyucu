package com.okulyonetim.optikokuyucu.omr.fiducial

import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import com.okulyonetim.optikokuyucu.omr.geometry.CanonicalHomographySolver
import com.okulyonetim.optikokuyucu.omr.geometry.CanonicalRegistration
import com.okulyonetim.optikokuyucu.omr.geometry.ImagePoint
import com.okulyonetim.optikokuyucu.omr.geometry.PointCorrespondence
import com.okulyonetim.optikokuyucu.omr.geometry.ProjectiveTransform
import com.okulyonetim.optikokuyucu.omr.template.TemplatePoint
import com.okulyonetim.optikokuyucu.omr.template.TemplateSize
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/** A photo laid over the sheet by the landmarks; [share] of them stood where they belong. */
internal class LandmarkFit(val registration: CanonicalRegistration, val share: Double)

/**
 * Small pieces of a form that look like nothing else around them: words, numbers, drawings. Bubbles
 * repeat every few millimetres and say nothing about which one they are; these do.
 */
internal class Landmarks private constructor(
    private val picture: GrayImage,
    private val space: TemplateSize,
    private val places: List<Place>
) {
    private class Place(val left: Int, val top: Int, val values: FloatArray, val coarse: FloatArray)
    private class Hit(val dx: Int, val dy: Int, val score: Float)

    val count: Int get() = places.size

    /** [reach] is how far, in sheet units, the first guess may be off; [others] are matches found in another way. */
    fun fit(photo: GrayImage, start: ProjectiveTransform, reach: Double, others: List<PointCorrespondence> = emptyList()): LandmarkFit? {
        val view = view(photo, start) ?: return null
        val steps = (reach / UNIT).toInt()
        var visible = 0
        val seen = places.mapNotNull { place ->
            if (!isInside(photo, start, place)) return@mapNotNull null
            visible += 1
            find(view, place, steps)?.let { hit ->
                val center = place.center()
                start.mapTemplate(TemplatePoint(center.x + hit.dx * UNIT, center.y + hit.dy * UNIT))
                    ?.let { PointCorrespondence(it, center) }
            }
        }
        if (visible < places.size * MIN_VISIBLE || seen.size < MIN_SEEN) return null
        val agreeing = consensus(seen + others) ?: return null
        val landmarks = agreeing.count { it in seen }
        if (landmarks < MIN_SEEN) return null
        val registration = CanonicalHomographySolver.solveLeastSquares(agreeing, space) ?: return null
        return LandmarkFit(registration, landmarks.toDouble() / visible)
    }

    private fun Place.center() = TemplatePoint((left + SIDE / 2.0) * UNIT, (top + SIDE / 2.0) * UNIT)

    /** The photo as the sheet would look if [start] were exact, at the size of the stored picture. */
    private fun view(photo: GrayImage, start: ProjectiveTransform): GrayImage? {
        val a = start.map(space.width * 0.25, space.height * 0.5) ?: return null
        val b = start.map(space.width * 0.75, space.height * 0.5) ?: return null
        val pixelsPerStep = hypot(a.first - b.first, a.second - b.second) / (space.width * 0.5) * UNIT
        if (pixelsPerStep < 0.4 || pixelsPerStep > 40) return null
        // Skipping pixels of a large photo would tear thin letters.
        val factor = max(1, (pixelsPerStep / 1.3).toInt())
        val h = start.coefficients()
        val toSmall = if (factor == 1) start
        else ProjectiveTransform(DoubleArray(9) { if (it < 6) h[it] / factor else h[it] })
        return warpGray(shrunkPhoto(photo, factor), toSmall, picture.width, picture.height, UNIT)
    }

    private var lastPhoto: GrayImage? = null
    private var lastFactor = 0
    private var lastShrunk: GrayImage? = null

    /** Several guesses look at the same photo. */
    private fun shrunkPhoto(photo: GrayImage, factor: Int): GrayImage {
        if (factor == 1) return photo
        lastShrunk?.let { if (lastPhoto === photo && lastFactor == factor) return it }
        return photo.shrunk(factor).also {
            lastPhoto = photo
            lastFactor = factor
            lastShrunk = it
        }
    }

    fun forgetPhoto() {
        lastPhoto = null
        lastShrunk = null
    }

    private fun isInside(photo: GrayImage, start: ProjectiveTransform, place: Place): Boolean {
        val center = place.center()
        val point = start.mapTemplate(center) ?: return false
        return point.x >= 0 && point.y >= 0 && point.x < photo.width && point.y < photo.height
    }

    private fun find(view: GrayImage, place: Place, steps: Int): Hit? {
        var best = search(place, steps, 2) { dx, dy -> similarity(view, place.left + dx, place.top + dy, place.coarse, 2) }
        if (best.score < MIN_COARSE) return null
        val rough = best
        best = search(place, 2, 1) { dx, dy ->
            similarity(view, place.left + rough.dx + dx, place.top + rough.dy + dy, place.values, 1)
        }.let { Hit(it.dx + rough.dx, it.dy + rough.dy, it.score) }
        return best.takeIf { it.score >= MIN_SIMILARITY }
    }

    private inline fun search(place: Place, steps: Int, stride: Int, score: (Int, Int) -> Float): Hit {
        var best = Hit(0, 0, -1f)
        for (dy in -steps..steps step stride) for (dx in -steps..steps step stride) {
            val value = score(dx, dy)
            if (value > best.score) best = Hit(dx, dy, value)
        }
        return best
    }

    /** Keeps the matches that one flat sheet explains; a word covered by a thumb is found somewhere else. */
    private fun consensus(points: List<PointCorrespondence>): List<PointCorrespondence>? {
        val random = Random(points.size)
        var best = emptyList<PointCorrespondence>()
        repeat(ROUNDS) {
            val four = generateSequence { random.nextInt(points.size) }.distinct().take(4).map { points[it] }.toList()
            val transform = CanonicalHomographySolver.solveFourPointTransform(
                source = four.map { it.image.x to it.image.y },
                target = four.map { it.template.x to it.template.y }
            ) ?: return@repeat
            val agreeing = points.filter { point ->
                transform.mapImage(point.image)?.let { hypot(it.x - point.template.x, it.y - point.template.y) < AGREEMENT } == true
            }
            if (agreeing.size > best.size) best = agreeing
        }
        return best.takeIf { it.size >= MIN_SEEN }
    }

    companion object {
        private const val UNIT = TaughtForm.PICTURE_UNIT

        /** Pixels of the stored picture. */
        private const val SIDE = 24
        private const val MAX_PLACES = 60
        private const val MIN_SEEN = 6
        private const val MIN_VISIBLE = 0.8
        private const val MIN_COARSE = 0.35f
        private const val MIN_SIMILARITY = 0.5f
        private const val AGREEMENT = 9.0
        private const val ROUNDS = 160

        fun of(form: TaughtForm): Landmarks {
            val picture = form.picture
            val answers = BooleanArray(picture.pixels.size)
            val reach = (TaughtForm.BUBBLE_RADIUS * 1.15 / UNIT).toInt()
            form.bubbles.forEach { bubble ->
                val cx = (bubble.x / UNIT).toInt()
                val cy = (bubble.y / UNIT).toInt()
                for (y in max(0, cy - reach)..min(picture.height - 1, cy + reach)) for (x in max(0, cx - reach)..min(picture.width - 1, cx + reach)) {
                    answers[y * picture.width + x] = true
                }
            }
            val candidates = mutableListOf<Pair<Place, Double>>()
            for (top in 4 until picture.height - SIDE - 4 step SIDE / 3) for (left in 4 until picture.width - SIDE - 4 step SIDE / 3) {
                var covered = 0
                for (y in top until top + SIDE) for (x in left until left + SIDE) if (answers[y * picture.width + x]) covered += 1
                if (covered > SIDE * SIDE / 25) continue
                val spread = spread(picture, left, top)
                if (spread >= MIN_SPREAD) candidates += Place(left, top, values(picture, left, top, 1), values(picture, left, top, 2)) to spread
            }
            // The strongest first; a line that looks the same all along is no use however dark it is.
            val columns = 6
            val rows = 8
            val chosen = mutableListOf<Place>()
            val perCell = candidates.sortedByDescending { it.second }
                .groupBy { (place, _) -> place.top * rows / picture.height * columns + place.left * columns / picture.width }
            var round = 0
            val rest = perCell.values.map { it.toMutableList() }
            while (chosen.size < MAX_PLACES && round < 4 && rest.any { it.isNotEmpty() }) {
                rest.forEach { cell ->
                    while (cell.isNotEmpty() && chosen.size < MAX_PLACES) {
                        val place = cell.removeAt(0).first
                        val free = chosen.none { kotlin.math.abs(it.left - place.left) < SIDE && kotlin.math.abs(it.top - place.top) < SIDE }
                        if (free && isUnique(picture, place)) {
                            chosen += place
                            break
                        }
                    }
                }
                round += 1
            }
            return Landmarks(picture, form.space, chosen)
        }

        private const val MIN_SPREAD = 22.0
        private const val UNIQUE_REACH = 28

        private fun isUnique(picture: GrayImage, place: Place): Boolean {
            for (dy in -UNIQUE_REACH..UNIQUE_REACH step 2) for (dx in -UNIQUE_REACH..UNIQUE_REACH step 2) {
                if (dx * dx + dy * dy <= 20) continue
                if (similarity(picture, place.left + dx, place.top + dy, place.coarse, 2) > 0.72f) return false
            }
            return true
        }

        private fun spread(image: GrayImage, left: Int, top: Int): Double {
            var sum = 0.0
            var squares = 0.0
            for (y in top until top + SIDE) for (x in left until left + SIDE) {
                val value = image.valueAt(x, y).toDouble()
                sum += value
                squares += value * value
            }
            val count = SIDE * SIDE
            return sqrt(max(0.0, squares / count - (sum / count) * (sum / count)))
        }

        /** Brightness without its mean and scaled to length one, so light and print strength do not matter. */
        private fun values(image: GrayImage, left: Int, top: Int, stride: Int): FloatArray {
            val side = SIDE / stride
            val raw = FloatArray(side * side) { image.valueAt(left + it % side * stride, top + it / side * stride).toFloat() }
            val mean = raw.average().toFloat()
            val length = sqrt(raw.sumOf { ((it - mean) * (it - mean)).toDouble() }).toFloat().coerceAtLeast(1e-3f)
            return FloatArray(raw.size) { (raw[it] - mean) / length }
        }

        private fun similarity(image: GrayImage, left: Int, top: Int, wanted: FloatArray, stride: Int): Float {
            if (left < 0 || top < 0 || left + SIDE > image.width || top + SIDE > image.height) return -1f
            var sum = 0f
            var squares = 0f
            var product = 0f
            var index = 0
            var y = top
            while (y < top + SIDE) {
                var at = y * image.width + left
                val end = at + SIDE
                while (at < end) {
                    val value = (image.pixels[at].toInt() and 0xFF).toFloat()
                    sum += value
                    squares += value * value
                    product += value * wanted[index]
                    index += 1
                    at += stride
                }
                y += stride
            }
            val length = squares - sum * sum / index
            return if (length < index * 4f) 0f else product / sqrt(length)
        }
    }
}

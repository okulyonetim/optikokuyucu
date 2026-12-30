package com.okulyonetim.optikokuyucu.omr.fiducial

import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import com.okulyonetim.optikokuyucu.omr.geometry.CanonicalHomographySolver
import com.okulyonetim.optikokuyucu.omr.geometry.ImagePoint
import com.okulyonetim.optikokuyucu.omr.geometry.ImageQuadrilateral
import com.okulyonetim.optikokuyucu.omr.geometry.ProjectiveTransform
import com.okulyonetim.optikokuyucu.omr.template.TemplateSize
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Learns a bought form from one photo of the empty sheet and the four corners of the paper in it. */
object FormTeacher {

    /** [sheet] is the straightened photo, one pixel per unit of the form. */
    class Learned(val form: TaughtForm, val sheet: GrayImage)

    fun learn(photo: GrayImage, corners: ImageQuadrilateral): Learned {
        val sheet = straightened(photo, corners)
        val form = of(sheet)
        require(TaughtFormLocator(form).isFindable) {
            "Bu kağıtta balonlardan başka çok az baskı var, uygulama onu tanıyamaz. Kağıdın tamamı görünecek şekilde yeniden çek."
        }
        return Learned(form, sheet.image)
    }

    /** The sheet as if scanned, with one pixel per unit and round bubbles. */
    internal class Sheet(val image: GrayImage, val bubbleShape: Double, val toPhoto: ProjectiveTransform, private val photo: GrayImage) {
        /** The same in the proportions of the paper. */
        fun undistorted(): GrayImage = if (kotlin.math.abs(bubbleShape - 1.0) < 0.02) image else {
            val h = toPhoto.coefficients()
            val stretched = DoubleArray(9) { if (it % 3 == 0) h[it] / bubbleShape else h[it] }
            warpGray(photo, ProjectiveTransform(stretched), (image.width * bubbleShape).toInt(), image.height)
        }
    }

    internal fun straightened(photo: GrayImage, corners: ImageQuadrilateral): Sheet {
        val points = corners.points
        val across = (distance(points[0], points[1]) + distance(points[3], points[2])) / 2
        val down = (distance(points[0], points[3]) + distance(points[1], points[2])) / 2
        require(min(across, down) >= MIN_SIDE) { "Kağıt fotoğrafta çok küçük görünüyor. Biraz yaklaşıp yeniden çek." }

        // First look: the paper as the corners give it, at the size it has in the photo.
        val size = min(1.0, FIRST_LONG_SIDE / max(across, down))
        val firstWidth = (across * size).toInt()
        val firstHeight = (down * size).toInt()
        val toFirst = CanonicalHomographySolver.solveFourPointTransform(
            source = points.map { it.x to it.y },
            target = listOf(0.0 to 0.0, firstWidth.toDouble() to 0.0, firstWidth.toDouble() to firstHeight.toDouble(), 0.0 to firstHeight.toDouble())
        )?.coefficients() ?: error("Kağıdın köşeleri bir dörtgen oluşturmuyor.")
        val first = warpGray(photo, ProjectiveTransform(normal(inverted(toFirst))), firstWidth, firstHeight)
        val rough = requireNotNull(BubbleFinder(first).find()) {
            "Fotoğrafta cevap balonları bulunamadı. Formu iyi ışıkta, tam üstten ve net çek."
        }

        // Second look: rows level, columns upright, every bubble ten units wide to each side.
        val level = SheetStraightener.straighten(rough).coefficients()
        val scale = doubleArrayOf(
            TaughtForm.BUBBLE_RADIUS / rough.radiusX, 0.0, 0.0, 0.0, TaughtForm.BUBBLE_RADIUS / rough.radiusY, 0.0, 0.0, 0.0, 1.0
        )
        val toSheet = multiply(scale, multiply(level, toFirst))
        val edges = points.map { requireNotNull(ProjectiveTransform(normal(toSheet)).map(it.x, it.y)) }
        val left = edges.minOf { it.first }
        val top = edges.minOf { it.second }
        val space = TemplateSize(ceil(edges.maxOf { it.first } - left), ceil(edges.maxOf { it.second } - top))
        require(space.width <= MAX_SPACE && space.height <= MAX_SPACE) {
            "Balonlar bu fotoğrafta çok küçük. Formu daha yakından çek."
        }
        val move = doubleArrayOf(1.0, 0.0, -left, 0.0, 1.0, -top, 0.0, 0.0, 1.0)
        val toPhoto = ProjectiveTransform(normal(inverted(multiply(move, toSheet))))
        return Sheet(
            image = warpGray(photo, toPhoto, space.width.toInt(), space.height.toInt()),
            bubbleShape = rough.radiusX / rough.radiusY,
            toPhoto = toPhoto,
            photo = photo
        )
    }

    internal fun of(straight: Sheet): TaughtForm {
        val sheet = straight.image
        val finder = BubbleFinder(sheet)
        val radius = TaughtForm.BUBBLE_RADIUS
        val found = requireNotNull(finder.find(radius, radius)) { "Fotoğraftaki balonlar yeterince net değil." }
        val bubbles = BubbleBlocks(radius) { x, y -> finder.hasTrace(radius, x, y) }.arrange(found.bubbles)
        require(bubbles.size >= MIN_BUBBLES) { "Formda düzenli sıralanmış cevap balonu bulunamadı." }
        return TaughtForm(
            space = TemplateSize(sheet.width.toDouble(), sheet.height.toDouble()),
            picture = evenlyLit(sheet, PaperLight(sheet)).shrunk(TaughtForm.PICTURE_UNIT.toInt()),
            solids = solids(straight.undistorted(), radius),
            bubbles = bubbles,
            bubbleShape = straight.bubbleShape
        )
    }

    private fun solids(sheet: GrayImage, radius: Double): List<SolidMark> = SolidMarks.of(PaperLight(sheet), sheet.width, sheet.height)
        // The table shows along the edge when a corner was set a little outside the paper.
        .filter { it.x > sheet.width * EDGE && it.x < sheet.width * (1 - EDGE) && it.y > sheet.height * EDGE && it.y < sheet.height * (1 - EDGE) }
        // The example of a filled bubble looks just like the answers of a student.
        .filterNot { !it.coloured && it.length < radius * 3.2 && it.thickness > radius * 1.2 && it.length / it.thickness < 1.8 && it.length * it.thickness < radius * radius * 5 }

    /** White paper everywhere, so that a shadow in the teacher's photo does not become part of the form. */
    private fun evenlyLit(image: GrayImage, light: PaperLight): GrayImage {
        val pixels = ByteArray(image.pixels.size)
        for (y in 0 until image.height) for (x in 0 until image.width) {
            val share = image.valueAt(x, y) / light.at(x + 0.5, y + 0.5).coerceAtLeast(10f) / PAPER_WHITE
            pixels[y * image.width + x] = (share * 255f).toInt().coerceIn(0, 255).toByte()
        }
        return GrayImage(image.width, image.height, pixels)
    }

    private fun normal(h: DoubleArray): DoubleArray {
        require(abs(h[8]) > 1e-12)
        return DoubleArray(9) { h[it] / h[8] }
    }

    private fun distance(a: ImagePoint, b: ImagePoint): Double = hypot(a.x - b.x, a.y - b.y)

    private const val MIN_SIDE = 500.0
    private const val FIRST_LONG_SIDE = 1900.0
    private const val MAX_SPACE = 4_000.0
    private const val MIN_BUBBLES = 12
    private const val EDGE = 0.012
    private const val PAPER_WHITE = 0.93f
}

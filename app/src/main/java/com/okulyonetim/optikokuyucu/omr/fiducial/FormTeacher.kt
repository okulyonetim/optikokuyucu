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

        // First look: the paper as the corners give it. A small picture is enlarged, because the size of
        // a bubble of a few pixels cannot be told apart from the next size.
        val size = min(MAX_ENLARGED, FIRST_LONG_SIDE / max(across, down))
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
        val level = multiply(SheetStraightener.straighten(rough).coefficients(), toFirst)
        var radiusX = rough.radiusX
        var radiusY = rough.radiusY
        var sheet = levelSheet(photo, points, level, radiusX, radiusY)
        repeat(SIZE_ROUNDS) {
            // Rings in full rows and columns are most likely bubbles; they give the size better than the first
            // look. Every block has one vote, so that a large one with the gaps instead of the bubbles loses.
            val finder = BubbleFinder(sheet.image)
            val sizes = bubbles(sheet.image).orEmpty().groupBy { it.block }.values.filter { it.size >= SIZE_BLOCK }
                .sortedByDescending { it.size }.take(SIZE_VOTES).map { finder.sizeAt(TaughtForm.BUBBLE_RADIUS, it) }
            if (sizes.isEmpty()) return sheet
            val x = sizes.map { it.first }.sorted()[sizes.size / 2]
            val y = sizes.map { it.second }.sorted()[sizes.size / 2]
            if (abs(x / TaughtForm.BUBBLE_RADIUS - 1) < SAME_SIZE && abs(y / TaughtForm.BUBBLE_RADIUS - 1) < SAME_SIZE) return sheet
            radiusX *= x / TaughtForm.BUBBLE_RADIUS
            radiusY *= y / TaughtForm.BUBBLE_RADIUS
            sheet = levelSheet(photo, points, level, radiusX, radiusY)
        }
        return sheet
    }

    private fun levelSheet(photo: GrayImage, corners: List<ImagePoint>, level: DoubleArray, radiusX: Double, radiusY: Double): Sheet {
        val scale = doubleArrayOf(TaughtForm.BUBBLE_RADIUS / radiusX, 0.0, 0.0, 0.0, TaughtForm.BUBBLE_RADIUS / radiusY, 0.0, 0.0, 0.0, 1.0)
        val toSheet = multiply(scale, level)
        val edges = corners.map { requireNotNull(ProjectiveTransform(normal(toSheet)).map(it.x, it.y)) }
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
            bubbleShape = radiusX / radiusY,
            toPhoto = toPhoto,
            photo = photo
        )
    }

    private fun bubbles(sheet: GrayImage): List<SheetBubble>? {
        val finder = BubbleFinder(sheet)
        val radius = TaughtForm.BUBBLE_RADIUS
        return finder.find(radius, radius)?.let { found ->
            BubbleBlocks(radius) { x, y, whole -> finder.strengthAt(radius, x, y, whole) }.arrange(found.bubbles)
        }
    }

    internal fun of(straight: Sheet): TaughtForm {
        val sheet = straight.image
        val bubbles = requireNotNull(bubbles(sheet)) { "Fotoğraftaki balonlar yeterince net değil." }
        require(bubbles.size >= MIN_BUBBLES) { "Formda düzenli sıralanmış cevap balonu bulunamadı." }
        return TaughtForm(
            space = TemplateSize(sheet.width.toDouble(), sheet.height.toDouble()),
            picture = evenlyLit(sheet, PaperLight(sheet)).shrunk(TaughtForm.PICTURE_UNIT.toInt()),
            solids = solids(straight.undistorted(), TaughtForm.BUBBLE_RADIUS),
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
    private const val MAX_ENLARGED = 3.0
    private const val MAX_SPACE = 4_000.0
    private const val MIN_BUBBLES = 12
    private const val SIZE_ROUNDS = 3
    private const val SIZE_BLOCK = 20
    private const val SIZE_VOTES = 9
    private const val SAME_SIZE = 0.015
    private const val EDGE = 0.012
    private const val PAPER_WHITE = 0.93f
}

package com.okulyonetim.optikokuyucu.omr.fiducial

import com.okulyonetim.optikokuyucu.omr.bubble.CanonicalBubbleReader
import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import com.okulyonetim.optikokuyucu.omr.bubble.QuestionState
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTemplateCompiler
import com.okulyonetim.optikokuyucu.omr.designer.PrintedFormDocuments
import com.okulyonetim.optikokuyucu.omr.geometry.CanonicalHomographySolver
import com.okulyonetim.optikokuyucu.omr.geometry.CanonicalRegistration
import com.okulyonetim.optikokuyucu.omr.geometry.ProjectiveTransform
import com.okulyonetim.optikokuyucu.omr.markgrid.CanonicalMarkGridReader
import com.okulyonetim.optikokuyucu.omr.template.OmrRecognitionBindingsResolver
import com.okulyonetim.optikokuyucu.omr.template.TemplateRect
import kotlin.math.floor
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Draws the bought sheet from its measurements, photographs it from an angle and reads it back. */
class PrintedFormLocatorTest {
    private val form = PrintedForms.ZAFER_LGS_20_20
    private val template = DesignerTemplateCompiler.compile(PrintedFormDocuments.zafer())
    private val width = form.space.width.toInt()
    private val height = form.space.height.toInt()

    /** Marked choice per question; every seventh stays blank. */
    private val answers: Map<String, String?> = template.bubbleRows.mapIndexed { index, row ->
        row.id to "ABCD"[(index * 5 + index / 4) % 4].toString().takeIf { index % 7 != 3 }
    }.toMap()
    private val fields = mapOf("number-1" to "  1452", "booklet-1" to "B", "grade-1" to "7", "section-1" to "Ç")

    // Corners of the sheet in a 1920x1080 camera frame, clockwise from the sheet's own top left.
    private val portrait = listOf(1690.0 to 60.0, 1720.0 to 1010.0, 330.0 to 1040.0, 300.0 to 40.0)
    private val upsideDown = listOf(260.0 to 1030.0, 240.0 to 90.0, 1660.0 to 50.0, 1700.0 to 1020.0)

    @Test
    fun `a sheet is read in both ways a phone can be held`() {
        listOf(portrait, upsideDown).forEach { corners -> assertReadCorrectly(photo(sheet(), corners)) }
    }

    @Test
    fun `a dark photo and pale print change nothing`() {
        assertReadCorrectly(photo(sheet(bar = 165, line = 200), portrait, light = 0.35))
    }

    @Test
    fun `hidden timing marks never shift the answers by a row`() {
        listOf(0..2, 52..54, 20..24).forEach { hidden -> assertReadCorrectly(photo(sheet(hiddenMarks = hidden), portrait)) }
    }

    @Test
    fun `another form with the same timing marks is refused`() {
        val match = PrintedFormLocator(form, template).locate(photo(sheet(bars = form.bars.take(4)), portrait))

        assertNotNull(match)
        assertNull(match!!.registration)
    }

    @Test
    fun `a page without timing marks is no candidate at all`() {
        assertNull(PrintedFormLocator(form, template).locate(photo(sheet(hiddenMarks = 0..54), portrait)))
        assertNull(PrintedFormLocator(form, template).locate(GrayImage(640, 480, ByteArray(640 * 480) { -56 })))
    }

    private fun assertReadCorrectly(image: GrayImage) {
        val registration = PrintedFormLocator(form, template).locate(image)?.registration
        assertNotNull("form bulunamadı", registration)
        assertTrue(registration!!.isReliable)
        val canonical = rectify(image, registration)
        val read = CanonicalBubbleReader(template).readCanonical(canonical).questions
            .associate { it.questionId to if (it.state == QuestionState.BLANK) null else "${it.selectedChoice}".takeIf { _ -> it.state == QuestionState.MARKED } ?: "?" }
        assertEquals(answers, read)
        val grids = CanonicalMarkGridReader(template).readCanonical(canonical)
        val bindings = OmrRecognitionBindingsResolver.fromTemplate(template)
        assertEquals("1452", bindings.studentNumber(grids))
        assertEquals("B", bindings.booklet(grids))
        assertEquals("7-Ç", bindings.classCode(grids))
    }

    private fun sheet(
        bar: Int = 100,
        line: Int = 150,
        hiddenMarks: IntRange = IntRange.EMPTY,
        bars: List<TemplateRect> = form.bars
    ): GrayImage {
        val pixels = ByteArray(width * height) { 240.toByte() }
        fun fill(rect: TemplateRect, value: Int) {
            for (y in rect.top.toInt() until rect.bottom.toInt()) for (x in rect.left.toInt() until rect.right.toInt()) {
                pixels[y * width + x] = value.toByte()
            }
        }
        fun circle(centerX: Double, centerY: Double, inner: Double, outer: Double, value: Int) {
            for (y in (centerY - outer - 1).toInt()..(centerY + outer + 1).toInt()) {
                for (x in (centerX - outer - 1).toInt()..(centerX + outer + 1).toInt()) {
                    if (hypot(x + 0.5 - centerX, y + 0.5 - centerY) in inner..outer) pixels[y * width + x] = value.toByte()
                }
            }
        }
        bars.forEach { fill(it, bar) }
        form.timingMarks.filterIndexed { index, _ -> index !in hiddenMarks }.forEach { fill(it, 25) }
        form.bubblePatches.flatten().forEach { circle(it.x, it.y, form.bubbleRadius - 0.8, form.bubbleRadius + 0.8, line) }
        template.bubbleRows.forEach { row ->
            row.bubbles.firstOrNull { it.id == answers[row.id] }?.let { circle(it.center.x, it.center.y, 0.0, it.radius * 0.95, 70) }
        }
        template.markGrids.forEach { grid ->
            grid.columns.forEachIndexed { index, column ->
                column.marks.firstOrNull { it.id == fields.getValue(grid.id)[index].toString() }
                    ?.let { circle(it.center.x, it.center.y, 0.0, it.radius * 0.95, 70) }
            }
        }
        return GrayImage(width, height, pixels)
    }

    /** The sheet on a dark desk; light falls off towards one side. */
    private fun photo(sheet: GrayImage, corners: List<Pair<Double, Double>>, light: Double = 0.9): GrayImage {
        val toSheet = requireNotNull(
            CanonicalHomographySolver.solveFourPointTransform(
                source = corners,
                target = listOf(0.0 to 0.0, width.toDouble() to 0.0, width.toDouble() to height.toDouble(), 0.0 to height.toDouble())
            )
        )
        return GrayImage(FRAME_WIDTH, FRAME_HEIGHT, ByteArray(FRAME_WIDTH * FRAME_HEIGHT) { index ->
            val x = index % FRAME_WIDTH
            val y = index / FRAME_WIDTH
            // Four samples per pixel, as a lens would average them.
            val value = listOf(0.25 to 0.25, 0.75 to 0.25, 0.25 to 0.75, 0.75 to 0.75).sumOf { (dx, dy) ->
                sheet.sample(toSheet, x + dx, y + dy, outside = 90.0)
            } / 4.0
            (value * light * (1.0 - 0.3 * x / FRAME_WIDTH)).toInt().toByte()
        })
    }

    private fun rectify(image: GrayImage, registration: CanonicalRegistration) =
        GrayImage(width, height, ByteArray(width * height) { index ->
            image.sample(registration.templateToImage, (index % width).toDouble(), (index / width).toDouble(), 255.0).toInt().toByte()
        })

    private fun GrayImage.sample(transform: ProjectiveTransform, x: Double, y: Double, outside: Double): Double {
        val (sourceX, sourceY) = transform.map(x, y) ?: return outside
        val left = floor(sourceX).toInt()
        val top = floor(sourceY).toInt()
        if (left < 0 || top < 0 || left + 1 >= width || top + 1 >= height) return outside
        val across = sourceX - left
        val down = sourceY - top
        val upper = valueAt(left, top) * (1 - across) + valueAt(left + 1, top) * across
        val lower = valueAt(left, top + 1) * (1 - across) + valueAt(left + 1, top + 1) * across
        return upper * (1 - down) + lower * down
    }

    private companion object {
        const val FRAME_WIDTH = 1920
        const val FRAME_HEIGHT = 1080
    }
}

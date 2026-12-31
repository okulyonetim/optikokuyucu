package com.okulyonetim.optikokuyucu.omr.fiducial

import com.okulyonetim.optikokuyucu.omr.bubble.CanonicalBubbleReader
import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import com.okulyonetim.optikokuyucu.omr.bubble.QuestionState
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocumentCodec
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTemplateCompiler
import com.okulyonetim.optikokuyucu.omr.designer.PrintedWord
import com.okulyonetim.optikokuyucu.omr.designer.TaughtArea
import com.okulyonetim.optikokuyucu.omr.designer.TaughtAreaKind
import com.okulyonetim.optikokuyucu.omr.designer.TaughtFormDocuments
import com.okulyonetim.optikokuyucu.omr.designer.TaughtFormSuggestions
import com.okulyonetim.optikokuyucu.omr.designer.TemplateReadabilityAnalyzer
import com.okulyonetim.optikokuyucu.omr.markgrid.CanonicalMarkGridReader
import com.okulyonetim.optikokuyucu.omr.scoring.ManualAnswerKeyBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaughtFormTest {
    /** Three lessons of 20 questions in groups of five, a number with five digits and a booklet field. */
    private fun sheet(seed: Int = 1, answers: (lesson: Int, question: Int) -> Int = { _, _ -> -1 }, number: String = "", booklet: Int = -1, heavy: Boolean = false): SheetPainter {
        val painter = SheetPainter(900, 1270, seed)
        painter.text(if (seed == 1) "ORNEK YAYIN" else "BASKA KURUM", 70, 50, 5)
        painter.text("AD SOYAD", 70, 130)
        painter.text("OKUL SINIF SUBE", 70, 190)
        painter.text("KITAPCIK", 70, 255)
        for (choice in 0 until 2) painter.bubble(270.0 + choice * 46, 265.0, booklet == choice, heavy)
        painter.text("NUMARA", 600, 90)
        for (digit in 0 until 5) for (value in 0..9) painter.bubble(610.0 + digit * 30, 140.0 + value * 26, number.getOrNull(digit)?.digitToInt() == value, heavy)
        for (lesson in 0 until LESSONS) {
            val left = 110 + lesson * 260
            painter.box(left - 40, 470, left + 130, 505)
            painter.text(listOf("DIL", "SAYI", "DOGA")[lesson], left - 20, 477, 3, 225f)
            for (question in 0 until 20) {
                val y = 540.0 + question * 28 + question / 5 * 18
                painter.text("${question + 1}", left - 36, y.toInt() - 5, 2)
                for (choice in 0 until 4) painter.bubble(left + 10.0 + choice * 30, y, answers(lesson, question) == choice, heavy && choice == 1)
            }
        }
        painter.text("SINAVDA BASARILAR", 200, 1190, 3)
        return painter
    }

    private val blank = sheet().photo(1200, 1600, STRAIGHT)
    private val form: TaughtForm by lazy { FormTeacher.learn(blank, SheetPainter.corners(STRAIGHT)).form }

    /** Headings where the phone's text recognition would find them. */
    private fun headings(areas: List<TaughtArea>, vararg names: String): List<PrintedWord> =
        areas.filter { it.kind == TaughtAreaKind.LESSON }.zip(names).map { (area, name) ->
            PrintedWord(name, area.grid.left, area.grid.top - 60, area.grid.right, area.grid.top - 38)
        } + BOOKLET_WORD

    private fun document() = TaughtFormSuggestions.of(form).let { found ->
        TaughtFormDocuments.document(form, TaughtFormSuggestions.of(form, headings(found, "TÜRKÇE", "MATEMATİK", "FEN")), "taught-1", "Örnek Yayın")
    }

    @Test
    fun `the corners of the sheet are proposed`() {
        val found = requireNotNull(PaperEdges.find(blank)).points
        STRAIGHT.zip(found).forEach { (expected, corner) ->
            assertEquals(expected.first, corner.x, 14.0)
            assertEquals(expected.second, corner.y, 14.0)
        }
    }

    @Test
    fun `lessons number and booklet are recognised on the blank sheet`() {
        val areas = TaughtFormSuggestions.of(form, listOf(BOOKLET_WORD))

        val lessons = areas.filter { it.kind == TaughtAreaKind.LESSON }
        assertEquals(3, lessons.size)
        lessons.forEach { assertEquals(4 to 20, it.grid.columns.size to it.grid.rows.size) }
        assertEquals(listOf("Ders 1", "Ders 2", "Ders 3"), lessons.map { it.name })
        val number = areas.single { it.kind == TaughtAreaKind.NUMBER }
        assertEquals(5, number.digitCount)
        assertEquals(2, areas.single { it.kind == TaughtAreaKind.BOOKLET }.grid.columns.size)
    }

    @Test
    fun `printed headings name the lessons`() {
        val found = TaughtFormSuggestions.of(form)
        val named = TaughtFormSuggestions.of(form, headings(found, "TÜRKÇE", "SOSYAL", "DİN"))
        assertEquals(listOf("Türkçe", "Sosyal Bilgiler", "Din Kültürü"), named.filter { it.kind == TaughtAreaKind.LESSON }.map { it.name })
        // "Dinleme" is not the lesson "Din".
        assertNull(TaughtFormSuggestions.lessonIn("DİNLEME"))
        assertEquals("İnkılap Tarihi", TaughtFormSuggestions.lessonIn("T.C. İNKILAP TARİHİ VE ATATÜRKÇÜLÜK"))
    }

    @Test
    fun `a filled sheet is read from other angles`() {
        val document = document()
        val template = DesignerTemplateCompiler.compile(document)
        val detector = TaughtFormDetector(form, template)
        val answers = { lesson: Int, question: Int -> if ((lesson + question) % 7 == 3) -1 else (question * 3 + lesson) % 4 }
        val filled = sheet(answers = answers, number = "04172", booklet = 1)

        listOf(STRAIGHT, TILTED, TURNED).forEach { corners ->
            val photo = filled.photo(1300, 1700, corners)
            val registration = requireNotNull(detector.detect(photo).canonicalRegistration)
            assertTrue(registration.isReliable)
            val flat = warpGray(photo, registration.templateToImage, template.space.width.toInt(), template.space.height.toInt())
            val read = CanonicalBubbleReader(template).readCanonical(flat).questions
            val sections = ManualAnswerKeyBuilder.sections(document, template)
            assertEquals(listOf("Türkçe", "Matematik", "Fen Bilimleri"), sections.map { it.label })
            sections.forEachIndexed { lesson, section ->
                assertEquals(20, section.questionIds.size)
                section.questionIds.forEachIndexed { question, id ->
                    val result = read.single { it.questionId == id }
                    val expected = answers(lesson, question)
                    assertEquals(if (expected < 0) QuestionState.BLANK else QuestionState.MARKED, result.state)
                    assertEquals(if (expected < 0) null else "ABCD"[expected].toString(), result.selectedChoice)
                }
            }
            val grids = CanonicalMarkGridReader(template).readCanonical(flat)
            assertEquals("04172", grids.grid("number-1")?.value)
            assertEquals("B", grids.grid("booklet-1")?.value)
        }
    }

    @Test
    fun `large dark letters and a curled sheet do not look like marks`() {
        val empty = sheet(heavy = true).photo(1200, 1600, STRAIGHT)
        val form = FormTeacher.learn(empty, SheetPainter.corners(STRAIGHT)).form
        val document = TaughtFormDocuments.document(form, TaughtFormSuggestions.of(form, listOf(BOOKLET_WORD)), "taught-2", "Koyu Baskı")
        val template = DesignerTemplateCompiler.compile(document)
        val answers = { lesson: Int, question: Int -> if ((lesson + question) % 3 == 0) -1 else (question * 3 + lesson) % 4 }
        val filled = sheet(answers = answers, number = "04172", booklet = 1, heavy = true)
        val sections = ManualAnswerKeyBuilder.sections(document, template)

        listOf(0.0, 5.0, -5.0).forEach { curl ->
            val photo = filled.photo(1300, 1700, TILTED, curl)
            val registration = requireNotNull(TaughtFormDetector(form, template).detect(photo).canonicalRegistration)
            val flat = warpGray(photo, registration.templateToImage, template.space.width.toInt(), template.space.height.toInt())
            val read = CanonicalBubbleReader(template).readCanonical(flat).questions.associateBy { it.questionId }
            sections.forEachIndexed { lesson, section ->
                section.questionIds.forEachIndexed { question, id ->
                    val expected = answers(lesson, question)
                    val result = read.getValue(id)
                    assertEquals("$curl $id", if (expected < 0) QuestionState.BLANK else QuestionState.MARKED, result.state)
                    assertEquals("$curl $id", if (expected < 0) null else "ABCD"[expected].toString(), result.selectedChoice)
                }
            }
            val grids = CanonicalMarkGridReader(template).readCanonical(flat)
            assertEquals("04172", grids.grid("number-1")?.value)
            assertEquals("B", grids.grid("booklet-1")?.value)
        }
    }

    @Test
    fun `another form or half a sheet is not read`() {
        val detector = TaughtFormDetector(form, DesignerTemplateCompiler.compile(document()))
        assertNull(detector.detect(otherSheet()).canonicalRegistration)
        // The last rows lie beyond the lower edge of the photo.
        val cut = sheet().photo(1200, 1250, STRAIGHT)
        assertNull(detector.detect(cut).canonicalRegistration)
    }

    private fun otherSheet(): GrayImage {
        val painter = SheetPainter(900, 1270, 9)
        painter.text("BASKA KURUM", 300, 60, 5)
        painter.box(60, 150, 840, 180)
        for (lesson in 0 until 4) {
            painter.text("DERS", 90 + lesson * 200, 200)
            for (question in 0 until 30) for (choice in 0 until 5) painter.bubble(90.0 + lesson * 200 + choice * 28, 260.0 + question * 30, false)
        }
        return painter.photo(1200, 1600, STRAIGHT)
    }

    @Test
    fun `a small blurred picture gives the same form`() {
        // As a picture from the web: the sheet is only 560 pixels wide.
        val corners = listOf(0.0 to 0.0, 560.0 to 0.0, 560.0 to 790.0, 0.0 to 790.0)
        val learned = FormTeacher.learn(sheet().photo(560, 790, corners), SheetPainter.corners(corners)).form
        val areas = TaughtFormSuggestions.of(learned, listOf(BOOKLET_WORD))

        assertEquals(listOf(4 to 20, 4 to 20, 4 to 20), areas.filter { it.kind == TaughtAreaKind.LESSON }.map { it.grid.columns.size to it.grid.rows.size })
        assertEquals(5, areas.single { it.kind == TaughtAreaKind.NUMBER }.digitCount)
        assertEquals(1.0, learned.bubbleShape, 0.06)
    }

    @Test
    fun `bubbles are laid over pale print inside a rough frame`() {
        val learned = FormTeacher.learn(blank, SheetPainter.corners(STRAIGHT))
        // An eighth of the ink is left: too little for the search.
        val pale = GrayImage(learned.sheet.width, learned.sheet.height, ByteArray(learned.sheet.pixels.size) { (232 - (232 - (learned.sheet.pixels[it].toInt() and 0xFF)) / 8).toByte() })
        val number = TaughtFormSuggestions.of(form).single { it.kind == TaughtAreaKind.NUMBER }.grid
        val lattice = BubbleLattice(pale, number.left - 18, number.top - 7, number.right + 13, number.bottom + 19)
        val found = lattice.best(form)

        assertEquals(5 to 10, found.columns.size to found.rows.size)
        number.columns.zip(found.columns).forEach { (expected, place) -> assertEquals(expected, place, 3.0) }
        number.rows.zip(found.rows).forEach { (expected, place) -> assertEquals(expected, place, 3.0) }
        assertEquals(4 to 9, lattice.with(4, 9).let { it.columns.size to it.rows.size })
    }

    @Test
    fun `bubbles added by hand become part of the form`() {
        val grid = TaughtFormSuggestions.of(form).first().grid
        assertTrue(form.including(listOf(grid)) === form)

        val without = TaughtForm(form.space, form.picture, form.solids, form.bubbles.filterNot { it.x in grid.left - 1..grid.right + 1 && it.y in grid.top - 1..grid.bottom + 1 }, form.bubbleShape)
        val completed = without.including(listOf(grid))
        assertEquals(form.bubbles.size, completed.bubbles.size)
        val found = TaughtFormSuggestions.gridAt(completed, grid.left, grid.rows[7])
        assertEquals(4 to 20, found?.let { it.columns.size to it.rows.size })
    }

    @Test
    fun `the form survives saving and can be changed later`() {
        val document = document()
        val stored = DesignerDocumentCodec.decode(DesignerDocumentCodec.encode(document))
        assertEquals(document, stored)
        assertTrue(TemplateReadabilityAnalyzer.analyze(stored).canSave)
        assertEquals(5, TaughtFormDocuments.areasOf(stored).size)

        // Only the first twelve questions of a lesson are used; the other rows can be added again.
        val shorter = TaughtFormDocuments.areasOf(stored).map { if (it.name == "Matematik") it.copy(questionCount = 12) else it }
        val changed = TaughtFormDocuments.document(form, shorter, stored.id, stored.name)
        val area = TaughtFormDocuments.areasOf(changed).single { it.name == "Matematik" }
        assertEquals(12, area.questionCount)
        assertEquals(20, area.grid.rows.size)
    }

    @Test
    fun `a lesson printed in two columns is counted on`() {
        val areas = TaughtFormSuggestions.of(form).filter { it.kind == TaughtAreaKind.LESSON }
        val document = TaughtFormDocuments.document(form, listOf(areas[0].copy(name = "Matematik"), areas[1].copy(name = "matematik "), areas[2].copy(name = "Fen")), "taught-2", "İki sütun")
        val sections = ManualAnswerKeyBuilder.sections(document, DesignerTemplateCompiler.compile(document))
        assertEquals(listOf("Matematik" to 40, "Fen" to 20), sections.map { it.label to it.questionIds.size })
        assertEquals(40, sections.first().questionIds.toSet().size)
        assertEquals(3, TaughtFormDocuments.areasOf(document).size)
    }

    @Test
    fun `a frame or a tap finds the bubbles below it`() {
        val lesson = TaughtFormSuggestions.of(form).first { it.kind == TaughtAreaKind.LESSON }.grid
        assertEquals(lesson, TaughtFormSuggestions.gridAt(form, lesson.left + 4, lesson.rows[7] - 5))
        assertNull(TaughtFormSuggestions.gridAt(form, lesson.right + 60, lesson.rows[7]))
        val upper = TaughtFormSuggestions.gridIn(form, lesson.left - 12, lesson.top - 12, lesson.right + 12, lesson.rows[9] + 12)
        assertEquals(4 to 10, upper?.let { it.columns.size to it.rows.size })
        assertNotNull(TaughtArea(TaughtAreaKind.NUMBER, "Öğrenci no", lesson).problem())
        assertTrue(TaughtArea(TaughtAreaKind.LESSON, "a", lesson).overlaps(TaughtArea(TaughtAreaKind.LESSON, "b", requireNotNull(upper))))
        assertFalse(document().components.isEmpty())
    }

    private companion object {
        const val LESSONS = 3
        val BOOKLET_WORD = PrintedWord("KİTAPÇIK", 80.0, 285.0, 240.0, 310.0)
        val STRAIGHT = listOf(110.0 to 90.0, 1080.0 to 105.0, 1095.0 to 1490.0, 95.0 to 1480.0)
        val TILTED = listOf(230.0 to 120.0, 1130.0 to 200.0, 1190.0 to 1560.0, 90.0 to 1480.0)
        val TURNED = listOf(1180.0 to 1600.0, 170.0 to 1560.0, 200.0 to 130.0, 1150.0 to 160.0)
    }
}

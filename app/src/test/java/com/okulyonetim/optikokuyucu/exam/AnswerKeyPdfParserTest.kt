package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.omr.designer.DesignerTemplateCompiler
import com.okulyonetim.optikokuyucu.omr.designer.PrintedFormDocuments
import com.okulyonetim.optikokuyucu.omr.scoring.ManualAnswerKeyBuilder
import com.okulyonetim.optikokuyucu.omr.scoring.ManualAnswerSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pages below have the layout of a real publisher file; the answers are invented. */
class AnswerKeyPdfParserTest {
    private val form = PrintedFormDocuments.zafer()
    private val sections = ManualAnswerKeyBuilder.sections(form, DesignerTemplateCompiler.compile(form))

    @Test
    fun `both booklets on one page go to the right lessons`() {
        val first = key(15, 15, 15, 10, 10, 10, shift = 0)
        val second = key(15, 15, 15, 10, 10, 10, shift = 1)
        val file = AnswerKeyPdfParser.parse(page("A", first, top = 80f) + page("B", second, top = 440f), sections)

        assertEquals(listOf("A", "B"), file.booklets.map { it.booklet })
        assertEquals(expected(first), file.booklets[0].answers)
        assertEquals(expected(second), file.booklets[1].answers)
        assertEquals(75, file.booklets[0].answers.size)
        assertEquals(5, file.grade)
        assertEquals(emptyList<String>(), file.lessonsWithoutAnswers + file.gaps)
        assertEquals(file.booklets, file.forBooklets(listOf("A", "B"), "A"))
        assertNull(file.warningFor(listOf("5-A", "5-B")))
        assertTrue(file.warningFor(listOf("6-A")).orEmpty().startsWith("Dosya 5. sınıf için"))
    }

    @Test
    fun `booklets on separate pages and full columns are read`() {
        val first = key(20, 20, 20, 10, 10, 10, shift = 2)
        val second = key(20, 20, 20, 10, 10, 10, shift = 3)
        val file = AnswerKeyPdfParser.parse(page("A", first) + page("B", second, page = 2), sections)

        assertEquals(listOf(expected(first), expected(second)), file.booklets.map { it.answers })
    }

    @Test
    fun `a short row belongs to the columns it stands under`() {
        // The ten-question lessons come first, so rows 11-15 start in the middle of the table.
        val columns = listOf(
            listOf("DİN", "KÜLTÜRÜ") to answers(10, 0), listOf("İNGİLİZCE") to answers(10, 1),
            listOf("TÜRKÇE") to answers(15, 2), listOf("MATEMATİK") to answers(15, 3)
        )
        val file = AnswerKeyPdfParser.parse(table(columns, top = 100f), sections)

        assertEquals(null, file.booklets.single().booklet)
        assertEquals(columns[2].second, (1..15).map { file.booklets.single().answers["turkce:$it"] })
        assertEquals(columns[3].second, (1..15).map { file.booklets.single().answers["matematik:$it"] })
        assertEquals(listOf("T.C. İnkılap Tarihi", "Fen Bilimleri").size, file.lessonsWithoutAnswers.size)
        assertEquals("B", file.forBooklets(listOf("A", "B"), "B").single().booklet)
    }

    @Test
    fun `a cancelled question is reported and gets no answer`() {
        val words = table(listOf(listOf("TÜRKÇE") to listOf("A", "İPTAL", "C"), listOf("MATEMATİK") to listOf("B", "B", "D")), top = 100f)
        val file = AnswerKeyPdfParser.parse(words, sections)

        assertEquals(setOf("turkce:1", "turkce:3", "matematik:1", "matematik:2", "matematik:3"), file.booklets.single().answers.keys)
        assertEquals(1, file.gaps.size)
        assertTrue(file.warningFor(emptyList()).orEmpty().contains("Türkçe 2"))
    }

    @Test
    fun `a form that is too small or lacks the lesson is refused with the reason`() {
        val small = sections.map { if (it.id == sections.first().id) it.copy(questionIds = it.questionIds.take(15)) else it }
        val full = page("A", key(20, 20, 20, 10, 10, 10, shift = 0))
        assertTrue(failure { AnswerKeyPdfParser.parse(full, small) }.contains("dosyada 20, formda 15 soru"))

        val noLanguage = sections.filterNot { it.questionIds.first().startsWith("ingilizce") }
        assertTrue(failure { AnswerKeyPdfParser.parse(full, noLanguage) }.contains("\"İNGİLİZCE\" dersi formda yok"))
    }

    @Test
    fun `files without a usable table explain themselves`() {
        assertTrue(failure { AnswerKeyPdfParser.parse(emptyList(), sections) }.contains("okunabilir yazı bulunamadı"))
        val letter = listOf(word("Sayın", 50f, 80f), word("veli", 90f, 80f), word("1", 300f, 800f))
        assertTrue(failure { AnswerKeyPdfParser.parse(letter, sections) }.contains("cevap anahtarı bulunamadı"))
    }

    @Test
    fun `booklets must be known when there is more than one table`() {
        val twice = page("A", key(20, 20, 20, 10, 10, 10, shift = 0)) + page("A", key(20, 20, 20, 10, 10, 10, shift = 1), page = 2)
        assertTrue(failure { AnswerKeyPdfParser.parse(twice, sections) }.contains("birden fazla cevap listesi"))

        val two = AnswerKeyPdfParser.parse(
            page("A", key(20, 20, 20, 10, 10, 10, shift = 0)) + page("C", key(20, 20, 20, 10, 10, 10, shift = 1), page = 2), sections
        )
        assertTrue(failure { two.forBooklets(listOf("A", "B"), "A") }.contains("C kitapçığı formda yok"))
        assertTrue(failure { two.forBooklets(emptyList(), null) }.contains("kitapçık türü alanı yok"))
    }

    @Test
    fun `a single lesson needs no heading`() {
        val only = listOf(ManualAnswerSection("s", "Fizik", (1..10).map { "$it" }, setOf("A", "B", "C", "D", "E")))
        val file = AnswerKeyPdfParser.parse(table(listOf(listOf("CEVAP") to answers(10, 0)), top = 90f), only)

        assertEquals((1..10).associate { "$it" to answers(10, 0)[it - 1] }, file.forBooklets(emptyList(), null).single().answers)
    }

    private fun failure(block: () -> Unit): String =
        assertThrows(IllegalArgumentException::class.java) { block() }.message.orEmpty()

    /** Column order of the file: Türkçe, Matematik, Fen, Sosyal, Din, İngilizce. */
    private fun key(vararg counts: Int, shift: Int): List<List<String>> =
        counts.mapIndexed { column, count -> answers(count, shift + column) }

    private fun answers(count: Int, shift: Int) = List(count) { "ABCD"[(it * 3 + it / 4 + shift) % 4].toString() }

    private fun expected(key: List<List<String>>): Map<String, String> =
        listOf("turkce", "matematik", "fen", "inkilap", "din", "ingilizce")
            .flatMapIndexed { column, lesson -> key[column].mapIndexed { index, choice -> "$lesson:${index + 1}" to choice } }
            .toMap()

    private fun page(booklet: String, key: List<List<String>>, page: Int = 1, top: Float = 80f): List<PdfWord> = listOf(
        word("5.", 170f, top + 19, page), word("SINIF", 185f, top + 19, page), word("SÜREÇ", 220f, top + 19, page),
        word("DEĞERLENDİRME", 260f, top + 19, page), word("SINAVI", 370f, top + 19, page), word("1", 415f, top + 19, page),
        word(booklet, 206f, top + 36, page), word("KİTAPÇIĞI", 216f, top + 36, page), word("YANIT", 290f, top + 36, page),
        word("ANAHTARI", 330f, top + 36, page),
        word("SORU", 58f, top + 64, page), word("NO", 64f, top + 75, page),
        word("TÜRKÇE", 102f, top + 69, page), word("MATEMATİK", 165f, top + 69, page),
        word("FEN", 256f, top + 64, page), word("BİLİMLERİ", 243f, top + 77, page),
        word("SOSYAL", 325f, top + 64, page), word("BİLGİLER", 321f, top + 77, page),
        word("DİN", 390f, top + 64, page), word("KÜLTÜRÜ", 408f, top + 64, page), word("VE", 455f, top + 64, page),
        word("AHLAK", 393f, top + 77, page), word("BİLGİSİ", 425f, top + 77, page), word("İNGİLİZCE", 480f, top + 69, page)
    ) + rows(key, listOf(121f, 192f, 265f, 342f, 426f, 502f), top + 93, page)

    private fun table(columns: List<Pair<List<String>, List<String>>>, top: Float): List<PdfWord> {
        val centers = columns.indices.map { 130f + it * 90f }
        return columns.flatMapIndexed { index, (title, _) ->
            title.mapIndexed { line, text -> word(text, centers[index] - text.length * 3f, top + line * 11f) }
        } + rows(columns.map { it.second }, centers, top + 40, 1)
    }

    private fun rows(key: List<List<String>>, centers: List<Float>, top: Float, page: Int): List<PdfWord> =
        (0 until key.maxOf { it.size }).flatMap { row ->
            listOf(word("${row + 1}", 69f, top + row * 16, page)) + key.mapIndexedNotNull { column, answers ->
                answers.getOrNull(row)?.let { word(it, centers[column] - it.length * 3f, top + row * 16, page) }
            }
        }

    private fun word(text: String, left: Float, baseline: Float, page: Int = 1) =
        PdfWord(text, page, left, left + text.length * 6f, baseline)
}

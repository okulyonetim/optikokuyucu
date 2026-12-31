package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.omr.designer.DesignerTemplateCompiler
import com.okulyonetim.optikokuyucu.omr.designer.PrintedFormDocuments
import com.okulyonetim.optikokuyucu.omr.scoring.ManualAnswerKeyBuilder
import kotlin.math.tan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Other ways in which publishers print their keys; all answers are invented. */
class AnswerKeyLayoutsTest {
    private val form = PrintedFormDocuments.zafer()
    private val sections = ManualAnswerKeyBuilder.sections(form, DesignerTemplateCompiler.compile(form))
    private val lessons = listOf("TÜRKÇE" to "turkce", "MATEMATİK" to "matematik", "FEN BİLİMLERİ" to "fen")
    private val page = mutableListOf<PdfWord>()

    private fun put(text: String, x: Float, y: Float, sheet: Int = 1) {
        var left = x
        text.split(' ').forEach { word ->
            if (word.isNotEmpty()) page += PdfWord(word, sheet, left, left + word.length * 5f, y)
            left += word.length * 5f + 2.5f
        }
    }

    private fun answers(lesson: Int, count: Int, booklet: Int = 0): String =
        List(count) { "ABCD"[(it * 3 + it / 4 + lesson + booklet * 2) % 4] }.joinToString("")

    private fun read(scanned: Boolean = false) = AnswerKeyPdfParser.parse(page, sections, scanned)

    private fun expected(count: Int, booklet: Int = 0): Map<String, String> = lessons.flatMapIndexed { index, (_, id) ->
        answers(index, count, booklet).mapIndexed { row, letter -> "$id:${row + 1}" to letter.toString() }
    }.toMap()

    @Test
    fun `every lesson with its own numbers beside the next one`() {
        listOf("A", "B").forEachIndexed { booklet, letter ->
            val sheet = booklet + 1
            put("TÜRKİYE GENELİ DENEME SINAVI", 180f, 40f, sheet)
            put("$letter KİTAPÇIĞI CEVAP ANAHTARI", 200f, 60f, sheet)
            lessons.forEachIndexed { index, (name, _) ->
                put(name, 60f + index * 150, 90f, sheet)
                answers(index, 15, booklet).forEachIndexed { row, choice ->
                    put("${row + 1}", 66f + index * 150, 110f + row * 14, sheet)
                    put("$choice", 90f + index * 150, 110f + row * 14, sheet)
                }
            }
        }
        assertEquals(listOf(PdfBookletAnswers("A", expected(15, 0)), PdfBookletAnswers("B", expected(15, 1))), read().booklets)
    }

    @Test
    fun `a lesson that goes on in the next column below one heading`() {
        lessons.forEachIndexed { index, (name, _) ->
            val top = 80f + index * 150
            // Centred above both columns.
            put(name, 110f, top)
            answers(index, 20).forEachIndexed { row, choice -> put("${row + 1}.$choice", 70f + row / 10 * 90, top + 16 + row % 10 * 12) }
        }
        assertEquals(expected(20), read().booklets.single().answers)
    }

    @Test
    fun `numbers that run on from lesson to lesson`() {
        var number = 0
        lessons.forEachIndexed { index, (name, _) ->
            put(name, 60f + index * 150, 90f)
            answers(index, 10).forEachIndexed { row, choice ->
                number += 1
                put("$number.", 66f + index * 150, 110f + row * 14)
                put("$choice", 90f + index * 150, 110f + row * 14)
            }
        }
        assertEquals(expected(10), read().booklets.single().answers)
    }

    @Test
    fun `a running list in lines`() {
        put("Kitapçık türü: B", 50f, 40f)
        lessons.forEachIndexed { index, (name, _) ->
            put(name, 50f, 70f + index * 60)
            answers(index, 20).chunked(8).forEachIndexed { line, part ->
                put(part.mapIndexed { place, choice -> "${line * 8 + place + 1}-$choice" }.joinToString(" "), 50f, 84f + index * 60 + line * 13)
            }
        }
        val file = read()
        assertEquals("B", file.booklets.single().booklet)
        assertEquals(expected(20), file.booklets.single().answers)
    }

    @Test
    fun `pairs without a space between them`() {
        lessons.forEachIndexed { index, (name, _) ->
            put("$name:", 50f, 70f + index * 20)
            put(answers(index, 10).mapIndexed { place, choice -> "${place + 1}.$choice" }.joinToString(","), 160f, 70f + index * 20)
        }
        assertEquals(expected(10), read().booklets.single().answers)
    }

    @Test
    fun `question numbers across the page`() {
        put("SORU", 40f, 60f)
        (0 until 20).forEach { put("${it + 1}", 160f + it * 20, 60f) }
        lessons.forEachIndexed { index, (name, _) ->
            put(name, 40f, 78f + index * 16)
            answers(index, 20).forEachIndexed { place, choice -> put("$choice", 160f + place * 20, 78f + index * 16) }
        }
        assertEquals(expected(20), read().booklets.single().answers)
    }

    @Test
    fun `groups of letters behind the name`() {
        lessons.forEachIndexed { index, (name, _) ->
            put(name, 40f, 78f + index * 16)
            put(answers(index, 20).chunked(5).joinToString(" "), 180f, 78f + index * 16)
        }
        assertEquals(expected(20), read().booklets.single().answers)
    }

    @Test
    fun `one column for each booklet`() {
        lessons.forEachIndexed { index, (name, _) ->
            val left = 50f + index * 170
            put(name, left + 30, 70f)
            put("NO", left, 86f)
            put("A", left + 40, 86f)
            put("B", left + 80, 86f)
            repeat(15) { row ->
                put("${row + 1}", left, 102f + row * 14)
                put("${answers(index, 15, 0)[row]}", left + 40, 102f + row * 14)
                put("${answers(index, 15, 1)[row]}", left + 80, 102f + row * 14)
            }
        }
        assertEquals(mapOf("A" to expected(15, 0), "B" to expected(15, 1)), read().booklets.associate { it.booklet to it.answers })
    }

    @Test
    fun `a description next to the answer is not an answer`() {
        lessons.forEachIndexed { index, (name, _) ->
            put(name, 250f, 60f, index + 1)
            put("SORU", 50f, 80f, index + 1)
            put("CEVAP", 95f, 80f, index + 1)
            answers(index, 10).forEachIndexed { row, choice ->
                put("${row + 1}", 58f, 96f + row * 15, index + 1)
                put("$choice", 108f, 96f + row * 15, index + 1)
                put(listOf("A bölgesindeki ögeleri bulur.", "2 basamaklı sayıları toplar.")[row % 2], 150f, 96f + row * 15, index + 1)
            }
        }
        assertEquals(expected(10), read().booklets.single().answers)
    }

    @Test
    fun `missing rows are never guessed`() {
        put("MATEMATİK", 60f, 80f)
        (6..15).forEach {
            put("$it", 66f, 40f + it * 14)
            put("A", 90f, 40f + it * 14)
        }
        val message = assertThrows(IllegalArgumentException::class.java) { read() }.message.orEmpty()
        assertTrue(message, message.contains("6. sorudan önceki"))
    }

    @Test
    fun `a scanned page is levelled and its numbers corrected`() {
        assertFalse(AnswerKeyPdfParser.hasAnswers(listOf(PdfWord("CEVAP", 1, 50f, 80f, 40f), PdfWord("ANAHTARI", 1, 85f, 130f, 40f))))
        lessons.forEachIndexed { index, (name, _) ->
            put(name, 60f + index * 150, 90f)
            answers(index, 20).forEachIndexed { row, choice ->
                // "l" for 1, a wrong 8, a number that was not seen at all, and one letter read as a digit.
                val number = when (row) { 0 -> "l"; 2 -> "8"; 6 -> ""; else -> "${row + 1}" }
                if (number.isNotEmpty()) put(number, 66f + index * 150, 110f + row * 14)
                put(if (index == 1 && row == 4) "8" else "$choice", 90f + index * 150, 110f + row * 14)
            }
        }
        val slope = tan(Math.toRadians(0.8)).toFloat()
        val tilted = page.map { it.copy(baseline = it.baseline + it.center * slope) }
        val file = AnswerKeyPdfParser.parse(tilted, sections, scanned = true)

        assertTrue(file.scanned)
        assertEquals(expected(20) - "matematik:5", file.booklets.single().answers)
        assertEquals(listOf("Matematik 5"), file.gaps)
        assertTrue(file.warningFor(emptyList()).orEmpty().startsWith("Dosya taranmış bir resim"))
    }

    /** Lesson names on the left, ten answers a line; [top] is where the booklet begins. */
    private fun lines(top: Float, booklet: Int) = lessons.forEachIndexed { index, (name, _) ->
        put(name, 40f, top + 30 + index * 50)
        answers(index, 20, booklet).forEachIndexed { row, choice -> put("${row + 1}-$choice", 170f + row % 10 * 38, top + 24 + index * 50 + row / 10 * 14) }
    }

    @Test
    fun `the booklet stands in brackets in the title`() {
        put("8. SINIF DENEME SINAVI - 8 (B) CEVAP ANAHTARI", 120f, 40f)
        lines(60f, 1)
        assertEquals(listOf(PdfBookletAnswers("B", expected(20, 1))), read().booklets)
    }

    @Test
    fun `the booklet is only a large letter in the corner`() {
        listOf("A", "B").forEachIndexed { booklet, letter ->
            val top = 30f + booklet * 300
            put("ÖRNEK DENEME SINAVI 1", 180f, top)
            page += PdfWord(letter, 1, 500f, 540f, top + 14, height = 46f)
            lines(top + 30, booklet)
        }
        page.replaceAll { if (it.height == 0f) it.copy(height = 9f) else it }
        val file = read()
        assertEquals(listOf(PdfBookletAnswers("A", expected(20, 0)), PdfBookletAnswers("B", expected(20, 1))), file.booklets)
        assertFalse(file.bookletsByOrder)
    }

    @Test
    fun `lists without booklet letters are taken in their order and the teacher is told`() {
        repeat(2) { booklet -> lines(60f + booklet * 300, booklet) }
        val file = read()
        assertEquals(listOf(PdfBookletAnswers("A", expected(20, 0)), PdfBookletAnswers("B", expected(20, 1))), file.booklets)
        assertTrue(file.warningFor(emptyList()).orEmpty().contains("sırayla A, B sayıldı"))
    }

    @Test
    fun `lists are not given to a booklet by order when a lesson is missing`() {
        lines(60f, 0)
        val second = page.size
        lines(360f, 1)
        // The heading of the second Türkçe list was not read.
        page.removeAt(second)
        val message = assertThrows(IllegalArgumentException::class.java) { read(scanned = true) }.message.orEmpty()
        assertTrue(message, message.contains("birden fazla cevap listesi"))
    }
}

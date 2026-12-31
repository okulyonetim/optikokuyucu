package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A small printed key with invented answers, and words the way text recognition gives them. */
class PictureKeyLettersTest {
    private val width = 1000
    private val height = 400
    private val pixels = ByteArray(width * height) { 238.toByte() }
    private val words = mutableListOf<PdfWord>()

    private fun glyph(char: Char, left: Int, top: Int) {
        GLYPHS.getValue(char).forEachIndexed { row, line ->
            line.forEachIndexed { column, dot ->
                if (dot == '#') for (y in 0 until DOT) for (x in 0 until DOT) pixels[(top + row * DOT + y) * width + left + column * DOT + x] = 60
            }
        }
    }

    /** "12. B" at one place; [read] is what the recognition made of it, null when it saw nothing. */
    private fun cell(number: Int, answer: Char, column: Int, top: Int, read: String?) {
        val left = 60 + column * 90
        var x = left
        "$number.".forEach { char ->
            glyph(char, x, top)
            x += if (char == '.') 3 * DOT else 6 * DOT
        }
        glyph(answer, x, top)
        if (read != null) words += PdfWord(read, 1, left.toFloat(), x + 5f * DOT, top + 3.5f * DOT, 7f * DOT)
    }

    private fun checked(): List<Pair<String, String>> {
        val noise = Random(4)
        val picture = GrayImage(width, height, ByteArray(pixels.size) { ((pixels[it].toInt() and 0xFF) + noise.nextInt(-9, 10)).toByte() })
        return PictureKeyLetters(picture).checked(words).sortedWith(compareBy({ it.baseline }, { it.left })).map { it.text }.chunked(2).map { it[0] to it[1] }
    }

    @Test
    fun `misread and missed answers are taken from the print`() {
        val answers = "DACBABCDBDBCADCADABC"
        answers.forEachIndexed { index, answer ->
            val read = when (index) {
                2, 13 -> null
                // A "D" taken for a zero, a "B" for an eight, and a wrong letter.
                0 -> "1.0"
                3 -> "4.8"
                16 -> "17.B"
                else -> "${index + 1}.$answer"
            }
            cell(index + 1, answer, index % 10, 60 + index / 10 * 60, read)
        }
        assertEquals(answers.mapIndexed { index, answer -> "${index + 1}" to "$answer" }, checked())
    }

    @Test
    fun `a sign like no other letter stays unreadable`() {
        val answers = "ABCDABCDAB"
        answers.forEachIndexed { index, answer -> cell(index + 1, if (index == 4) 'X' else answer, index, 60, "${index + 1}.${if (index == 4) 'A' else answer}") }
        repeat(10) { cell(it + 11, answers[it], it, 120, "${it + 11}.${answers[it]}") }
        val found = checked()
        assertEquals("5" to "#", found[4])
        assertEquals("11" to "A", found[10])
    }

    @Test
    fun `words of another page are left alone`() {
        words += listOf(PdfWord("CEVAP", 1, 50f, 120f, 40f), PdfWord("ANAHTARI", 1, 130f, 240f, 40f))
        assertTrue(PictureKeyLetters(GrayImage(width, height, pixels)).checked(words) == words)
    }

    private companion object {
        const val DOT = 3
        val GLYPHS = mapOf(
            'A' to " ### |#   #|#   #|#####|#   #|#   #|#   #", 'B' to "#### |#   #|#   #|#### |#   #|#   #|#### ",
            'C' to " ####|#    |#    |#    |#    |#    | ####", 'D' to "#### |#   #|#   #|#   #|#   #|#   #|#### ",
            'X' to "#   #|#   #| # # |  #  | # # |#   #|#   #", '.' to "  |  |  |  |  |##|##",
            '0' to " ### |#   #|#   #|#   #|#   #|#   #| ### ", '1' to "  #  | ##  |  #  |  #  |  #  |  #  | ### ",
            '2' to " ### |#   #|    #|  ## | #   |#    |#####", '3' to "#### |    #|    #| ### |    #|    #|#### ",
            '4' to "#  # |#  # |#  # |#####|   # |   # |   # ", '5' to "#####|#    |#### |    #|    #|#   #| ### ",
            '6' to " ### |#    |#    |#### |#   #|#   #| ### ", '7' to "#####|    #|   # |  #  |  #  |  #  |  #  ",
            '8' to " ### |#   #|#   #| ### |#   #|#   #| ### ", '9' to " ### |#   #|#   #| ####|    #|    #| ### "
        ).mapValues { it.value.split('|') }
    }
}

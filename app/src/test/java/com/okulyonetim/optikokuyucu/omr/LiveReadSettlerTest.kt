package com.okulyonetim.optikokuyucu.omr

import com.okulyonetim.optikokuyucu.omr.bubble.BubbleReadResult
import com.okulyonetim.optikokuyucu.omr.bubble.QuestionRead
import com.okulyonetim.optikokuyucu.omr.bubble.QuestionState
import com.okulyonetim.optikokuyucu.omr.live.LiveReadSettler
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkColumnRead
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkColumnState
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkGridRead
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkGridReadResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LiveReadSettlerTest {
    private val settler = LiveReadSettler()

    /** One letter for each question: "-" is empty and "?" a faint B. */
    private fun answers(text: String) = BubbleReadResult(text.mapIndexed { index, char ->
        val state = when (char) { '-' -> QuestionState.BLANK; '?' -> QuestionState.SUSPICIOUS; else -> QuestionState.MARKED }
        val choice = when (char) { '-' -> null; '?' -> "B"; else -> "$char" }
        QuestionRead("q$index", state, choice, 0.8, "ABCD".associate { "$it" to if ("$it" == choice) 0.3 else 0.02 })
    })

    private fun number(digit: String?) = MarkGridReadResult(listOf(MarkGridRead("no", listOf(
        MarkColumnRead("1", if (digit == null) MarkColumnState.BLANK else MarkColumnState.MARKED, digit, 0.8, mapOf("7" to 0.1, "8" to if (digit == null) 0.0 else 0.3))
    ))))

    private fun offer(vararg frames: String, digit: (Int) -> String? = { "8" }) =
        frames.mapIndexed { index, text -> settler.offer(answers(text), number(digit(index))) }.last()

    @Test
    fun `a mark that keeps changing is left to the teacher and the rest is read`() {
        val (bubbles, grids) = requireNotNull(offer("AB-C-", "AB?C-", "AB-C-", "AB?C-", "AB-C-", "AB?C-", "AB-C-", "AB?C-"))
        assertEquals(listOf("A", "B", "B", "C", null), bubbles.questions.map { it.selectedChoice })
        assertEquals(QuestionState.SUSPICIOUS, bubbles.questions[2].state)
        assertEquals(listOf(0, 1, 3), bubbles.questions.indices.filter { bubbles.questions[it].state == QuestionState.MARKED })
        assertEquals("8", grids.grids.single().value)
    }

    @Test
    fun `a single different frame does not count`() {
        val (bubbles, _) = requireNotNull(offer("A-", "A-", "A?", "A-", "A-", "A-", "A-", "A-"))
        assertEquals(QuestionState.BLANK, bubbles.questions[1].state)
    }

    @Test
    fun `two different answers are never settled by the majority`() {
        val (bubbles, _) = requireNotNull(offer("A", "A", "C", "A", "A", "A", "A", "A"))
        assertEquals(QuestionState.SUSPICIOUS, bubbles.questions.single().state)
    }

    @Test
    fun `a digit that comes and goes makes the number unreadable`() {
        val (_, grids) = requireNotNull(offer(*Array(8) { "A" }, digit = { if (it % 2 == 0) "8" else null }))
        assertNull(grids.grids.single().value)
        assertEquals(MarkColumnState.SUSPICIOUS, grids.grids.single().columns.single().state)
    }

    @Test
    fun `nothing is settled early or while the sheet changes`() {
        assertNull(offer("AB-C-", "AB?C-", "AB-C-"))
        settler.reset()
        assertNull(offer("ABCDA", "ABCDA", "ABCDA", "ABCDA", "BCDAB", "BCDAB", "BCDAB", "BCDAB"))
        // Once only the new sheet is left, it is read.
        assertNotNull(offer("BCDAB", "BCDAB", "BCDAB", "BCDAB"))
    }
}

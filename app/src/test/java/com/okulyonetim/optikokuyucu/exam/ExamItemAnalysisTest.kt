package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswer
import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExamItemAnalysisTest {
    private val key = mapOf("1" to "A", "2" to "B", "3" to "A")

    private fun marked(question: String, choice: String) =
        RecordedAnswer(question, RecordedAnswerState.MARKED, choice, 1.0, emptyMap())

    private fun state(question: String, state: RecordedAnswerState) =
        RecordedAnswer(question, state, null, 1.0, emptyMap())

    private fun paper(vararg answers: RecordedAnswer) = AnalyzedPaper(answers.toList(), key)

    @Test
    fun `counts correct wrong blank and double per question`() {
        val stats = ExamItemAnalysis.analyze(
            listOf(
                paper(marked("1", "A"), marked("2", "C")),
                paper(marked("1", "B"), state("2", RecordedAnswerState.BLANK)),
                paper(state("1", RecordedAnswerState.DOUBLE_MARK), marked("2", "B"))
            )
        )
        val q1 = stats.first { it.questionId == "1" }
        assertEquals(1, q1.correct)
        assertEquals(1, q1.wrong)
        assertEquals(1, q1.doubleMark)
        assertEquals(3, q1.evaluated)
        assertEquals(1.0 / 3.0, q1.correctRate, 1e-9)
        val q2 = stats.first { it.questionId == "2" }
        assertEquals(listOf("C" to 1), q2.wrongChoiceCounts)
    }

    @Test
    fun `suspicious reads and questions without a key are ignored`() {
        val stats = ExamItemAnalysis.analyze(
            listOf(paper(state("1", RecordedAnswerState.SUSPICIOUS), marked("9", "A")))
        )
        assertTrue(stats.isEmpty())
    }

    @Test
    fun `most chosen distractor comes first`() {
        val papers = listOf("C", "C", "D").map { paper(marked("1", it)) }
        val q1 = ExamItemAnalysis.analyze(papers).single()
        assertEquals(listOf("C" to 2, "D" to 1), q1.wrongChoiceCounts)
    }

    @Test
    fun `discrimination is unavailable with too few papers`() {
        val stats = ExamItemAnalysis.analyze(listOf(paper(marked("1", "A")), paper(marked("1", "B"))))
        assertNull(stats.single().discrimination)
        assertTrue(!stats.single().needsReview)
    }

    @Test
    fun `strong students answering better gives positive discrimination`() {
        // 10 kâğıt: ilk 5 iki soruyu da doğru, son 5 ikisini de yanlış yapıyor.
        val strong = List(5) { paper(marked("1", "A"), marked("2", "B")) }
        val weak = List(5) { paper(marked("1", "C"), marked("2", "C")) }
        val stats = ExamItemAnalysis.analyze(strong + weak)
        stats.forEach {
            assertNotNull(it.discrimination)
            assertEquals(1.0, it.discrimination!!, 1e-9)
            assertTrue(!it.needsReview)
        }
    }

    @Test
    fun `question the weak group gets right is flagged for review`() {
        // 1. soru: güçlü grup yanlış, zayıf grup doğru. 2. soru: normal.
        val strong = List(5) { paper(marked("1", "C"), marked("2", "B"), marked("3", "A")) }
        val weak = List(5) { paper(marked("1", "A"), marked("2", "C")) }
        val stats = ExamItemAnalysis.analyze(strong + weak)
        val q1 = stats.first { it.questionId == "1" }
        assertEquals(-1.0, q1.discrimination!!, 1e-9)
        assertTrue(q1.needsReview)
    }
}

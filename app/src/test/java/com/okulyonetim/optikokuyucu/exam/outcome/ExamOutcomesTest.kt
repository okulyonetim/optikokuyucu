package com.okulyonetim.optikokuyucu.exam.outcome

import com.okulyonetim.optikokuyucu.exam.ExamFactory
import com.okulyonetim.optikokuyucu.exam.ExamPaperLink
import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswer
import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswerState
import com.okulyonetim.optikokuyucu.omr.results.ScanRecord
import com.okulyonetim.optikokuyucu.omr.results.ScanSource
import com.okulyonetim.optikokuyucu.omr.scoring.AnswerKey
import com.okulyonetim.optikokuyucu.omr.scoring.AnswerKeySource
import com.okulyonetim.optikokuyucu.omr.scoring.StoredAnswerKey
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSelection
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExamOutcomesTest {
    private val ids = (1..6).map { "mat:$it" }
    private val numberOf: (String) -> String = { it.substringAfter(':') }

    @Test
    fun `numbered lines, ranges and wrapped lines are assigned to their questions`() {
        val text = """
            1) M.8.1.2.1 Üslü ifadeler
            2-3. Kareköklü
            ifadeler
            5 - Olasılık
        """.trimIndent()

        assertEquals(
            mapOf(
                "mat:1" to "M.8.1.2.1 Üslü ifadeler",
                "mat:2" to "Kareköklü ifadeler",
                "mat:3" to "Kareköklü ifadeler",
                "mat:5" to "Olasılık"
            ),
            OutcomeText.parse(text, ids, numberOf)
        )
    }

    @Test
    fun `a list without numbers is assigned in order`() {
        assertEquals(
            mapOf("mat:1" to "M.8.1.1.1 Çarpanlar", "mat:2" to "Üslü ifadeler"),
            OutcomeText.parse("M.8.1.1.1 Çarpanlar\n\nÜslü ifadeler", ids, numberOf)
        )
    }

    @Test
    fun `formatted text is read back unchanged`() {
        val outcomes = mapOf("mat:1" to "8. sınıf tekrar", "mat:4" to "M.8.2 Veri")

        assertEquals(outcomes, OutcomeText.parse(OutcomeText.format(ids, outcomes, numberOf), ids, numberOf))
    }

    @Test
    fun `stored outcomes keep booklets apart`() {
        val outcomes = ExamOutcomes("exam")
            .with("A", mapOf("1" to " Üslü   ifadeler ", "2" to " "))
            .with("B", mapOf("2" to "Üslü ifadeler"))

        val decoded = ExamOutcomesCodec.decode(ExamOutcomesCodec.encode(outcomes))

        assertEquals(outcomes, decoded)
        assertEquals(mapOf("1" to "Üslü ifadeler"), decoded.of("A"))
        assertTrue(decoded.of(null).isEmpty())
        assertTrue(outcomes.with("A", emptyMap()).with("B", emptyMap()).isEmpty)
    }

    @Test
    fun `report combines booklets, skips unclear marks and lists the weakest outcome first`() {
        val exam = ExamFactory.create(
            name = "Deneme",
            schoolName = "Okul",
            templateSelection = ActiveTemplateSelection(ActiveTemplateSource.DESIGNER_DOCUMENT, "form", 1),
            examDateEpochDay = 1L,
            id = "exam",
            createdAtEpochMs = 1L
        ).copy(
            papers = listOf(
                ExamPaperLink("s1", "ALİ", "5-A", "1", linkedAtEpochMs = 1L),
                ExamPaperLink("s2", "AYŞE", "5-B", "2", linkedAtEpochMs = 1L)
            )
        )
        fun record(id: String, vararg choices: String?) = ScanRecord(
            id, "form", 1, 1L, ScanSource.LIVE_CAMERA, 1, 1, null, null, 1.0,
            choices.mapIndexed { index, choice ->
                val state = when (choice) {
                    null -> RecordedAnswerState.BLANK
                    "?" -> RecordedAnswerState.SUSPICIOUS
                    else -> RecordedAnswerState.MARKED
                }
                RecordedAnswer("${index + 1}", state, choice?.takeIf { it != "?" }, 0.9, emptyMap())
            },
            emptyList()
        )
        val key = StoredAnswerKey(
            AnswerKey("form", 1, mapOf("1" to "A", "2" to "B", "3" to "C")),
            source = AnswerKeySource.MANUAL,
            examId = "exam"
        )
        val outcomes = ExamOutcomes("exam").with(null, mapOf("1" to "Toplama", "2" to "TOPLAMA", "3" to "Bölme"))
        val records = listOf(record("s1", "A", "B", "D"), record("s2", "A", "?", null))

        val all = OutcomeReport.build(exam, records, listOf(key), outcomes)
        val onlyFirstClass = OutcomeReport.build(exam, records, listOf(key), outcomes, className = "5-A")

        assertEquals(listOf("Bölme", "Toplama"), all.map { it.outcome })
        assertTrue(all[0].isMissing)
        assertEquals(0 to 2, all[0].correct to all[0].answered)
        assertFalse(all[1].isMissing)
        assertEquals(3 to 3, all[1].correct to all[1].answered)
        assertEquals(listOf("1", "2"), all[1].questions)
        assertEquals(2, onlyFirstClass[1].answered)
    }
}

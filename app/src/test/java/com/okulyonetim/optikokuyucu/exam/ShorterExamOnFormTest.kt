package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.omr.designer.DesignerTemplateCompiler
import com.okulyonetim.optikokuyucu.omr.designer.PrintedFormDocuments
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
import org.junit.Assert.assertTrue
import org.junit.Test

/** Grades 5 and 6 answer 75 questions on a sheet that is printed for 90. */
class ShorterExamOnFormTest {
    private val form = PrintedFormDocuments.zafer()
    private val template = DesignerTemplateCompiler.compile(form)
    private val asked = mapOf("turkce" to 15, "inkilap" to 10, "din" to 10, "ingilizce" to 10, "matematik" to 15, "fen" to 15)
    private val short = asked.flatMap { (lesson, count) -> (1..count).map { "$lesson:$it" } }

    @Test
    fun `the unused rows do not hold the paper back and are not counted`() {
        val row = report(ExamScoringType.NORMAL, short, correct = 60).rows.single()

        assertEquals(ExamReportRowStatus.SCORED, row.status)
        assertEquals(listOf(60, 0, 15, 0, 0), listOf(row.correct, row.wrong, row.blank, row.noKey, row.suspicious))
        assertEquals(60.0, requireNotNull(row.net), 0.0001)
    }

    @Test
    fun `a normal exam with 75 questions is not taken for LGS`() {
        assertEquals(ExamScoringType.NORMAL, report(ExamScoringType.NORMAL, short, correct = 75).scoringType)
        assertEquals(ExamScoringType.LGS, report(ExamScoringType.NORMAL, template.bubbleRows.map { it.id }, correct = 90).scoringType)
    }

    @Test
    fun `a perfect short exam with LGS scoring reaches 500`() {
        val row = report(ExamScoringType.LGS, short, correct = 75).rows.single()

        assertEquals(500.0, requireNotNull(row.points), 0.0001)
        assertEquals(75.0, requireNotNull(row.net), 0.0001)
        assertTrue(row.scoreNote.contains("oranlanır"))
        assertEquals(187.8131, requireNotNull(report(ExamScoringType.LGS, short, correct = 0).rows.single().points), 0.0001)
    }

    /** Stray marks stand in every unused row; the right answer is always A. */
    private fun report(type: ExamScoringType, keyed: List<String>, correct: Int): ExamReport {
        val exam = ExamFactory.create(
            name = "Deneme", schoolName = "Okul",
            templateSelection = ActiveTemplateSelection(ActiveTemplateSource.DESIGNER_DOCUMENT, form.id, form.version),
            examDateEpochDay = 1L, id = "exam", createdAtEpochMs = 1L
        ).copy(scoringConfiguration = ExamScoringConfiguration.forType(type), papers = listOf(ExamPaperLink("scan", linkedAtEpochMs = 1L)))
        val right = keyed.take(correct).toSet()
        val record = ScanRecord(
            id = "scan", templateId = form.id, templateVersion = form.version, capturedAtEpochMs = 1L,
            source = ScanSource.LIVE_CAMERA, sourceWidth = 1000, sourceHeight = 1414, pageConfidence = 0.95,
            decisionConfidence = 0.9, elapsedMs = 1.0,
            answers = template.bubbleRows.map { row ->
                val state = when (row.id) {
                    in right -> RecordedAnswerState.MARKED
                    in keyed -> RecordedAnswerState.BLANK
                    else -> RecordedAnswerState.SUSPICIOUS
                }
                RecordedAnswer(row.id, state, "A".takeIf { state != RecordedAnswerState.BLANK }, 0.9, emptyMap())
            },
            markGrids = emptyList()
        )
        val key = StoredAnswerKey(
            answerKey = AnswerKey(form.id, form.version, keyed.associateWith { "A" }),
            createdAtEpochMs = 1L, source = AnswerKeySource.MANUAL, examId = "exam"
        )
        return ExamReportBuilder.build(exam, listOf(record), listOf(key), 1L, ExamLessonNames.from(exam, form))
    }
}

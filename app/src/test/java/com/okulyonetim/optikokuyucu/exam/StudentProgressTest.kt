package com.okulyonetim.optikokuyucu.exam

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
import org.junit.Test

class StudentProgressTest {
    /** Student "ali" answers [correct] of [questions] questions, one classmate answers all of them. */
    private fun result(day: Long, questions: Int, correct: Int, withKey: Boolean = true): Pair<Exam, Pair<ExamReport, ExamReportRow>> {
        val exam = ExamFactory.create(
            name = "Sınav $day",
            schoolName = "Okul",
            templateSelection = ActiveTemplateSelection(ActiveTemplateSource.DESIGNER_DOCUMENT, "form", 1),
            examDateEpochDay = day,
            id = "exam-$day",
            createdAtEpochMs = 1L
        ).copy(
            papers = listOf(
                ExamPaperLink("ali", "ALİ", "5-A", "1", linkedAtEpochMs = 1L),
                ExamPaperLink("can", "CAN", "5-A", "2", linkedAtEpochMs = 1L)
            )
        )
        fun record(id: String, right: Int) = ScanRecord(
            id, "form", 1, 1L, ScanSource.LIVE_CAMERA, 1, 1, null, null, 1.0,
            (1..questions).map { number ->
                RecordedAnswer(
                    "$number", RecordedAnswerState.MARKED, if (number <= right) "A" else "B", 0.9, emptyMap()
                )
            },
            emptyList()
        )
        val keys = if (!withKey) emptyList() else listOf(
            StoredAnswerKey(
                AnswerKey("form", 1, (1..questions).associate { "$it" to "A" }),
                source = AnswerKeySource.MANUAL,
                examId = exam.id
            )
        )
        val report = ExamReportBuilder.build(exam, listOf(record("ali", correct), record("can", questions)), keys)
        return exam to (report to report.rows.first { it.scanRecordId == "ali" })
    }

    @Test
    fun `exams of different length are compared by share of questions and ordered by date`() {
        val points = StudentProgress.build(
            listOf(result(day = 20, questions = 40, correct = 30), result(day = 10, questions = 10, correct = 5))
        )

        assertEquals(listOf("Sınav 10", "Sınav 20"), points.map { it.examName })
        assertEquals(listOf(50.0, 75.0), points.map { it.percent })
        assertEquals(listOf(75.0, 87.5), points.map { it.examAveragePercent })
    }

    @Test
    fun `an exam without an answer key adds no point`() {
        assertEquals(0, StudentProgress.build(listOf(result(10, 10, 5, withKey = false))).size)
    }
}

package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswer
import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswerState
import com.okulyonetim.optikokuyucu.omr.results.RecordedMarkColumn
import com.okulyonetim.optikokuyucu.omr.results.RecordedMarkGrid
import com.okulyonetim.optikokuyucu.omr.results.RecordedMarkState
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

class ExamReviewQueueTest {
    private val selection = ActiveTemplateSelection(ActiveTemplateSource.DESIGNER_DOCUMENT, "form", 1)
    private val complete = ExamPaperLink("ok", "ALİ", "5-A", "12", linkedAtEpochMs = 1L)

    private fun exam(vararg papers: ExamPaperLink) = ExamFactory.create(
        name = "Deneme",
        schoolName = "Okul",
        templateSelection = selection,
        examDateEpochDay = 1L,
        id = "exam",
        createdAtEpochMs = 1L
    ).copy(papers = papers.toList())

    private fun record(
        id: String,
        states: List<RecordedAnswerState>,
        booklet: RecordedMarkState? = null
    ) = ScanRecord(
        id = id,
        templateId = "form",
        templateVersion = 1,
        capturedAtEpochMs = 1L,
        source = ScanSource.LIVE_CAMERA,
        sourceWidth = 1,
        sourceHeight = 1,
        pageConfidence = null,
        decisionConfidence = null,
        elapsedMs = 1.0,
        answers = states.mapIndexed { index, state ->
            RecordedAnswer(
                "${index + 1}", state, "A".takeIf { state != RecordedAnswerState.DOUBLE_MARK }, 0.9, emptyMap()
            )
        },
        markGrids = booklet?.let {
            listOf(RecordedMarkGrid("booklet-1", listOf(RecordedMarkColumn("value", it, null, 1.0, emptyMap()))))
        }.orEmpty()
    )

    private fun key(booklet: String? = null) = StoredAnswerKey(
        AnswerKey("form", 1, mapOf("1" to "A", "2" to "A")),
        "booklet-1".takeIf { booklet != null },
        booklet,
        source = AnswerKeySource.MANUAL,
        examId = "exam"
    )

    private fun queue(exam: Exam, records: List<ScanRecord>, keys: List<StoredAnswerKey>) =
        ExamReviewQueue.build(exam, records, keys, ExamReportBuilder.build(exam, records, keys))

    @Test
    fun `a clean paper needs no attention`() {
        val records = listOf(record("ok", List(2) { RecordedAnswerState.MARKED }))

        assertTrue(queue(exam(complete), records, listOf(key())).isEmpty())
    }

    @Test
    fun `unclear marks and missing numbers come first and cannot be waved through`() {
        val double = complete.copy(scanRecordId = "double", studentNumber = "13", studentName = "AYŞE")
        val unclear = ExamPaperLink("unclear", linkedAtEpochMs = 1L)
        val records = listOf(
            record("double", listOf(RecordedAnswerState.DOUBLE_MARK, RecordedAnswerState.MARKED)),
            record("unclear", listOf(RecordedAnswerState.SUSPICIOUS, RecordedAnswerState.MARKED))
        )

        val items = queue(exam(double, unclear), records, listOf(key()))

        assertEquals(listOf("unclear", "double"), items.map { it.scanRecordId })
        assertFalse(items[0].canConfirm)
        assertEquals(listOf("Öğrenci numarası okunamadı", "1 şüpheli işaret"), items[0].reasons)
        assertTrue(items[1].canConfirm)
        assertEquals(listOf("1 soruda birden fazla işaret"), items[1].reasons)
    }

    @Test
    fun `an unreadable booklet is named as the reason instead of a missing key`() {
        val records = listOf(record("ok", List(2) { RecordedAnswerState.MARKED }, booklet = RecordedMarkState.BLANK))

        val items = queue(exam(complete), records, listOf(key("A"), key("B")))

        assertEquals(listOf("Kitapçık türü okunamadı"), items.single().reasons)
    }

    @Test
    fun `participants without a paper are listed in class order`() {
        val exam = exam(complete).copy(
            participants = listOf(
                ExamParticipant("30", "ZEHRA", "10-A"),
                ExamParticipant("12", "ALİ", "5-A"),
                ExamParticipant("15", "ŞULE", "5-A"),
                ExamParticipant("14", "ÇAĞLA", "5-A")
            )
        )

        assertEquals(
            listOf("ÇAĞLA", "ŞULE", "ZEHRA"),
            ExamPaperDeduplication.participantsWithoutPaper(exam).map { it.studentName }
        )
        assertEquals("1/4 okundu", ExamScanProgress.of(exam).label)
    }
}

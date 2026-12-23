package com.okulyonetim.optikokuyucu.exam.outcome

import com.okulyonetim.optikokuyucu.exam.Exam
import com.okulyonetim.optikokuyucu.exam.ExamPaperResolution
import com.okulyonetim.optikokuyucu.exam.questionDisplayNumber
import com.okulyonetim.optikokuyucu.exam.questionLessonPrefix
import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswerState
import com.okulyonetim.optikokuyucu.omr.results.ScanRecord
import com.okulyonetim.optikokuyucu.omr.scoring.AnswerKeyChoiceCodec
import com.okulyonetim.optikokuyucu.omr.scoring.StoredAnswerKey
import com.okulyonetim.optikokuyucu.text.TurkishText

data class OutcomeResult(
    val outcome: String,
    val lessonId: String?,
    /** "5" or, when the exam has booklets, "A5". */
    val questions: List<String>,
    val correct: Int,
    val answered: Int
) {
    val rate: Double get() = if (answered == 0) 0.0 else correct.toDouble() / answered
    val isMissing: Boolean get() = rate < MISSING_BELOW

    companion object {
        /** Below half correct the class has not reached the outcome. */
        const val MISSING_BELOW = 0.5
    }
}

object OutcomeReport {
    /** Weakest outcomes first. [className] limits the report to one class. */
    fun build(
        exam: Exam,
        records: List<ScanRecord>,
        answerKeys: List<StoredAnswerKey>,
        outcomes: ExamOutcomes,
        className: String? = null
    ): List<OutcomeResult> {
        val recordsById = records.associateBy { it.id }
        val results = LinkedHashMap<Pair<String?, String>, Accumulator>()
        exam.papers.forEach { link ->
            val record = recordsById[link.scanRecordId] ?: return@forEach
            if (className != null && ExamPaperResolution.metadata(link, record).className != className) return@forEach
            val key = ExamPaperResolution.answerKey(exam.id, link, record, answerKeys) ?: return@forEach
            val outcomeByQuestion = outcomes.of(key.variantValue)
            record.answers.forEach { answer ->
                val outcome = outcomeByQuestion[answer.questionId] ?: return@forEach
                val accepted = AnswerKeyChoiceCodec.decode(key.answerKey.answers[answer.questionId])
                // Unclear readings say nothing about what the student knows.
                if (accepted.isEmpty() || answer.state == RecordedAnswerState.SUSPICIOUS) return@forEach
                val lessonId = questionLessonPrefix(answer.questionId)
                val total = results.getOrPut(lessonId to TurkishText.searchKey(outcome)) {
                    Accumulator(outcome, lessonId)
                }
                total.questions += key.variantValue.orEmpty() + questionDisplayNumber(answer.questionId)
                total.answered += 1
                if (answer.state == RecordedAnswerState.MARKED && answer.selectedChoice in accepted) total.correct += 1
            }
        }
        return results.values
            .map { OutcomeResult(it.outcome, it.lessonId, it.questions.toList(), it.correct, it.answered) }
            .sortedWith(compareBy<OutcomeResult> { it.rate }.thenBy(TurkishText.ORDER) { it.outcome })
    }

    private class Accumulator(val outcome: String, val lessonId: String?) {
        val questions = linkedSetOf<String>()
        var correct = 0
        var answered = 0
    }
}

package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.omr.results.ScanRecord
import com.okulyonetim.optikokuyucu.omr.scoring.StoredAnswerKey

/**
 * Compatibility layer for exams created before scoring configuration was persisted reliably.
 *
 * A legacy exam may still be stored as NORMAL even though its scanned form is the canonical
 * 90-question LGS layout. We only promote NORMAL exams when one complete scan linked to that exam
 * matches the exact six-test LGS question distribution, keeping ordinary/custom exams untouched. The
 * lesson names typed on the form are respected: a form with Kimya or Coğrafya is not an LGS form.
 */
object ExamScoringInference {
    fun resolve(
        exam: Exam,
        records: List<ScanRecord>,
        lessonNames: ExamLessonNames = ExamLessonNames.Default,
        answerKeys: List<StoredAnswerKey> = emptyList()
    ): Exam {
        if (exam.scoringConfiguration.type != ExamScoringType.NORMAL) return exam

        val linkedScanIds = exam.papers.mapTo(hashSetOf()) { it.scanRecordId }
        if (linkedScanIds.isEmpty()) return exam

        val examKeys = answerKeys.filter { it.examId == exam.id }
        val looksLikeLgs = records.asSequence()
            .filter { it.id in linkedScanIds }
            .map { record ->
                // A 75-question exam on the 90-question form is no LGS exam.
                val ids = record.answers.map { it.questionId }
                val notAsked = examKeys
                    .filter { it.templateId == record.templateId && it.templateVersion == record.templateVersion }
                    .flatMapTo(hashSetOf()) { it.answerKey.questionsNotAsked(ids) }
                ids - notAsked
            }
            // The ids alone must fit as before; the names typed on the form may only rule an exam out.
            .any { ids ->
                OfficialTests.isLgsForm(ids, ExamLessonNames.Default) && OfficialTests.isLgsForm(ids, lessonNames)
            }
        if (!looksLikeLgs) return exam

        return exam.copy(
            scoringConfiguration = ExamScoringConfiguration.forType(ExamScoringType.LGS),
            wrongAnswerPolicy = WrongAnswerPolicy.THREE_WRONG_ONE_CORRECT
        )
    }
}

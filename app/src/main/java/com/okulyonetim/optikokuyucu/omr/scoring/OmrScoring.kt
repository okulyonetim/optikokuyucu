package com.okulyonetim.optikokuyucu.omr.scoring

import com.okulyonetim.optikokuyucu.omr.bubble.BubbleReadResult
import com.okulyonetim.optikokuyucu.omr.bubble.QuestionState
import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswerState
import com.okulyonetim.optikokuyucu.omr.results.ScanRecord

data class AnswerKey(
    val templateId: String,
    val templateVersion: Int,
    val answers: Map<String, String>
) {
    init {
        require(templateId.isNotBlank())
        require(templateVersion > 0)
        require(answers.isNotEmpty())
        require(answers.keys.all { it.isNotBlank() })
        require(answers.values.all { it.isNotBlank() })
    }

    /** See [questionsNotAsked]. */
    fun questionsNotAsked(questionIds: Iterable<String>): Set<String> = questionsNotAsked(questionIds, answers.keys)
}

/**
 * Rows that are printed on the form but were not used in the exam: a 15-question test answered on a
 * 20-question column has no answer for 16-20. Only rows after the last answer of a lesson count. A gap
 * between two answers, or a lesson without any answer, still means that the key is not finished.
 */
fun questionsNotAsked(questionIds: Iterable<String>, answered: Set<String>): Set<String> {
    fun lesson(id: String) = id.substringBeforeLast(':', missingDelimiterValue = "")
    fun number(id: String) = id.substringAfterLast(':').toIntOrNull()
    val lastAnswered = HashMap<String, Int>()
    answered.forEach { id -> number(id)?.let { lastAnswered.merge(lesson(id), it, ::maxOf) } }
    return questionIds.filterTo(LinkedHashSet()) { id ->
        val last = lastAnswered[lesson(id)]
        val number = number(id)
        last != null && number != null && number > last
    }
}

data class ScoringPolicy(
    val correctPoints: Double = 1.0,
    val wrongPoints: Double = 0.0,
    val blankPoints: Double = 0.0,
    /** Null (default) scores a double mark exactly like a wrong answer, matching the printed rules. */
    val doubleMarkPoints: Double? = null,
    val suspiciousPoints: Double = 0.0
)

enum class QuestionEvaluationState {
    CORRECT,
    WRONG,
    BLANK,
    DOUBLE_MARK,
    SUSPICIOUS,
    NO_KEY
}

data class QuestionEvaluation(
    val questionId: String,
    val state: QuestionEvaluationState,
    /** Encoded answer-key choice; single choice is "A", multi-answer is for example "A|C". */
    val expectedChoice: String?,
    val selectedChoice: String?,
    val recognitionConfidence: Double,
    val points: Double,
    /** True when the student marked more than one choice. It is scored as [QuestionEvaluationState.WRONG]. */
    val doubleMarked: Boolean = false
)

data class ExamScore(
    val evaluations: List<QuestionEvaluation>
) {
    val correctCount: Int get() = evaluations.count { it.state == QuestionEvaluationState.CORRECT }
    val wrongCount: Int get() = evaluations.count { it.state == QuestionEvaluationState.WRONG }
    val blankCount: Int get() = evaluations.count { it.state == QuestionEvaluationState.BLANK }
    /** Informational: these questions are already part of [wrongCount]. */
    val doubleMarkCount: Int get() = evaluations.count { it.doubleMarked }
    val suspiciousCount: Int get() = evaluations.count { it.state == QuestionEvaluationState.SUSPICIOUS }
    val noKeyCount: Int get() = evaluations.count { it.state == QuestionEvaluationState.NO_KEY }
    val totalPoints: Double get() = evaluations.sumOf { it.points }
    val confidentlyEvaluated: Boolean
        get() = suspiciousCount == 0 && noKeyCount == 0
}

/**
 * Pure scoring layer. Recognition uncertainty is preserved instead of being silently converted to
 * a wrong answer. The caller explicitly supplies point values, including any wrong-answer penalty.
 * Persisted raw records can be re-scored later without re-reading the physical form.
 *
 * Answer keys may contain more than one accepted choice for a question. In that case a student
 * selecting any one accepted choice is correct. A student marking more than one choice is wrong.
 *
 * Rows of the form that the exam did not use ([questionsNotAsked]) are left out of the score.
 */
object OmrScorer {
    fun score(
        read: BubbleReadResult,
        answerKey: AnswerKey,
        policy: ScoringPolicy = ScoringPolicy()
    ): ExamScore {
        val notAsked = answerKey.questionsNotAsked(read.questions.map { it.questionId })
        return ExamScore(read.questions.filter { it.questionId !in notAsked }.map { question ->
            evaluate(
                questionId = question.questionId,
                state = when (question.state) {
                    QuestionState.MARKED -> ScorableState.MARKED
                    QuestionState.BLANK -> ScorableState.BLANK
                    QuestionState.DOUBLE_MARK -> ScorableState.DOUBLE_MARK
                    QuestionState.SUSPICIOUS -> ScorableState.SUSPICIOUS
                },
                selectedChoice = question.selectedChoice,
                confidence = question.confidence,
                answerKey = answerKey,
                policy = policy
            )
        })
    }

    fun score(
        record: ScanRecord,
        answerKey: AnswerKey,
        policy: ScoringPolicy = ScoringPolicy()
    ): ExamScore {
        require(record.templateId == answerKey.templateId) {
            "Answer key belongs to a different template id."
        }
        require(record.templateVersion == answerKey.templateVersion) {
            "Answer key belongs to a different template version."
        }
        val notAsked = answerKey.questionsNotAsked(record.answers.map { it.questionId })
        return ExamScore(
            record.answers.filter { it.questionId !in notAsked }.map { answer ->
                evaluate(
                    questionId = answer.questionId,
                    state = when (answer.state) {
                        RecordedAnswerState.MARKED -> ScorableState.MARKED
                        RecordedAnswerState.BLANK -> ScorableState.BLANK
                        RecordedAnswerState.DOUBLE_MARK -> ScorableState.DOUBLE_MARK
                        RecordedAnswerState.SUSPICIOUS -> ScorableState.SUSPICIOUS
                    },
                    selectedChoice = answer.selectedChoice,
                    confidence = answer.confidence,
                    answerKey = answerKey,
                    policy = policy
                )
            }
        )
    }

    private fun evaluate(
        questionId: String,
        state: ScorableState,
        selectedChoice: String?,
        confidence: Double,
        answerKey: AnswerKey,
        policy: ScoringPolicy
    ): QuestionEvaluation {
        val expected = answerKey.answers[questionId]
        val acceptedChoices = AnswerKeyChoiceCodec.decode(expected)
        if (expected == null || acceptedChoices.isEmpty()) {
            return QuestionEvaluation(
                questionId = questionId,
                state = QuestionEvaluationState.NO_KEY,
                expectedChoice = null,
                selectedChoice = selectedChoice,
                recognitionConfidence = confidence,
                points = 0.0
            )
        }

        return when (state) {
            ScorableState.MARKED -> {
                val correct = selectedChoice != null && selectedChoice in acceptedChoices
                QuestionEvaluation(
                    questionId = questionId,
                    state = if (correct) QuestionEvaluationState.CORRECT else QuestionEvaluationState.WRONG,
                    expectedChoice = expected,
                    selectedChoice = selectedChoice,
                    recognitionConfidence = confidence,
                    points = if (correct) policy.correctPoints else policy.wrongPoints
                )
            }

            ScorableState.BLANK -> QuestionEvaluation(
                questionId = questionId,
                state = QuestionEvaluationState.BLANK,
                expectedChoice = expected,
                selectedChoice = null,
                recognitionConfidence = confidence,
                points = policy.blankPoints
            )

            ScorableState.DOUBLE_MARK -> QuestionEvaluation(
                questionId = questionId,
                state = QuestionEvaluationState.WRONG,
                expectedChoice = expected,
                selectedChoice = null,
                recognitionConfidence = confidence,
                points = policy.doubleMarkPoints ?: policy.wrongPoints,
                doubleMarked = true
            )

            ScorableState.SUSPICIOUS -> QuestionEvaluation(
                questionId = questionId,
                state = QuestionEvaluationState.SUSPICIOUS,
                expectedChoice = expected,
                selectedChoice = selectedChoice,
                recognitionConfidence = confidence,
                points = policy.suspiciousPoints
            )
        }
    }

    private enum class ScorableState {
        MARKED,
        BLANK,
        DOUBLE_MARK,
        SUSPICIOUS
    }
}

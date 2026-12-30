package com.okulyonetim.optikokuyucu.exam


/**
 * Deterministic LGS estimate that does not depend on the local cohort size.
 *
 * The official MEB score needs national mean/standard-deviation/TASP values that are not available
 * to the offline app. This estimator therefore keeps the official 3-wrong rule and lesson structure,
 * then applies a fixed 2026 reference calibration. The calibration constants were matched against
 * observed 2026 public LGS calculator outputs, so the result is an estimate and must never be
 * presented as the official MEB result.
 */
object LgsReferenceScoreEstimator {
    fun calculate(
        papers: List<ExamPaperScoreInput>,
        lessonNames: ExamLessonNames = ExamLessonNames.Default
    ): Map<String, ExamPaperCalculatedScore> {
        val testOfArea = OfficialTests.assign(ExamScoreEngine.answerAreas(papers), OfficialTests.LGS, lessonNames)
        val missing = OfficialTests.missing(OfficialTests.LGS, testOfArea)
        if (missing.isNotEmpty()) {
            val names = RULES.filter { it.lessonId in missing }.map { it.displayName }
            return papers.associate { it.paperId to ExamScoreEngine.withoutOfficialScore(it, "Tahmini LGS puanı", names) }
        }
        return papers.associate { input -> input.paperId to calculate(input, testOfArea) }
    }

    private fun calculate(input: ExamPaperScoreInput, testOfArea: Map<String, String>): ExamPaperCalculatedScore {
        val evaluationsByLesson = input.score.evaluations.groupBy { evaluation ->
            testOfArea[questionLessonPrefix(evaluation.questionId)]
        }
        val lessons = linkedMapOf<String, ExamLessonScore>()
        val missing = mutableListOf<String>()

        for (rule in RULES) {
            val evaluations = evaluationsByLesson[rule.lessonId].orEmpty()
            if (evaluations.isEmpty()) {
                missing += rule.displayName
                continue
            }
            lessons[rule.lessonId] = ExamScoreEngine.lessonScore(
                lessonId = rule.lessonId,
                evaluations = evaluations,
                wrongDivisor = ExamScoreEngine.OFFICIAL_WRONG_DIVISOR,
                doubleMarkIsWrong = true,
                weight = rule.officialWeight
            )
        }

        val orderedLessons = RULES.mapNotNull { lessons[it.lessonId] }
        if (missing.isNotEmpty()) {
            return unavailable(
                input.paperId,
                orderedLessons,
                "Tahmini LGS puanı için eksik test bölümü: ${missing.joinToString(", ")}."
            )
        }

        if (orderedLessons.any { it.suspicious > 0 || it.noKey > 0 }) {
            return unavailable(
                input.paperId,
                orderedLessons,
                "Şüpheli veya cevap anahtarı eksik işaretler düzeltilmeden tahmini LGS puanı hesaplanmaz."
            )
        }

        // The points per net belong to the official 20 and 10 question tests. A 15-question test of a
        // lower grade counts by the share of correct answers; otherwise a perfect paper stays below 500.
        val asked = RULES.associateWith { rule -> evaluationsByLesson.getValue(rule.lessonId).size }
        val estimatedScore = BASE_SCORE + asked.entries.sumOf { (rule, count) ->
            requireNotNull(lessons[rule.lessonId]).net * rule.questionCount / count * rule.pointsPerNet
        }
        val adapted = asked.any { (rule, count) -> count != rule.questionCount }

        return ExamPaperCalculatedScore(
            paperId = input.paperId,
            net = orderedLessons.sumOf { it.net },
            calculatedScore = estimatedScore.coerceIn(MIN_SCORE, MAX_SCORE),
            maximumScore = MAX_SCORE,
            scope = ExamCalculatedScoreScope.SCALED,
            lessons = orderedLessons,
            note = "Tahmini 2026 LGS puanıdır; 3 yanlış 1 doğru kuralı ve 2026 referans net katsayıları kullanılır. " +
                (if (adapted) "Soru sayısı LGS'den farklı testlerin neti LGS'deki soru sayısına oranlanır. " else "") +
                "Resmî MEB sonucu değildir."
        )
    }

    private fun unavailable(
        paperId: String,
        lessons: List<ExamLessonScore>,
        reason: String
    ): ExamPaperCalculatedScore = ExamPaperCalculatedScore(
        paperId = paperId,
        net = lessons.sumOf { it.net },
        calculatedScore = null,
        maximumScore = MAX_SCORE,
        scope = ExamCalculatedScoreScope.UNAVAILABLE,
        lessons = lessons,
        note = reason
    )

    private data class ReferenceRule(
        val lessonId: String,
        val displayName: String,
        val questionCount: Int,
        val officialWeight: Double,
        val pointsPerNet: Double
    )

    private val RULES = listOf(
        ReferenceRule("turkce", "Türkçe", 20, 4.0, 4.1820),
        ReferenceRule("matematik", "Matematik", 20, 4.0, 4.9812),
        ReferenceRule("fen", "Fen Bilimleri", 20, 4.0, 3.8347),
        ReferenceRule("inkilap", "T.C. İnkılap Tarihi ve Atatürkçülük", 10, 1.0, 1.6816),
        ReferenceRule("din", "Din Kültürü ve Ahlak Bilgisi", 10, 1.0, 1.9259),
        ReferenceRule("yabanci", "Yabancı Dil", 10, 1.0, 1.6157)
    )

    private const val MIN_SCORE = 100.0
    private const val MAX_SCORE = 500.0
    private const val BASE_SCORE = 187.8131
}

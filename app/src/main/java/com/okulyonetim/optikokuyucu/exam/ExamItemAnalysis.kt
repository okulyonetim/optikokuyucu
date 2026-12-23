package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswer
import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswerState
import com.okulyonetim.optikokuyucu.omr.results.ScanRecord
import com.okulyonetim.optikokuyucu.omr.scoring.AnswerKeyChoiceCodec
import com.okulyonetim.optikokuyucu.omr.scoring.StoredAnswerKey
import kotlin.math.roundToInt

/** Bir sorunun sınıf genelindeki davranışı. */
data class ItemStat(
    val questionId: String,
    val correct: Int,
    val wrong: Int,
    val blank: Int,
    val doubleMark: Int,
    /** Yanlış verilen şıkların sayıları (en çok seçilen çeldirici ilk sırada). */
    val wrongChoiceCounts: List<Pair<String, Int>>,
    /** Doğru sayısı / değerlendirilen kağıt sayısı (0..1). Zorluk indeksi: düşük = zor. */
    val correctRate: Double,
    /** Üst %27 ile alt %27'nin doğru oranı farkı (-1..1). Yeterli kağıt yoksa null. */
    val discrimination: Double?
) {
    val evaluated: Int get() = correct + wrong + blank + doubleMark

    /** Çok iyi öğrencilerin bile alt gruptan kötü yaptığı soru: anahtar ya da soru metni hatalı olabilir. */
    val needsReview: Boolean get() = discrimination != null && discrimination < 0.0 && evaluated >= MIN_PAPERS_FOR_DISCRIMINATION
}

/** Analize giren tek kâğıt: okunan cevaplar ve o kâğıda uygulanan anahtar (soru → kabul edilen şık(lar)). */
data class AnalyzedPaper(
    val answers: List<RecordedAnswer>,
    val key: Map<String, String>
)

const val MIN_PAPERS_FOR_DISCRIMINATION = 10

/** Bir kitapçığın soru istatistikleri. Tek kitapçıklı sınavda [booklet] null'dır. */
data class BookletItemAnalysis(
    val booklet: String?,
    val stats: List<ItemStat>
)

object ExamItemAnalysis {
    /**
     * Sınavdaki kâğıtları, kendi anahtarlarıyla eşleştirip soru bazlı istatistik üretir. A ve B
     * kitapçığında 5. soru farklı sorulardır; bu yüzden her kitapçık ayrı değerlendirilir.
     */
    fun analyze(
        exam: Exam,
        records: List<ScanRecord>,
        answerKeys: List<StoredAnswerKey>
    ): List<BookletItemAnalysis> {
        val recordsById = records.associateBy { it.id }
        val papersByBooklet = exam.papers.mapNotNull { link ->
            val record = recordsById[link.scanRecordId] ?: return@mapNotNull null
            val stored = ExamPaperResolution.answerKey(exam.id, link, record, answerKeys)
                ?: return@mapNotNull null
            stored.variantValue to AnalyzedPaper(record.answers, stored.answerKey.answers)
        }.groupBy({ it.first }, { it.second })
        return papersByBooklet.entries
            .sortedBy { it.key.orEmpty() }
            .map { (booklet, papers) ->
                BookletItemAnalysis(booklet.takeIf { papersByBooklet.size > 1 }, analyze(papers))
            }
            .filter { it.stats.isNotEmpty() }
    }

    fun analyze(papers: List<AnalyzedPaper>): List<ItemStat> {
        if (papers.isEmpty()) return emptyList()

        // Kâğıt başına toplam doğru: üst/alt grup ayrımı için.
        val totals = papers.map { paper -> paper.answers.count { outcome(it, paper.key) == Outcome.CORRECT } }
        val order = papers.indices.sortedByDescending { totals[it] }
        val groupSize = (papers.size * 0.27).roundToInt().coerceAtLeast(1)
        val canDiscriminate = papers.size >= MIN_PAPERS_FOR_DISCRIMINATION
        val upper = if (canDiscriminate) order.take(groupSize).toSet() else emptySet()
        val lower = if (canDiscriminate) order.takeLast(groupSize).toSet() else emptySet()

        class Acc {
            var correct = 0
            var wrong = 0
            var blank = 0
            var double = 0
            val wrongChoices = LinkedHashMap<String, Int>()
            var upperCorrect = 0
            var upperEvaluated = 0
            var lowerCorrect = 0
            var lowerEvaluated = 0
        }

        val byQuestion = LinkedHashMap<String, Acc>()
        papers.forEachIndexed { index, paper ->
            paper.answers.forEach { answer ->
                val result = outcome(answer, paper.key)
                if (result == Outcome.SKIP) return@forEach
                val acc = byQuestion.getOrPut(answer.questionId) { Acc() }
                when (result) {
                    Outcome.CORRECT -> acc.correct += 1
                    Outcome.WRONG -> {
                        acc.wrong += 1
                        answer.selectedChoice?.let { acc.wrongChoices.merge(it, 1, Int::plus) }
                    }
                    Outcome.BLANK -> acc.blank += 1
                    Outcome.DOUBLE -> acc.double += 1
                    Outcome.SKIP -> Unit
                }
                if (index in upper) {
                    acc.upperEvaluated += 1
                    if (result == Outcome.CORRECT) acc.upperCorrect += 1
                }
                if (index in lower) {
                    acc.lowerEvaluated += 1
                    if (result == Outcome.CORRECT) acc.lowerCorrect += 1
                }
            }
        }

        return byQuestion.map { (questionId, acc) ->
            val evaluated = acc.correct + acc.wrong + acc.blank + acc.double
            val discrimination = if (canDiscriminate && acc.upperEvaluated > 0 && acc.lowerEvaluated > 0) {
                acc.upperCorrect.toDouble() / acc.upperEvaluated - acc.lowerCorrect.toDouble() / acc.lowerEvaluated
            } else {
                null
            }
            ItemStat(
                questionId = questionId,
                correct = acc.correct,
                wrong = acc.wrong,
                blank = acc.blank,
                doubleMark = acc.double,
                wrongChoiceCounts = acc.wrongChoices.entries
                    .sortedByDescending { it.value }
                    .map { it.key to it.value },
                correctRate = if (evaluated == 0) 0.0 else acc.correct.toDouble() / evaluated,
                discrimination = discrimination
            )
        }
    }

    private enum class Outcome { CORRECT, WRONG, BLANK, DOUBLE, SKIP }

    private fun outcome(answer: RecordedAnswer, key: Map<String, String>): Outcome {
        val accepted = AnswerKeyChoiceCodec.decode(key[answer.questionId])
        if (accepted.isEmpty()) return Outcome.SKIP
        return when (answer.state) {
            RecordedAnswerState.MARKED ->
                if (answer.selectedChoice != null && answer.selectedChoice in accepted) Outcome.CORRECT else Outcome.WRONG
            RecordedAnswerState.BLANK -> Outcome.BLANK
            RecordedAnswerState.DOUBLE_MARK -> Outcome.DOUBLE
            // Okuma belirsizse öğrencinin gerçek cevabı bilinmiyor; istatistiği bozmamak için dışarıda bırak.
            RecordedAnswerState.SUSPICIOUS -> Outcome.SKIP
        }
    }
}

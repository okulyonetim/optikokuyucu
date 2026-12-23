package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.okulyonetim.optikokuyucu.exam.BookletItemAnalysis
import com.okulyonetim.optikokuyucu.exam.ExamLessonNames
import com.okulyonetim.optikokuyucu.exam.questionDisplayNumber
import com.okulyonetim.optikokuyucu.exam.questionLessonPrefix
import com.okulyonetim.optikokuyucu.text.TurkishText
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import kotlin.math.roundToInt

private const val HARDEST_COUNT = 5
private const val MIN_EVALUATED = 3

/** Sınıfın en çok zorlandığı sorular ve anahtarı kontrol edilmesi gereken sorular. */
@Composable
fun ExamItemAnalysisCard(
    analysis: List<BookletItemAnalysis>,
    lessonNames: ExamLessonNames,
    modifier: Modifier = Modifier
) {
    val questions = analysis.flatMap { group -> group.stats.map { group.booklet to it } }
    val hardest = questions
        .filter { (_, stat) -> stat.evaluated >= MIN_EVALUATED }
        .sortedBy { (_, stat) -> stat.correctRate }
        .take(HARDEST_COUNT)
    val review = questions.filter { (_, stat) -> stat.needsReview }
    if (hardest.isEmpty() && review.isEmpty()) return

    ProductSettingsSection(
        modifier = modifier,
        title = "En çok zorlanılan sorular",
        description = "Doğru yanıt oranı en düşük olanlar"
    ) {
        hardest.forEach { (booklet, stat) ->
            val distractor = stat.wrongChoiceCounts.firstOrNull()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)) {
                    Text(questionLabel(booklet, stat.questionId, lessonNames), style = MaterialTheme.typography.titleSmall)
                    if (distractor != null) {
                        Text(
                            "En çok işaretlenen yanlış ${distractor.first} (${distractor.second} öğrenci)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text("%${percent(stat.correctRate)}", style = numeralStyle(OptikTextSize.titleLarge))
            }
        }
        if (review.isNotEmpty()) {
            ProductNotice(
                text = "Anahtarı kontrol et: " + review.joinToString("; ") { (booklet, stat) ->
                    questionLabel(booklet, stat.questionId, lessonNames)
                } + ". Bu soruları başarılı öğrenciler zayıflardan daha az doğru yanıtladı.",
                tone = ProductBadgeTone.ORANGE
            )
        }
    }
}

private fun percent(rate: Double): Int = (rate * 100.0).roundToInt()

private fun questionLabel(booklet: String?, questionId: String, lessonNames: ExamLessonNames): String =
    listOfNotNull(
        booklet?.let { "$it kitapçığı" },
        questionLessonPrefix(questionId)?.let(lessonNames::nameOf),
        "soru ${questionDisplayNumber(questionId)}"
    ).joinToString(", ").replaceFirstChar { it.titlecase(TurkishText.LOCALE) }

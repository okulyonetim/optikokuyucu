package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.exam.ItemStat
import com.okulyonetim.optikokuyucu.exam.questionDisplayNumber
import com.okulyonetim.optikokuyucu.exam.questionLessonPrefix
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import com.okulyonetim.optikokuyucu.ui.theme.OptikTheme
import kotlin.math.roundToInt

private const val HARDEST_COUNT = 5
private const val MIN_EVALUATED = 3

/** Sınıfın en çok zorlandığı sorular ve anahtarı kontrol edilmesi gereken sorular. */
@Composable
fun ExamItemAnalysisCard(stats: List<ItemStat>, modifier: Modifier = Modifier) {
    val hardest = stats
        .filter { it.evaluated >= MIN_EVALUATED }
        .sortedBy { it.correctRate }
        .take(HARDEST_COUNT)
    val review = stats.filter { it.needsReview }
    if (hardest.isEmpty() && review.isEmpty()) return

    ProductSettingsSection(
        modifier = modifier,
        title = "Soru Analizi",
        description = "Doğru yanıt oranı en düşük sorular ve kontrol gerektirenler."
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            hardest.forEach { stat ->
                val distractor = stat.wrongChoiceCounts.firstOrNull()
                Text(
                    text = buildString {
                        append(questionLabel(stat.questionId))
                        append(" · %${percent(stat.correctRate)} doğru")
                        if (distractor != null) append(" · en çok işaretlenen yanlış: ${distractor.first} (${distractor.second})")
                    },
                    fontSize = OptikTextSize.small,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
            if (review.isNotEmpty()) {
                Text(
                    text = "! Anahtarı kontrol edin",
                    fontSize = OptikTextSize.small,
                    fontWeight = FontWeight.SemiBold,
                    color = OptikTheme.status.warning.content
                )
                review.forEach { stat ->
                    Text(
                        text = "${questionLabel(stat.questionId)}: başarılı öğrenciler, zayıflardan daha az doğru yanıtladı.",
                        fontSize = OptikTextSize.small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun percent(rate: Double): Int = (rate * 100.0).roundToInt()

private fun questionLabel(questionId: String): String {
    val number = questionDisplayNumber(questionId)
    val lesson = questionLessonPrefix(questionId)
    return if (lesson != null) "$lesson · Soru $number" else "Soru $number"
}

package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.exam.StudentLessonResultPresentation
import com.okulyonetim.optikokuyucu.exam.StudentResultPresentation
import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswer
import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswerState
import com.okulyonetim.optikokuyucu.omr.scoring.QuestionEvaluation
import com.okulyonetim.optikokuyucu.omr.scoring.QuestionEvaluationState
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import com.okulyonetim.optikokuyucu.ui.theme.OptikTheme
import java.util.Locale

/** Bir sorunun baloncuk şeridindeki karşılığı. Anahtar yoksa yalnız işaretli/boş ayrımı yapılır. */
internal fun bubbleMark(answer: RecordedAnswer, evaluation: QuestionEvaluation?): BubbleMark = when (evaluation?.state) {
    QuestionEvaluationState.CORRECT -> BubbleMark.CORRECT
    QuestionEvaluationState.WRONG -> BubbleMark.WRONG
    QuestionEvaluationState.BLANK -> BubbleMark.EMPTY
    QuestionEvaluationState.DOUBLE_MARK,
    QuestionEvaluationState.SUSPICIOUS -> BubbleMark.REVIEW
    QuestionEvaluationState.NO_KEY,
    null -> when (answer.state) {
        RecordedAnswerState.MARKED -> BubbleMark.READ
        RecordedAnswerState.BLANK -> BubbleMark.EMPTY
        RecordedAnswerState.DOUBLE_MARK,
        RecordedAnswerState.SUSPICIOUS -> BubbleMark.REVIEW
    }
}

/** Öğrencinin puanı, neti, sırası ve tek dersli sınavda soru soru sonucu. */
@Composable
fun StudentResultHero(
    result: StudentResultPresentation?,
    hasKey: Boolean,
    marks: List<BubbleMark>,
    modifier: Modifier = Modifier
) {
    ProductSummaryPanel(modifier = modifier) {
        if (result == null) {
            Text(if (hasKey) "Sonuç hesaplanıyor…" else "Cevap anahtarı bekleniyor", style = MaterialTheme.typography.titleLarge)
            if (!hasKey) {
                Text(
                    "Anahtar girilince puan, net ve sıralama burada görünür.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            BubbleStrip(marks, "${marks.count { it != BubbleMark.EMPTY }} soru işaretli")
            return@ProductSummaryPanel
        }
        Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.lg)) {
            SummaryFigure(result.scoreLabel, result.score?.let(::resultNumber) ?: "–", Modifier.weight(1f).alignBy(LastBaseline), large = true)
            SummaryFigure("Net", result.net?.let(::resultNumber) ?: "–", Modifier.alignBy(LastBaseline))
        }
        if (result.lessons.size <= 1) BubbleStrip(marks, resultSummary(result))
        Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md)) {
            SummaryCount(result.correct, "doğru", OptikTheme.result.correct, Modifier.weight(1f))
            SummaryCount(result.wrong, "yanlış", OptikTheme.result.wrong, Modifier.weight(1f))
            SummaryCount(result.blank, "boş", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
        }
        val ranks = listOfNotNull(
            result.classRank?.let { "Sınıfta ${it.displayText}" },
            result.overallRank?.let { "sınavda ${it.displayText}" }
        )
        if (ranks.isNotEmpty()) {
            Text(
                ranks.joinToString(", ").replaceFirstChar { it.titlecase(TurkishLocale) },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (result.scoreNote.isNotBlank()) {
            Text(result.scoreNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SummaryFigure(label: String, value: String, modifier: Modifier, large: Boolean = false) {
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Text(value, style = numeralStyle(if (large) OptikTextSize.hero else OptikTextSize.display), maxLines = 1)
    }
}

@Composable
private fun SummaryCount(count: Int?, label: String, color: Color, modifier: Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(count?.toString() ?: "–", modifier = Modifier.alignByBaseline(), style = numeralStyle(OptikTextSize.titleLarge), color = color)
        Text(
            label,
            modifier = Modifier.alignByBaseline(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

/** Ders ders sonuç: her satırda net, sorular ve ders içi sıra. */
@Composable
fun StudentResultLessonDashboard(
    result: StudentResultPresentation,
    marksOf: (lessonId: String) -> List<BubbleMark>,
    modifier: Modifier = Modifier
) {
    if (result.lessons.size <= 1) return
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)) {
        ProductSectionTitle("Dersler", modifier = Modifier.padding(bottom = OptikSpacing.sm))
        result.lessons.forEachIndexed { index, lesson ->
            LessonRow(lesson, marksOf(lesson.lessonId), OptikShape.segment(index, result.lessons.size))
        }
    }
}

@Composable
private fun LessonRow(lesson: StudentLessonResultPresentation, marks: List<BubbleMark>, shape: Shape) {
    ProductPanel(modifier = Modifier.fillMaxWidth(), shape = shape) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = OptikSpacing.lg, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    lesson.lessonName,
                    modifier = Modifier.weight(1f).alignByBaseline(),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(resultNumber(lesson.net), modifier = Modifier.alignByBaseline(), style = numeralStyle(OptikTextSize.titleLarge))
                Text(
                    "net",
                    modifier = Modifier.alignByBaseline(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            BubbleStrip(
                marks = marks,
                description = "${lesson.correct} doğru, ${lesson.wrong} yanlış, ${lesson.blank} boş",
                maxRows = 2,
                maxPitch = 16.dp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md)) {
                LessonCount("${lesson.correct} doğru", OptikTheme.result.correct)
                LessonCount("${lesson.wrong} yanlış", OptikTheme.result.wrong)
                LessonCount("${lesson.blank} boş", MaterialTheme.colorScheme.onSurfaceVariant)
                lesson.rank?.let {
                    Text(
                        "sıra ${it.displayText}",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun LessonCount(text: String, color: Color) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1)
}

private fun resultSummary(result: StudentResultPresentation): String =
    "${result.correct ?: 0} doğru, ${result.wrong ?: 0} yanlış, ${result.blank ?: 0} boş"

private val TurkishLocale: Locale = Locale.forLanguageTag("tr-TR")

private fun resultNumber(value: Double): String = String.format(TurkishLocale, "%.2f", value)

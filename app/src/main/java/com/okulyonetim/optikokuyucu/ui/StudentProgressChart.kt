package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.exam.StudentProgressPoint
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Net percentage of one student over time, with the average of each exam as a dashed reference. */
@Composable
internal fun StudentProgressChart(points: List<StudentProgressPoint>, modifier: Modifier = Modifier) {
    if (points.size < 2) return
    val shown = points.takeLast(MAX_POINTS)
    val studentColor = MaterialTheme.colorScheme.primary
    val averageColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val change = (shown.last().percent - shown.first().percent).roundToInt()

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("Gelişim", fontSize = OptikTextSize.title, fontWeight = FontWeight.SemiBold)
        Text(
            "Net başarısı %${shown.first().percent.roundToInt()} → %${shown.last().percent.roundToInt()} · " + when {
                change > 0 -> "$change puan arttı"
                change < 0 -> "${-change} puan düştü"
                else -> "değişmedi"
            },
            fontSize = OptikTextSize.small
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .padding(vertical = 6.dp, horizontal = 6.dp)
                .semantics {
                    contentDescription = shown.joinToString("; ") {
                        "${it.examName}: yüzde ${it.percent.roundToInt()}, sınav ortalaması yüzde ${it.examAveragePercent.roundToInt()}"
                    }
                }
        ) {
            for (step in 0..2) {
                val y = size.height * step / 2f
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            }
            drawSeries(shown.map { it.examAveragePercent }, averageColor, dashed = true)
            drawSeries(shown.map { it.percent }, studentColor, dashed = false)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDay(shown.first().examDateEpochDay), fontSize = OptikTextSize.micro, color = averageColor)
            Text(formatDay(shown.last().examDateEpochDay), fontSize = OptikTextSize.micro, color = averageColor)
        }
        Text(
            "— Öğrenci   - - Sınav ortalaması · çizgiler üstten %100, %50, %0",
            fontSize = OptikTextSize.micro,
            color = averageColor
        )
    }
}

private fun DrawScope.drawSeries(values: List<Double>, color: Color, dashed: Boolean) {
    val offsets = values.mapIndexed { index, value ->
        Offset(
            x = size.width * index / (values.size - 1).toFloat(),
            y = size.height * (1f - (value / 100.0).toFloat())
        )
    }
    offsets.zipWithNext { from, to ->
        drawLine(
            color = color,
            start = from,
            end = to,
            strokeWidth = (if (dashed) 1.5.dp else 3.dp).toPx(),
            cap = StrokeCap.Round,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())) else null
        )
    }
    if (!dashed) offsets.forEach { drawCircle(color, radius = 4.dp.toPx(), center = it) }
}

private fun formatDay(epochDay: Long): String =
    LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))

private const val MAX_POINTS = 12

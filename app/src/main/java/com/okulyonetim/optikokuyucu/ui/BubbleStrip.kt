package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.ui.theme.OptikBorder
import com.okulyonetim.optikokuyucu.ui.theme.OptikTheme

/** Şeritteki tek baloncuğun anlamı. */
enum class BubbleMark {
    /** Kağıdı okunan öğrenci. */
    READ,

    /** Kağıdı beklenen öğrenci veya boş bırakılan soru. */
    EMPTY,
    CORRECT,
    WRONG,

    /** Çift işaret veya şüpheli okuma. */
    REVIEW
}

/** Baloncukların satırlara yerleşimi. Beşer beşer gruplanır; optik formdaki gibi sayılabilir. */
internal data class BubbleGrid(val columns: Int, val rows: Int, val pitch: Float) {
    val groupGap: Float get() = pitch * GROUP_GAP

    fun x(index: Int): Float {
        val column = index % columns
        return column * pitch + (column / GROUP) * groupGap + pitch / 2f
    }

    fun y(index: Int): Float = (index / columns) * pitch + pitch / 2f

    val height: Float get() = rows * pitch

    companion object {
        const val GROUP = 5
        const val GROUP_GAP = 0.45f

        /**
         * [width] genişliğe [count] baloncuğu en çok [maxRows] satırda sığdıran en büyük aralığı
         * bulur; [minPitch] altına inmez, o durumda satır sayısı artar.
         */
        fun fit(count: Int, width: Float, maxPitch: Float, minPitch: Float, maxRows: Int): BubbleGrid {
            if (count <= 0 || width <= 0f) return BubbleGrid(1, 0, maxPitch)
            var pitch = maxPitch
            while (true) {
                val columns = columnsFor(width, pitch)
                val rows = (count + columns - 1) / columns
                if (rows <= maxRows || pitch <= minPitch) return BubbleGrid(columns, rows, pitch)
                pitch = (pitch * 0.96f).coerceAtLeast(minPitch)
            }
        }

        private fun columnsFor(width: Float, pitch: Float): Int {
            var columns = 1
            while (true) {
                val next = columns + 1
                val needed = next * pitch + ((next - 1) / GROUP) * pitch * GROUP_GAP
                if (needed > width + 0.01f) return if (columns > GROUP) columns / GROUP * GROUP else columns
                columns = next
            }
        }
    }
}

/**
 * Uygulamanın ayırt edici öğesi: optik formdaki baloncuk satırı. Sınavda her baloncuk bir öğrenci
 * (dolu = kağıdı okundu), öğrenci kağıdında her baloncuk bir sorudur. Sayı her zaman yanında yazar;
 * şerit onu bir bakışta gösterir.
 */
@Composable
fun BubbleStrip(
    marks: List<BubbleMark>,
    description: String,
    modifier: Modifier = Modifier,
    maxRows: Int = 3,
    maxPitch: Dp = 18.dp
) {
    if (marks.isEmpty()) return
    val result = OptikTheme.result
    val scheme = MaterialTheme.colorScheme
    val ring = scheme.outline.copy(alpha = 0.55f)
    fun fill(mark: BubbleMark): Color = when (mark) {
        BubbleMark.READ -> scheme.primary
        BubbleMark.CORRECT -> result.correct
        BubbleMark.WRONG -> result.wrong
        BubbleMark.REVIEW -> result.warning
        BubbleMark.EMPTY -> ring
    }
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description }
    ) {
        val density = LocalDensity.current
        val grid = with(density) {
            BubbleGrid.fit(marks.size, maxWidth.toPx(), maxPitch.toPx(), 7.dp.toPx(), maxRows)
        }
        Canvas(Modifier.fillMaxWidth().height(with(density) { grid.height.toDp() })) {
            val radius = grid.pitch * 0.36f
            val line = (grid.pitch * 0.10f).coerceAtLeast(1.dp.toPx())
            marks.forEachIndexed { index, mark ->
                val center = Offset(grid.x(index), grid.y(index))
                when (mark) {
                    BubbleMark.EMPTY -> drawCircle(ring, radius - line / 2f, center, style = Stroke(line))
                    // Yanlış, renk görmeden de ayrılsın: ortası açık kalın halka.
                    BubbleMark.WRONG -> drawCircle(fill(mark), radius - line, center, style = Stroke(line * 2f))
                    else -> drawCircle(fill(mark), radius, center)
                }
            }
        }
    }
}

/** Okunan kağıt şeridi: önce okunanlar, sonra beklenenler. Çok kalabalık sınavda oran korunur. */
internal fun readingMarks(read: Int, total: Int, limit: Int = 200): List<BubbleMark> {
    val all = maxOf(total, read)
    if (all <= 0) return emptyList()
    val shown = minOf(all, limit)
    val filled = if (all <= limit) read else {
        val scaled = (read.toLong() * shown / all).toInt()
        // Bir kağıt bile okunduysa boş, bir kağıt bile eksikse dolu görünmesin.
        when {
            read == 0 -> 0
            read >= all -> shown
            else -> scaled.coerceIn(1, shown - 1)
        }
    }
    return List(shown) { if (it < filled) BubbleMark.READ else BubbleMark.EMPTY }
}

/**
 * Dokunulan şık baloncuğu. Formdaki gibi: seçilen dolu, seçilmeyen ince halkalı. [ring] verilirse
 * (doğru şık) halka kalındır.
 */
@Composable
internal fun AnswerBubble(
    choice: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fill: Color = MaterialTheme.colorScheme.primary,
    onFill: Color = MaterialTheme.colorScheme.onPrimary,
    ring: Color? = null,
    size: Dp = 38.dp
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.size(size).semantics { this.selected = selected },
        shape = CircleShape,
        color = if (selected) fill else Color.Transparent,
        contentColor = if (selected) onFill else ring ?: scheme.onSurfaceVariant,
        border = when {
            selected -> null
            ring != null -> BorderStroke(OptikBorder.strong, ring)
            else -> BorderStroke(OptikBorder.hairline, scheme.outline.copy(alpha = 0.6f))
        }
    ) {
        Box(contentAlignment = Alignment.Center) { Text(choice, style = MaterialTheme.typography.titleSmall) }
    }
}

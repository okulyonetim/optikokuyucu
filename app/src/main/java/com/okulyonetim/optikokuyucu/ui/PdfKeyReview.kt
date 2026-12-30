package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.sp
import com.okulyonetim.optikokuyucu.exam.PdfBookletAnswers
import com.okulyonetim.optikokuyucu.omr.scoring.ManualAnswerSection
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing

/** Dosyadan okunan anahtar, kaydedilmeden önce. */
internal class PdfKeyReviewState(
    val booklets: List<PdfBookletAnswers>,
    val warning: String?,
    /** Yerine yazılacak kayıtlı anahtar var. */
    val replaces: Boolean
)

@Composable
internal fun PdfKeyReview(
    state: PdfKeyReviewState,
    sections: List<ManualAnswerSection>,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    ProductActionSheet(title = "Okunan cevaplar", onDismiss = onDismiss) {
        PdfKeyReviewContent(state, sections, onDismiss, onSave, Modifier.weight(1f, fill = false))
    }
}

@Composable
internal fun PdfKeyReviewContent(
    state: PdfKeyReviewState,
    sections: List<ManualAnswerSection>,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    scrolling: Modifier = Modifier
) {
    var open by remember(state) { mutableStateOf(0) }
    val key = state.booklets[open]
    Column(
        modifier = scrolling.verticalScroll(rememberScrollState()).padding(horizontal = OptikSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.lg)
    ) {
        Text(
            "Henüz kaydedilmedi. Dosyayla karşılaştır, doğruysa kaydet." + if (state.replaces) " Kayıtlı anahtarın yerine geçer." else "",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        state.warning?.let { ProductNotice(it, tone = ProductBadgeTone.ORANGE) }
        if (state.booklets.size > 1) ProductSegmentedChoice(
            options = state.booklets.mapIndexed { index, item -> index to "${item.booklet} kitapçığı" },
            selected = open,
            onSelect = { open = it }
        )
        sections.forEach { section ->
            // Rows the exam does not use are not listed as missing.
            val last = section.questionIds.indexOfLast { it in key.answers }
            if (last < 0) return@forEach
            Column(verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(section.label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${last + 1} soru",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                section.questionIds.take(last + 1).withIndex().chunked(PER_ROW).forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        row.forEach { (index, id) -> ReadAnswer(index + 1, key.answers[id], Modifier.weight(1f)) }
                        repeat(PER_ROW - row.size) { Column(Modifier.weight(1f)) {} }
                    }
                }
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = OptikSpacing.xl).padding(top = OptikSpacing.lg),
        horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
    ) {
        ProductSecondaryButton(onDismiss, Modifier.weight(1f)) { Text("Vazgeç", style = MaterialTheme.typography.labelLarge) }
        ProductPrimaryButton("Kaydet", onSave, Modifier.weight(1f))
    }
}

@Composable
private fun ReadAnswer(number: Int, choice: String?, modifier: Modifier) {
    Column(
        modifier = modifier.clearAndSetSemantics { contentDescription = "$number. soru ${choice ?: "cevap yok"}" },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("$number", style = numeralStyle(11.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(choice ?: "–", style = numeralStyle(17.sp), color = if (choice == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    }
}

private const val PER_ROW = 10

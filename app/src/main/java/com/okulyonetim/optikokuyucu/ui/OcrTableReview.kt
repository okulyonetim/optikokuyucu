package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.ocr.OcrBookletDraft
import com.okulyonetim.optikokuyucu.ocr.OcrCellReview
import com.okulyonetim.optikokuyucu.omr.scoring.ManualAnswerSection
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import com.okulyonetim.optikokuyucu.ui.theme.OptikTheme

/** Review state for a scanned answer-key table page (one draft per booklet table). */
@Stable
internal class OcrTableReviewState(initialDrafts: List<OcrBookletDraft>, val warnings: List<String>) {
    var drafts by mutableStateOf(initialDrafts)
    var expanded by mutableStateOf(initialDrafts.indices.toSet())
    var saveIndex by mutableIntStateOf(0)

    fun update(index: Int, draft: OcrBookletDraft) {
        drafts = drafts.mapIndexed { i, old -> if (i == index) draft else old }
    }

    fun toggle(index: Int) {
        expanded = if (index in expanded) expanded - index else expanded + index
    }
}

private const val CELLS_PER_ROW = 5

/**
 * Preview and correction of an answer-key table: every booklet becomes a card, every subject a grid of
 * "number · answer" cells. Missing and doubtful cells are coloured and have to be filled / confirmed before saving.
 */
internal fun LazyListScope.ocrTableReviewItems(
    state: OcrTableReviewState,
    sections: List<ManualAnswerSection>,
    bookletChoices: List<String>,
    onSave: (List<OcrBookletDraft>) -> Unit
) {
    val drafts = state.drafts
    val needsBooklet = bookletChoices.isNotEmpty()

    item(key = "ocr-table-summary") {
        val total = drafts.size * sections.sumOf { it.questionIds.size }
        val answered = drafts.sumOf { it.answeredCount(sections) }
        val pending = drafts.sumOf { it.pendingCount(sections) }
        ProductSettingsSection(
            title = "Tablo Okundu",
            description = "${drafts.size} tablo · $answered/$total cevap okundu · $pending hücre kontrol bekliyor"
        ) {
            Text(
                "Renkli hücreler okuyucunun emin olmadığı yerlerdir. Dokunup doğru şıkkı seçin; sarı hücreler onaylanmadan kayıt açılmaz.",
                fontSize = OptikTextSize.micro,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            state.warnings.forEach { warning ->
                Text("• $warning", fontSize = OptikTextSize.micro, color = OptikTheme.status.warning.content)
            }
        }
    }

    if (!needsBooklet && drafts.size > 1) {
        item(key = "ocr-table-pick") {
            ProductSettingsSection(
                title = "Hangi tablo kaydedilsin?",
                description = "Bu sınavın formunda kitapçık yok; yalnız bir tablo anahtar olur."
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
                ) {
                    drafts.forEachIndexed { index, draft ->
                        ProductFilterPill(
                            draft.booklet?.let { "$it grubu" } ?: "Tablo ${index + 1}",
                            selected = state.saveIndex == index
                        ) { state.saveIndex = index }
                    }
                }
            }
        }
    }

    drafts.forEachIndexed { index, draft ->
        item(key = "ocr-table-$index") {
            OcrBookletDraftCard(
                index = index,
                draft = draft,
                sections = sections,
                bookletChoices = bookletChoices,
                expanded = index in state.expanded,
                onToggle = { state.toggle(index) },
                onChange = { state.update(index, it) }
            )
        }
    }

    item(key = "ocr-table-save") {
        val toSave = if (needsBooklet) drafts else listOfNotNull(drafts.getOrNull(state.saveIndex))
        val pending = toSave.sumOf { it.pendingCount(sections) }
        val bookletProblem = needsBooklet && (
            toSave.any { it.booklet.isNullOrBlank() } || toSave.map { it.booklet }.distinct().size != toSave.size
            )
        ProductSettingsSection(
            title = "Anahtarı kaydet",
            description = when {
                bookletProblem -> "Her tabloya farklı bir kitapçık seç."
                pending > 0 -> "$pending hücreyi doldur veya onayla."
                else -> "Bütün cevaplar hazır."
            }
        ) {
            Button(
                modifier = Modifier.fillMaxWidth(),
                enabled = toSave.isNotEmpty() && pending == 0 && !bookletProblem,
                onClick = { onSave(toSave) },
                shape = OptikShape.md
            ) {
                Text(if (toSave.size > 1) "${toSave.size} kitapçığı kaydet" else "Kaydet")
            }
        }
    }
}

@Composable
private fun OcrBookletDraftCard(
    index: Int,
    draft: OcrBookletDraft,
    sections: List<ManualAnswerSection>,
    bookletChoices: List<String>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onChange: (OcrBookletDraft) -> Unit
) {
    val pending = draft.pendingCount(sections)
    var editing by remember { mutableStateOf<Pair<ManualAnswerSection, Int>?>(null) }
    var bookletMenuOpen by remember { mutableStateOf(false) }
    val title = draft.booklet?.let { "$it kitapçığı" } ?: "Tablo ${index + 1}"

    ProductSettingsSection(
        title = title,
        description = "${draft.answeredCount(sections)}/${sections.sumOf { it.questionIds.size }} cevap, " +
            if (pending == 0) "kontrol tamam" else "$pending hücre bekliyor"
    ) {
        if (bookletChoices.isNotEmpty()) {
            Box(modifier = Modifier.fillMaxWidth()) {
                ProductSelectField("Kitapçık", draft.booklet ?: "Seç") { bookletMenuOpen = true }
                DropdownMenu(expanded = bookletMenuOpen, onDismissRequest = { bookletMenuOpen = false }) {
                    bookletChoices.forEach { value ->
                        DropdownMenuItem(
                            text = { Text("Kitapçık $value") },
                            onClick = {
                                onChange(draft.withBooklet(value))
                                bookletMenuOpen = false
                            }
                        )
                    }
                }
            }
        }
        TextButton(onClick = onToggle) { Text(if (expanded) "Hücreleri gizle" else "Hücreleri göster") }

        if (expanded) {
            sections.forEach { section ->
                val subjectPending = (1..section.questionIds.size).count { draft.review(section, it) != OcrCellReview.CLEAN }
                val doubtful = (1..section.questionIds.size).count { draft.review(section, it) == OcrCellReview.NEEDS_CHECK }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${section.label}, ${section.questionIds.size} soru",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall
                    )
                    if (doubtful > 0) {
                        TextButton(onClick = { onChange(draft.withConfirmedSection(section)) }) {
                            Text("$doubtful hücreyi onayla", fontSize = OptikTextSize.micro)
                        }
                    } else if (subjectPending == 0) {
                        Icon(Icons.Rounded.Check, contentDescription = "Tamam", tint = OptikTheme.result.correct)
                    }
                }
                section.questionIds.indices.toList().chunked(CELLS_PER_ROW).forEach { rowIndices ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowIndices.forEach { i ->
                            val number = i + 1
                            OcrAnswerCell(
                                modifier = Modifier.weight(1f),
                                number = number,
                                answer = draft.answers[section.questionIds[i]],
                                review = draft.review(section, number),
                                onClick = { editing = section to number }
                            )
                        }
                        repeat(CELLS_PER_ROW - rowIndices.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }

    editing?.let { (section, number) ->
        val questionId = section.questionIds[number - 1]
        val original = draft.originalCell(section, number)
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("${section.label}, $number. soru") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val read = original?.choice
                    val note = original?.note
                    Text(
                        when {
                            read == null -> "Okuyucu bu hücreyi okuyamadı."
                            note != null -> "Okunan: $read ($note)"
                            else -> "Okunan: $read"
                        },
                        fontSize = OptikTextSize.small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        section.allowedChoices.sorted().forEach { choice ->
                            AnswerBubble(
                                choice,
                                selected = draft.answers[questionId] == choice,
                                onClick = {
                                    onChange(draft.withAnswer(questionId, choice))
                                    editing = null
                                },
                                size = 46.dp
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { editing = null }) { Text("Kapat") } },
            dismissButton = {
                TextButton(onClick = {
                    onChange(draft.withoutAnswer(questionId))
                    editing = null
                }) { Text("Boş bırak") }
            }
        )
    }
}

@Composable
private fun OcrAnswerCell(
    modifier: Modifier,
    number: Int,
    answer: String?,
    review: OcrCellReview,
    onClick: () -> Unit
) {
    val status = OptikTheme.status
    val (container, content) = when (review) {
        OcrCellReview.CLEAN -> quietFill() to MaterialTheme.colorScheme.onSurface
        OcrCellReview.NEEDS_CHECK -> status.warning.container to status.warning.content
        OcrCellReview.EMPTY -> status.danger.container to status.danger.content
    }
    Surface(
        onClick = onClick,
        modifier = modifier.height(44.dp),
        shape = OptikShape.xs,
        color = container,
        contentColor = content
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("$number", style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.size(5.dp))
            Text(answer ?: "–", style = MaterialTheme.typography.titleSmall)
        }
    }
}

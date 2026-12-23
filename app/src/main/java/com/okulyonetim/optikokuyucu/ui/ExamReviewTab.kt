package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.exam.ExamParticipant
import com.okulyonetim.optikokuyucu.exam.ExamReviewItem
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTheme

/** What is still open before the results can be trusted: unclear papers and papers never read. */
@Composable
internal fun ExamReviewTab(
    items: List<ExamReviewItem>,
    unread: List<ExamParticipant>,
    hasParticipants: Boolean,
    hasPapers: Boolean,
    onOpenPaper: (String) -> Unit,
    onConfirm: (ExamReviewItem) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = OptikSpacing.page, top = OptikSpacing.sm, end = OptikSpacing.page, bottom = OptikSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)
    ) {
        if (items.isEmpty()) {
            item {
                ProductEmptyState(
                    title = if (hasPapers) "Kontrol bekleyen kağıt yok" else "Henüz kağıt okunmadı",
                    body = if (hasPapers) {
                        "Okunan bütün kağıtlar net. Sonuçları raporlayabilirsin."
                    } else {
                        "Okunamayan numaralar ve şüpheli işaretler burada listelenir."
                    }
                )
            }
        } else {
            item {
                ProductSectionTitle(
                    title = "Kontrol bekleyen ${items.size} kağıt",
                    supporting = "Kağıda dokunup eksiği düzelt.",
                    modifier = Modifier.padding(bottom = OptikSpacing.sm)
                )
            }
            itemsIndexed(items, key = { _, item -> item.scanRecordId }) { index, item ->
                ProductPanel(
                    modifier = Modifier.fillMaxWidth(),
                    shape = OptikShape.segment(index, items.size),
                    onClick = { onOpenPaper(item.scanRecordId) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = OptikSpacing.lg, end = OptikSpacing.md).padding(vertical = OptikSpacing.md),
                        horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)) {
                            Text(item.studentLabel, style = MaterialTheme.typography.titleSmall)
                            item.reasons.forEach { reason ->
                                Text(reason, style = MaterialTheme.typography.bodySmall, color = OptikTheme.status.warning.content)
                            }
                        }
                        if (item.canConfirm) {
                            ProductSecondaryButton(onClick = { onConfirm(item) }) {
                                Text("Doğru", style = MaterialTheme.typography.labelLarge)
                            }
                        } else {
                            Icon(
                                Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        if (hasParticipants) {
            val byClass = unread.groupBy { it.className }.toList()
            item {
                ProductSectionTitle(
                    title = if (unread.isEmpty()) "Bütün öğrencilerin kağıdı okundu" else "Kağıdı okunmayan ${unread.size} öğrenci",
                    supporting = if (unread.isEmpty()) null else "Sınava girmemiş ya da kağıdı atlanmış olabilir.",
                    modifier = Modifier.padding(top = OptikSpacing.lg, bottom = OptikSpacing.sm)
                )
            }
            itemsIndexed(byClass, key = { _, entry -> "unread-${entry.first}" }) { index, (className, students) ->
                ProductPanel(modifier = Modifier.fillMaxWidth(), shape = OptikShape.segment(index, byClass.size)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = OptikSpacing.lg, vertical = OptikSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
                            Text(className, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text(
                                "${students.size} öğrenci",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        students.forEach { student ->
                            Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md)) {
                                Text(
                                    student.studentNumber,
                                    modifier = Modifier.width(48.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(student.studentName, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        } else if (hasPapers) {
            item {
                ProductNotice(
                    "Kağıdı okunmayan öğrencileri görmek için sınavı düzenleyip katılımcı sınıfları seç.",
                    Modifier.padding(top = OptikSpacing.lg)
                )
            }
        }
    }
}

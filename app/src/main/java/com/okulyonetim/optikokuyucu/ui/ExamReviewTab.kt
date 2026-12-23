package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.exam.ExamParticipant
import com.okulyonetim.optikokuyucu.exam.ExamReviewItem
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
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
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (items.isEmpty()) {
            item {
                ProductEmptyState(
                    title = if (hasPapers) "Kontrol bekleyen kağıt yok" else "Henüz kağıt okunmadı",
                    body = if (hasPapers) {
                        "Okunan bütün kağıtlar net. Sonuçları raporlayabilirsiniz."
                    } else {
                        "Okunamayan numaralar ve şüpheli işaretler burada listelenecek."
                    }
                )
            }
        } else {
            item { SectionTitle("Kontrol bekleyen kağıtlar", "Kağıda dokunup eksik bilgiyi düzeltin.") }
            items(items, key = { it.scanRecordId }) { item ->
                ProductCompactCard(modifier = Modifier.fillMaxWidth(), onClick = { onOpenPaper(item.scanRecordId) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(item.studentLabel, fontSize = OptikTextSize.body, fontWeight = FontWeight.SemiBold)
                            item.reasons.forEach { reason ->
                                Text(
                                    reason,
                                    fontSize = OptikTextSize.small,
                                    color = OptikTheme.status.warning.content
                                )
                            }
                        }
                        if (item.canConfirm) {
                            OutlinedButton(onClick = { onConfirm(item) }, shape = OptikShape.md) {
                                Text("Doğru", fontSize = OptikTextSize.small)
                            }
                        } else {
                            Text("›", fontSize = OptikTextSize.heading, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }

        if (hasParticipants) {
            item {
                SectionTitle(
                    if (unread.isEmpty()) "Bütün öğrencilerin kağıdı okundu" else "Kağıdı okunmayan ${unread.size} öğrenci",
                    if (unread.isEmpty()) "Seçilen katılımcıların tamamı tarandı." else "Sınava girmemiş veya kağıdı atlanmış olabilir."
                )
            }
            unread.groupBy { it.className }.forEach { (className, students) ->
                item(key = "unread-$className") {
                    ProductCompactCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text("$className · ${students.size} öğrenci", fontSize = OptikTextSize.small, fontWeight = FontWeight.SemiBold)
                            students.forEach { student ->
                                Text(
                                    "${student.studentNumber} · ${student.studentName}",
                                    fontSize = OptikTextSize.small,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        } else if (hasPapers) {
            item {
                ProductEmptyState(
                    title = "Eksik öğrenci listesi kapalı",
                    body = "Sınavı düzenleyip katılımcı sınıfları seçerseniz kağıdı okunmayan öğrenciler burada görünür."
                )
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun SectionTitle(title: String, description: String) {
    Column(modifier = Modifier.padding(top = 4.dp)) {
        Text(title, fontSize = OptikTextSize.title, fontWeight = FontWeight.Bold)
        Text(description, fontSize = OptikTextSize.micro, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

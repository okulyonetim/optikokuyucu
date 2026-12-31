package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.exam.ExamParticipant
import com.okulyonetim.optikokuyucu.exam.ScanIntakeResult
import com.okulyonetim.optikokuyucu.exam.ScanStudentChoices
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSelection
import com.okulyonetim.optikokuyucu.omr.template.OmrRecognitionBindingsResolver
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing

/** Kaydedilen, ama kimin olduğu bilinmeyen kağıt. */
internal class NamelessPaper(val saved: ScanIntakeResult.Saved, val choices: ScanStudentChoices)

/** Numarası okunmayan kağıdın öğrencisi, kağıt daha elinizdeyken kamera ekranında seçilir. */
@Composable
internal fun ScanStudentPicker(
    paper: NamelessPaper,
    waiting: Int,
    templateSelection: ActiveTemplateSelection,
    enabled: Boolean,
    onPick: (ExamParticipant) -> Unit,
    onLater: () -> Unit
) {
    val sheet = rememberSheetPicture(paper.saved.row.scanRecordId, templateSelection)
    ProductActionSheet(title = if (waiting == 1) "Bu kağıt kimin?" else "Bu kağıt kimin? ($waiting kağıt bekliyor)", onDismiss = onLater) {
        ScanStudentPickerContent(paper, sheet, enabled, onPick, onLater)
    }
}

@Composable
internal fun ColumnScope.ScanStudentPickerContent(
    paper: NamelessPaper,
    sheet: SheetPicture?,
    enabled: Boolean,
    onPick: (ExamParticipant) -> Unit,
    onLater: () -> Unit
) {
    var query by remember(paper.saved.row.scanRecordId) { mutableStateOf("") }
    val found = remember(paper, query) { paper.choices.matching(query) }
    val number = paper.saved.row.studentNumber
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = OptikSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
    ) {
        Text(
            if (number.isBlank()) "Öğrenci numarası okunamadı. Kağıt kaydedildi, öğrencisini seç."
            else "$number numarası öğrenci listesinde yok. Kağıt kaydedildi, öğrencisini seç.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val template = sheet?.template
        val area = template?.let { form -> OmrRecognitionBindingsResolver.fromTemplate(form).studentNumberGridId?.let(form::gridArea) }
        if (sheet?.image != null && template != null && area != null) {
            val wide = area.width > area.height * 1.6
            SheetCutout(
                sheet.image, template, area, "Kağıttaki öğrenci numarası",
                Modifier.align(Alignment.CenterHorizontally).height(if (wide) 64.dp else 150.dp)
            )
        }
        ProductSearchField(query, { query = it }, "Ad, sınıf veya numara ara")
    }
    if (found.isEmpty()) Text(
        "Aramana uyan öğrenci yok.",
        modifier = Modifier.padding(horizontal = OptikSpacing.xl, vertical = OptikSpacing.lg),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    LazyColumn(
        modifier = Modifier.weight(1f, fill = false).fillMaxWidth().padding(horizontal = OptikSpacing.xl, vertical = OptikSpacing.md),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)
    ) {
        itemsIndexed(found, key = { _, student -> "${student.className} ${student.studentNumber}" }) { index, student ->
            ProductListRow(
                title = student.studentName,
                supporting = "${student.className}  ${student.studentNumber}",
                shape = OptikShape.segment(index, found.size),
                enabled = enabled,
                onClick = { onPick(student) }
            )
        }
    }
    ProductSecondaryButton(onLater, Modifier.fillMaxWidth().padding(horizontal = OptikSpacing.xl), enabled = enabled) {
        Text("Sonra seç", style = MaterialTheme.typography.labelLarge)
    }
}

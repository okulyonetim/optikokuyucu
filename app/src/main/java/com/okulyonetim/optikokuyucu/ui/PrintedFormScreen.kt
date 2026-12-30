package com.okulyonetim.optikokuyucu.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTemplateCompiler
import com.okulyonetim.optikokuyucu.omr.designer.PrintedFormDocuments
import com.okulyonetim.optikokuyucu.omr.designer.PrintedFormLesson
import com.okulyonetim.optikokuyucu.omr.designer.printedForm
import com.okulyonetim.optikokuyucu.omr.fiducial.PrintedForm
import com.okulyonetim.optikokuyucu.omr.template.OmrTemplate
import com.okulyonetim.optikokuyucu.omr.template.TemplateRect
import com.okulyonetim.optikokuyucu.ui.theme.OptikOverlay
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing

/**
 * Bir yayınevinden alınan basılı form. Kağıdın düzeni değişmez; öğretmen yalnız her derste kaç soru
 * kullanıldığını seçer. Hazır form olduğu gibi kalır, değişiklik ayrı bir form olarak kaydedilir.
 */
@Composable
internal fun PrintedFormScreen(
    document: DesignerDocument,
    /** Hazır form ise null; kaydedince yeni form oluşur. */
    savedName: String?,
    canSave: Boolean,
    onBack: () -> Unit,
    onSave: (name: String, lessons: List<PrintedFormLesson>) -> Unit
) {
    val form = document.printedForm ?: return
    val initialLessons = remember(document) { PrintedFormDocuments.zaferLessonsOf(document) }
    var lessons by remember(document) { mutableStateOf(initialLessons) }
    var name by remember(document) { mutableStateOf(savedName.orEmpty()) }
    val total = lessons.sumOf { it.questionCount }
    val changed = lessons != initialLessons || (savedName != null && name.trim() != savedName)
    val suggestedName = "${form.name}, $total soru"

    BackHandler(onBack = onBack)
    Column(modifier = Modifier.fillMaxSize()) {
        ProductTopBar(title = savedName ?: document.name, subtitle = "Hazır basılı form", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = OptikSpacing.page, end = OptikSpacing.page, bottom = OptikSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
        ) {
            ProductNotice(
                "Yazdırman gerekmez. Sınav oluştururken bu formu seç, sonra kağıdın tamamı ve kenarındaki siyah çizgiler " +
                    "görünecek şekilde okut."
            )
            ProductSettingsSection("Soru sayıları", "Her derste ilk kaç satır kullanılıyor? 0 seçersen o ders okunmaz.") {
                lessons.forEachIndexed { index, lesson ->
                    AreaStepper(lesson.name, lesson.questionCount, 0, PrintedFormDocuments.ZAFER_ROWS) { count ->
                        lessons = lessons.replaced(index, lesson.copy(questionCount = count))
                    }
                    val names = PrintedFormDocuments.zaferLessonNames[index]
                    if (names.size > 1 && lesson.questionCount > 0) {
                        Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.xs)) {
                            names.forEach { option ->
                                ProductFilterPill(option.substringBefore(' '), selected = option == lesson.name) {
                                    lessons = lessons.replaced(index, lesson.copy(name = option))
                                }
                            }
                        }
                    }
                }
                Text("Toplam $total soru", style = MaterialTheme.typography.titleSmall)
            }
            if (changed && canSave) {
                ProductTextField(
                    value = name,
                    onValueChange = { name = it.take(MAX_NAME_LENGTH) },
                    label = { Text("Form adı") },
                    placeholder = { Text(suggestedName) },
                    singleLine = true
                )
                ProductPrimaryButton(
                    text = if (savedName == null) "Kendi formum olarak kaydet" else "Kaydet",
                    enabled = total > 0,
                    onClick = { onSave(name.trim().ifBlank { suggestedName }, lessons) }
                )
            }
            val shown = remember(document, lessons) {
                if (total == 0) null else DesignerTemplateCompiler.compile(PrintedFormDocuments.zafer(lessons))
            }
            val everything = remember(document) {
                DesignerTemplateCompiler.compile(
                    PrintedFormDocuments.zafer(PrintedFormDocuments.zaferLgsLessons.map { it.copy(questionCount = PrintedFormDocuments.ZAFER_ROWS) })
                )
            }
            AreaPreview(document.space.aspectRatio.toFloat()) { drawPrintedForm(form, everything, shown) }
        }
    }
}

private fun <T> List<T>.replaced(index: Int, value: T): List<T> = mapIndexed { position, old -> if (position == index) value else old }

/** Kağıdın krokisi: okunan balonlar koyu, okunmayanlar soluk. */
private fun DrawScope.drawPrintedForm(form: PrintedForm, everything: OmrTemplate, used: OmrTemplate?) {
    val scale = size.width / form.space.width.toFloat()
    fun rect(bounds: TemplateRect, color: Color) = drawRect(
        color,
        Offset(bounds.left.toFloat() * scale, bounds.top.toFloat() * scale),
        Size(bounds.width.toFloat() * scale, bounds.height.toFloat() * scale)
    )
    val faint = OptikOverlay.formInk.copy(alpha = 0.18f)
    form.bars.forEach { rect(it, faint) }
    form.timingMarks.forEach { rect(it, OptikOverlay.formInkDark) }
    val read = used?.bubbles().orEmpty().toSet()
    val radius = form.bubbleRadius.toFloat() * scale
    (form.bubblePatches.flatten() + everything.bubbles()).distinct().forEach { point ->
        drawCircle(
            color = if (point in read) OptikOverlay.formInkDark else faint,
            radius = radius,
            center = Offset(point.x.toFloat() * scale, point.y.toFloat() * scale),
            style = Stroke(if (point in read) 1.6f else 1f)
        )
    }
}

private fun OmrTemplate.bubbles() =
    bubbleRows.flatMap { row -> row.bubbles.map { it.center } } +
        markGrids.flatMap { grid -> grid.columns.flatMap { column -> column.marks.map { it.center } } }

private const val MAX_NAME_LENGTH = 60

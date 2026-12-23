package com.okulyonetim.optikokuyucu.omr.designer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import com.okulyonetim.optikokuyucu.omr.bubble.BubbleReadResult
import com.okulyonetim.optikokuyucu.omr.bubble.QuestionState
import com.okulyonetim.optikokuyucu.omr.gallery.GalleryOmrReader
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkColumnState
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkGridReadResult
import com.okulyonetim.optikokuyucu.omr.template.OmrTemplate

data class DesignerSelfTestStep(val title: String, val passed: Boolean, val detail: String)

data class DesignerTemplateSelfTestResult(val steps: List<DesignerSelfTestStep>, val elapsedMs: Double) {
    val passed: Boolean get() = steps.all { it.passed }
}

/**
 * Phone-side, printer-free check of the form being edited.
 *
 * The form is drawn exactly as it is printed, filled in artificially and read with the same code that
 * reads photographs. An empty sheet is read as well: a title or a line printed over a bubble shows up
 * there as a mark that nobody made.
 */
object DesignerTemplateSelfTest {
    fun run(document: DesignerDocument): DesignerTemplateSelfTestResult {
        val startedAt = System.nanoTime()
        val template = DesignerTemplateCompiler.compile(document)
        val blocking = DesignerConflicts.find(document, template).filter { it.blocking }
        val steps = when {
            template.bubbleRows.isEmpty() && template.markGrids.isEmpty() ->
                listOf(DesignerSelfTestStep("Yerleşim", false, "Formda okunacak alan yok."))
            blocking.isNotEmpty() ->
                listOf(DesignerSelfTestStep("Yerleşim", false, blocking.joinToString(" ") { it.message }))
            else -> {
                val marks = DesignerSelfTestMarks.pattern(template)
                listOf(
                    read("İşaretli form", document, template, marks, markGray = 0, photographed = false),
                    read("Boş form", document, template, DesignerSelfTestMarks.EMPTY, markGray = 0, photographed = false),
                    read("Loş ve eğik çekim, kurşun kalem", document, template, marks, markGray = 96, photographed = true)
                )
            }
        }
        return DesignerTemplateSelfTestResult(steps, (System.nanoTime() - startedAt) / 1_000_000.0)
    }

    private fun read(
        title: String,
        document: DesignerDocument,
        template: OmrTemplate,
        marks: DesignerSelfTestMarks,
        markGray: Int,
        photographed: Boolean
    ): DesignerSelfTestStep {
        val sheet = DesignerGalleryTestAsset.render(
            document = document,
            markedChoicesByRow = marks.questions.mapValues { setOf(it.value) },
            markedGridChoices = marks.grids.mapValues { (_, columns) -> columns.mapValues { setOf(it.value) } },
            markGray = markGray
        )
        val picture = if (photographed) photograph(sheet) else sheet
        try {
            val result = GalleryOmrReader.readBitmap(picture, template)
            result.bitmap.recycle()
            if (!result.rectificationReady) {
                return DesignerSelfTestStep(title, false, "Köşe işaretleri bulunamadı (${result.markerCount}/${template.fiducials.size}).")
            }
            if (result.formMismatch) {
                return DesignerSelfTestStep(title, false, "Köşe işaretleri formla eşleşmiyor.")
            }
            val failures = marks.differences(document, template, result.bubbleResult, result.markGridResult)
            return DesignerSelfTestStep(
                title = title,
                passed = failures.isEmpty(),
                detail = when {
                    failures.isNotEmpty() -> "Yanlış okunan: " + failures.joinToString(" · ")
                    marks.isEmpty -> "Hiçbir yer dolu sanılmadı."
                    else -> marks.summary()
                }
            )
        } finally {
            if (picture !== sheet) picture.recycle()
            sheet.recycle()
        }
    }

    /** Dim light, a dark table around the sheet and a camera that is not held straight. */
    private fun photograph(sheet: Bitmap): Bitmap {
        val width = sheet.width.toFloat()
        val height = sheet.height.toFloat()
        val picture = Bitmap.createBitmap((width * 1.16f).toInt(), (height * 1.16f).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.drawColor(Color.rgb(52, 48, 46))
        val tilt = Matrix()
        tilt.setPolyToPoly(
            floatArrayOf(0f, 0f, width, 0f, width, height, 0f, height), 0,
            floatArrayOf(
                width * 0.09f, height * 0.05f, width * 1.08f, height * 0.08f,
                width * 1.05f, height * 1.10f, width * 0.05f, height * 1.05f
            ), 0, 4
        )
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        paint.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setScale(LIGHT, LIGHT, LIGHT, 1f) })
        canvas.drawBitmap(sheet, tilt, paint)
        return picture
    }

    private const val LIGHT = 0.55f
}

/** Which marks were drawn, and what the reader made of them. */
internal class DesignerSelfTestMarks(
    val questions: Map<String, String>,
    val grids: Map<String, Map<String, String>>
) {
    val isEmpty: Boolean get() = questions.isEmpty() && grids.isEmpty()

    fun summary(): String = listOfNotNull(
        questions.size.takeIf { it > 0 }?.let { "$it soru" },
        grids.values.sumOf { it.size }.takeIf { it > 0 }?.let { "$it numara/kitapçık sütunu" }
    ).joinToString(" ve ") + " doğru okundu."

    /** Wrongly read places as "Matematik 3, 7–9", one entry per area. */
    fun differences(
        document: DesignerDocument,
        template: OmrTemplate,
        bubbles: BubbleReadResult,
        markGrids: MarkGridReadResult
    ): List<String> {
        val reads = bubbles.questions.associateBy { it.questionId }
        return document.components.mapNotNull { component ->
            val wrong = if (component is QuestionGroupComponent) {
                List(component.questionCount) { component.startQuestion + it }.filter { number ->
                    val id = DesignerTemplateCompiler.questionReadId(component, number)
                    val expected = questions[id]
                    val read = reads[id]
                    if (expected == null) read?.state != QuestionState.BLANK
                    else read?.state != QuestionState.MARKED || read.selectedChoice != expected
                }
            } else {
                val columns = markGrids.grid(component.id)?.columns.orEmpty().associateBy { it.columnId }
                template.markGrids.first { it.id == component.id }.columns.mapIndexedNotNull { index, column ->
                    val expected = grids[component.id]?.get(column.id)
                    val read = columns[column.id]
                    val correct = if (expected == null) read?.state == MarkColumnState.BLANK
                    else read?.state == MarkColumnState.MARKED && read.selectedValue == expected
                    (index + 1).takeUnless { correct }
                }
            }
            if (wrong.isEmpty()) null else "${DesignerItems.componentName(component)} ${ranges(wrong)}"
        }
    }

    companion object {
        val EMPTY = DesignerSelfTestMarks(emptyMap(), emptyMap())

        /** Walks through the choices, so every column of bubbles is filled somewhere. */
        fun pattern(template: OmrTemplate) = DesignerSelfTestMarks(
            questions = template.bubbleRows.mapIndexed { index, row ->
                row.id to row.bubbles[index % row.bubbles.size].id
            }.toMap(),
            grids = template.markGrids.associate { grid ->
                grid.id to grid.columns.mapIndexed { index, column ->
                    column.id to column.marks[index % column.marks.size].id
                }.toMap()
            }
        )

        fun ranges(numbers: List<Int>): String {
            val groups = mutableListOf<IntRange>()
            numbers.sorted().forEach { number ->
                val last = groups.lastOrNull()
                if (last != null && last.last + 1 == number) groups[groups.lastIndex] = last.first..number
                else groups += number..number
            }
            return groups.joinToString(", ") {
                when (it.last - it.first) {
                    0 -> "${it.first}"
                    1 -> "${it.first}, ${it.last}"
                    else -> "${it.first}–${it.last}"
                }
            }
        }
    }
}

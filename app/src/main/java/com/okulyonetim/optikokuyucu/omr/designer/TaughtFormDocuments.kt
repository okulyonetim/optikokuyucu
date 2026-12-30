package com.okulyonetim.optikokuyucu.omr.designer

import com.okulyonetim.optikokuyucu.omr.fiducial.BubbleGrid
import com.okulyonetim.optikokuyucu.omr.fiducial.TaughtForm
import com.okulyonetim.optikokuyucu.omr.template.TemplatePoint
import com.okulyonetim.optikokuyucu.text.TurkishText
import kotlin.math.abs

enum class TaughtAreaKind(val label: String) {
    LESSON("Ders"),
    NUMBER("Öğrenci no"),
    BOOKLET("Kitapçık")
}

/** What a group of bubbles on a taught form stands for. */
data class TaughtArea(
    val kind: TaughtAreaKind,
    val name: String,
    val grid: BubbleGrid,
    /** Only for lessons: how many of the rows are used. */
    val questionCount: Int = grid.rows.size,
    /** Only for the number: some sheets print 1-9 and 0 below them. */
    val zeroLast: Boolean = false
) {
    /** Null when the area can be read, otherwise what is wrong with it. */
    fun problem(): String? = when (kind) {
        TaughtAreaKind.LESSON -> when {
            grid.columns.size !in 2..CHOICES.length -> "Bir derste 2 ile ${CHOICES.length} arası şık olmalı, bu alanda ${grid.columns.size} sütun var."
            !isEven(grid.columns) -> "Şıkların arası eşit değil. Yalnız bir dersin balonlarını çerçevele."
            else -> null
        }
        TaughtAreaKind.NUMBER -> when {
            grid.columns.size != 10 && grid.rows.size != 10 -> "Öğrenci numarasında her hane için 0-9 olmalı."
            !isEven(grid.columns) || !isEven(grid.rows) -> "Balonların arası eşit değil. Yalnız numara alanını çerçevele."
            digits !in 1..MAX_DIGITS -> "Öğrenci numarası en çok $MAX_DIGITS hane olabilir."
            else -> null
        }
        TaughtAreaKind.BOOKLET -> when {
            grid.columns.size > 1 && grid.rows.size > 1 -> "Kitapçık balonları tek sırada olmalı."
            maxOf(grid.columns.size, grid.rows.size) !in 2..CHOICES.length -> "Kitapçık alanında 2 ile ${CHOICES.length} arası balon olmalı."
            !isEven(grid.columns) || !isEven(grid.rows) -> "Kitapçık balonlarının arası eşit değil."
            else -> null
        }
    }

    /** Two areas can never share a bubble. */
    fun overlaps(other: TaughtArea): Boolean {
        val reach = TaughtForm.BUBBLE_RADIUS
        return grid.left < other.grid.right + reach && other.grid.left < grid.right + reach &&
            grid.top < other.grid.bottom + reach && other.grid.top < grid.bottom + reach
    }

    /** Ten values stand below each other on nearly every sheet. */
    internal val digitsAcross: Boolean get() = grid.rows.size == 10
    val digitCount: Int get() = digits
    internal val digits: Int get() = if (digitsAcross) grid.columns.size else grid.rows.size

    companion object {
        const val CHOICES = "ABCDEF"
        const val MAX_DIGITS = 9
        internal const val EVEN = 2.6

        internal fun isEven(places: List<Double>): Boolean {
            if (places.size < 3) return true
            val step = (places.last() - places.first()) / (places.size - 1)
            return places.indices.all { abs(places.first() + it * step - places[it]) <= EVEN }
        }
    }
}

/** Lessons the way they are read on paper: side by side from the left, then the next row; the other fields after them. */
fun List<TaughtArea>.inSheetOrder(): List<TaughtArea> {
    val (lessons, others) = partition { it.kind == TaughtAreaKind.LESSON }
    val rows = mutableListOf<MutableList<TaughtArea>>()
    lessons.sortedBy { it.grid.top }.forEach { area ->
        val row = rows.lastOrNull()
        if (row != null && area.grid.top - row.first().grid.top < SAME_ROW) row += area else rows += mutableListOf(area)
    }
    return rows.flatMap { row -> row.sortedBy { it.grid.left } } + others
}

private const val SAME_ROW = 60.0

/** Turns a taught form and its named areas into the document the rest of the app works with. */
object TaughtFormDocuments {
    fun document(form: TaughtForm, areas: List<TaughtArea>, id: String, name: String, version: Int = 1): DesignerDocument {
        areas.forEach { area -> area.problem()?.let { error("${area.name}: $it") } }
        val lessons = areas.inSheetOrder().filter { it.kind == TaughtAreaKind.LESSON && it.questionCount > 0 }
        require(lessons.isNotEmpty()) { "En az bir ders alanı seç." }
        require(areas.count { it.kind == TaughtAreaKind.NUMBER } <= 1) { "Yalnız bir öğrenci numarası alanı olabilir." }
        require(areas.count { it.kind == TaughtAreaKind.BOOKLET } <= 1) { "Yalnız bir kitapçık alanı olabilir." }
        areas.forEachIndexed { index, area ->
            areas.drop(index + 1).firstOrNull { it.overlaps(area) }?.let { error("${area.name} ile ${it.name} aynı balonları kullanıyor.") }
        }
        val components = areas.mapNotNull { area ->
            when (area.kind) {
                TaughtAreaKind.LESSON -> null
                TaughtAreaKind.NUMBER -> number(area)
                TaughtAreaKind.BOOKLET -> booklet(area)
            }
        } + lessons.groupBy { TurkishText.searchKey(it.name).trim() }.values.flatMapIndexed { index, parts ->
            // A long lesson is printed in two columns; the second one continues the numbers of the first.
            var next = 1
            parts.flatMapIndexed { part, area ->
                lesson(area, "answers-${index + 1}", if (part == 0) "" else "-column${part + 1}", next).also { next += area.questionCount }
            }
        }
        return DesignerDocument(
            id = id,
            version = version,
            name = name,
            space = form.space,
            fiducials = TaughtForm.fiducials(form.space),
            components = components,
            formSpec = DesignerFormSpec.forSpace(form.space).copy(
                examMode = if (lessons.distinctBy { TurkishText.searchKey(it.name).trim() }.size > 1) DesignerExamMode.MULTI_LESSON else DesignerExamMode.SINGLE_LESSON
            ),
            taughtForm = form
        )
    }

    /** The areas a document was made from, so that they can be changed later. */
    fun areasOf(document: DesignerDocument): List<TaughtArea> {
        val lessons = document.components.filterIsInstance<QuestionGroupComponent>().groupBy { it.id.substringBefore(RUN_MARK) }.values.map { parts ->
            val first = parts.first()
            val rows = parts.flatMap { part -> List(part.questionCount) { part.topY + it * part.rowGap } }
            val used = BubbleGrid(List(first.choices.size) { first.firstChoiceX + it * first.choiceGap }, rows)
            // The unused last rows are still on the sheet; without them the count could never be raised again.
            val printed = document.taughtForm?.let { TaughtFormSuggestions.gridAt(it, used.left, used.top) }
                ?.takeIf { it.columns.size == used.columns.size && it.rows.size > rows.size && abs(it.left - used.left) < SAME && abs(it.top - used.top) < SAME }
            TaughtArea(kind = TaughtAreaKind.LESSON, name = first.label, grid = printed ?: used, questionCount = rows.size)
        }
        val others = document.components.mapNotNull { component ->
            when (component) {
                is NumericGridComponent -> {
                    val across = component.orientation == NumericGridOrientation.DIGITS_HORIZONTAL
                    val values = List(component.values.size) { (if (across) component.topY else component.startX) + it * component.rowGap }
                    val digits = List(component.digits) { (if (across) component.startX else component.topY) + it * component.columnGap }
                    TaughtArea(
                        kind = TaughtAreaKind.NUMBER,
                        name = component.label,
                        grid = if (across) BubbleGrid(digits, values) else BubbleGrid(values, digits),
                        zeroLast = component.values.last() == "0"
                    )
                }
                is SingleChoiceComponent -> {
                    val along = List(component.choices.size) { it * component.gap }
                    val across = component.axis == ChoiceAxis.HORIZONTAL
                    TaughtArea(
                        kind = TaughtAreaKind.BOOKLET,
                        name = component.label,
                        grid = BubbleGrid(
                            columns = if (across) along.map { component.start.x + it } else listOf(component.start.x),
                            rows = if (across) listOf(component.start.y) else along.map { component.start.y + it }
                        )
                    )
                }
                is QuestionGroupComponent -> null
            }
        }
        return lessons + others
    }

    /** One group per run of evenly spaced rows; many sheets leave a gap after every fifth question. */
    private fun lesson(area: TaughtArea, prefix: String, column: String, firstQuestion: Int): List<QuestionGroupComponent> {
        val columns = area.grid.columns
        val rows = area.grid.rows.take(area.questionCount)
        val runs = mutableListOf<MutableList<Double>>()
        rows.forEach { row ->
            val run = runs.lastOrNull()
            if (run != null && TaughtArea.isEven(run + row)) run += row else runs += mutableListOf(row)
        }
        var next = firstQuestion
        return runs.mapIndexed { index, run ->
            QuestionGroupComponent(
                id = prefix + column + if (index == 0) "" else "$RUN_MARK${index + 1}",
                startQuestion = next,
                questionCount = run.size,
                choices = TaughtArea.CHOICES.take(columns.size).map(Char::toString),
                columns = 1,
                firstChoiceX = columns.first(),
                topY = run.first(),
                bubbleRadius = TaughtForm.BUBBLE_RADIUS,
                choiceGap = step(columns),
                rowGap = step(run),
                columnGap = step(columns) * columns.size,
                questionIdPrefix = prefix,
                label = area.name
            ).also { next += run.size }
        }
    }

    private fun number(area: TaughtArea): NumericGridComponent {
        val values = (0..9).map(Int::toString).let { if (area.zeroLast) it.drop(1) + "0" else it }
        val digits = if (area.digitsAcross) area.grid.columns else area.grid.rows
        val marks = if (area.digitsAcross) area.grid.rows else area.grid.columns
        return NumericGridComponent(
            id = "number-1",
            digits = digits.size,
            startX = area.grid.left,
            topY = area.grid.top,
            bubbleRadius = TaughtForm.BUBBLE_RADIUS,
            columnGap = step(digits),
            rowGap = step(marks),
            values = values,
            orientation = if (area.digitsAcross) NumericGridOrientation.DIGITS_HORIZONTAL else NumericGridOrientation.DIGITS_VERTICAL,
            label = area.name
        )
    }

    private fun booklet(area: TaughtArea): SingleChoiceComponent {
        val across = area.grid.columns.size > 1
        val places = if (across) area.grid.columns else area.grid.rows
        return SingleChoiceComponent(
            id = "booklet-1",
            choices = TaughtArea.CHOICES.take(places.size).map(Char::toString),
            start = TemplatePoint(area.grid.left, area.grid.top),
            bubbleRadius = TaughtForm.BUBBLE_RADIUS,
            gap = step(places),
            axis = if (across) ChoiceAxis.HORIZONTAL else ChoiceAxis.VERTICAL,
            label = area.name
        )
    }

    private const val RUN_MARK = "-part"
    private const val SAME = 3.0

    private fun step(places: List<Double>): Double =
        if (places.size < 2) TaughtForm.BUBBLE_RADIUS * 2.6 else (places.last() - places.first()) / (places.size - 1)
}

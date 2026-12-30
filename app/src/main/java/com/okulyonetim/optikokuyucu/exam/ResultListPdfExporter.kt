package com.okulyonetim.optikokuyucu.exam

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.okulyonetim.optikokuyucu.text.TurkishText
import java.io.ByteArrayOutputStream

/** Draws a [ResultList] on landscape A4 pages. */
object ResultListPdfExporter {
    fun export(list: ResultList, regular: Typeface, bold: Typeface): ByteArray {
        val output = ByteArrayOutputStream()
        val pdf = PdfDocument()
        try {
            val sheet = Sheet(list, regular, bold)
            repeat(sheet.pageCount) { index ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, index + 1).create())
                try {
                    sheet.draw(page.canvas, index)
                } finally {
                    pdf.finishPage(page)
                }
            }
            pdf.writeTo(output)
        } finally {
            pdf.close()
        }
        return output.toByteArray()
    }

    /** A lesson, or the total: three columns under one name. */
    private class Group(val title: String, val left: Float, val right: Float, val counts: (ResultListRow) -> ResultListCounts?, val average: ResultListCounts?) {
        private val small = (right - left) * 0.29f
        val edges = floatArrayOf(left, left + small, left + small * 2, right)
    }

    /** The columns of one page width. Many lessons need more than one, each beginning with the names. */
    private class Part(
        val left: Float,
        val right: Float,
        val nameRight: Float,
        val classColumn: ClosedFloatingPointRange<Float>?,
        val groups: List<Group>,
        val score: ClosedFloatingPointRange<Float>?
    )

    internal class Sheet(private val list: ResultList, regular: Typeface, bold: Typeface) {
        private val plain = Paint(TEXT_FLAGS).apply { typeface = regular; color = INK }
        private val strong = Paint(TEXT_FLAGS).apply { typeface = bold; color = INK }
        private val fill = Paint()
        private val stroke = Paint().apply { style = Paint.Style.STROKE }

        private val tableTop = if (list.school.isBlank()) 62f else 74f
        private val bodyTop = tableTop + HEADER_HEIGHT + SUBHEADER_HEIGHT
        private val bottom = PAGE_HEIGHT - MARGIN_BOTTOM - if (list.notes.isEmpty()) 0f else 12f
        private val pages = ResultListPages.of(list.rows.size, bottom - bodyTop)
        private val textSize = (pages.rowHeight * 0.5f).coerceIn(7.4f, 10f)
        private val parts = parts()

        val pageCount: Int get() = pages.sizes.size * parts.size

        fun draw(canvas: Canvas, index: Int) {
            val part = parts[index % parts.size]
            val rowPage = index / parts.size
            val from = pages.sizes.take(rowPage).sum()
            val rows = list.rows.subList(from, from + pages.sizes[rowPage])
            val last = rowPage == pages.sizes.lastIndex
            canvas.drawColor(Color.WHITE)
            drawHeading(canvas)
            drawHeader(canvas, part)
            rows.forEachIndexed { line, row -> drawRow(canvas, part, row, bodyTop + line * pages.rowHeight) }
            var end = bodyTop + rows.size * pages.rowHeight
            if (last) {
                drawAverages(canvas, part, end)
                end += pages.rowHeight
            }
            drawLines(canvas, part, rows.size, end, last)
            drawFooter(canvas, part, index, end, last)
        }

        private fun parts(): List<Part> {
            plain.textSize = textSize
            val widest = list.rows.maxOfOrNull { plain.measureText(it.name) } ?: 0f
            val chunks = list.lessons.indices.chunked(MAX_LESSONS).ifEmpty { listOf(emptyList()) }
            return chunks.mapIndexed { index, lessons ->
                val final = index == chunks.lastIndex
                val groupCount = lessons.size + if (final && list.showsTotal) 1 else 0
                val fixed = (if (list.showsClass) CLASS_WIDTH else 0f) + if (final) SCORE_WIDTH else 0f
                val room = RIGHT - LEFT - RANK_WIDTH - fixed
                val names = (widest + 12f).coerceIn(92f, 168f)
                val groupWidth = ((room - names) / groupCount.coerceAtLeast(1)).coerceAtMost(MAX_GROUP_WIDTH)
                // With few lessons the table gets narrower; nobody finds the right line across an empty page.
                val nameWidth = (room - groupCount * groupWidth).coerceIn(names, maxOf(names, WIDE_NAMES))
                val width = RANK_WIDTH + nameWidth + fixed + groupCount * groupWidth
                val start = (PAGE_WIDTH - width) / 2
                val nameRight = start + RANK_WIDTH + nameWidth
                val classRight = nameRight + if (list.showsClass) CLASS_WIDTH else 0f
                var x = classRight
                fun next(title: String, counts: (ResultListRow) -> ResultListCounts?, average: ResultListCounts?): Group =
                    Group(title, x, x + groupWidth, counts, average).also { x += groupWidth }

                val groups = lessons.map { lesson -> next(list.lessons[lesson], { it.lessons[lesson] }, list.lessonAverages[lesson]) }.toMutableList()
                val score = if (final) (x..x + SCORE_WIDTH).also { x += SCORE_WIDTH } else null
                if (final && list.showsTotal) groups += next("Toplam", { it.total }, list.totalAverage)
                Part(start, start + width, nameRight, if (list.showsClass) nameRight..classRight else null, groups, score)
            }
        }

        private fun drawHeading(canvas: Canvas) {
            if (list.school.isNotBlank()) {
                centered(canvas, list.school, LEFT, RIGHT, 38f, plain, 8.6f, MUTED)
            }
            centered(canvas, list.title, LEFT, RIGHT, tableTop - 14f, strong, 17f, NAVY)
        }

        private fun drawHeader(canvas: Canvas, part: Part) {
            val middle = tableTop + HEADER_HEIGHT
            rect(canvas, part.left, tableTop, part.right, bodyTop, HEADER)
            fun tall(text: String, left: Float, right: Float) = heading(canvas, text, left, right, tableTop, bodyTop)
            tall("Sıra", part.left, part.left + RANK_WIDTH)
            strong.color = NAVY
            strong.textSize = HEADER_TEXT
            canvas.drawText("Ad Soyad", part.left + RANK_WIDTH + NAME_INSET, baseline(tableTop, bodyTop, strong), strong)
            part.classColumn?.let { tall("Sınıf", it.start, it.endInclusive) }
            part.score?.let { tall(list.scoreLabel, it.start, it.endInclusive) }
            part.groups.forEach { group ->
                heading(canvas, group.title, group.left, group.right, tableTop, middle)
                rect(canvas, group.left, middle, group.right, bodyTop, SUBHEADER)
                listOf("D", "Y", "Net").forEachIndexed { index, label ->
                    centered(canvas, label, group.edges[index], group.edges[index + 1], baseline(middle, bodyTop, strong, 7.6f), strong, 7.6f, INK)
                }
            }
        }

        /** A heading is broken into two lines before it is made smaller. */
        private fun heading(canvas: Canvas, text: String, left: Float, right: Float, top: Float, bottom: Float) {
            strong.textSize = HEADER_TEXT
            val words = text.split(' ')
            if (strong.measureText(text) <= right - left - 6f || words.size == 1) {
                centered(canvas, text, left, right, baseline(top, bottom, strong), strong, HEADER_TEXT, NAVY)
                return
            }
            val split = (1 until words.size).minBy { count ->
                maxOf(strong.measureText(words.take(count).joinToString(" ")), strong.measureText(words.drop(count).joinToString(" ")))
            }
            val size = if (bottom - top < 26f) 7.2f else HEADER_TEXT
            val base = baseline(top, bottom, strong, size)
            centered(canvas, words.take(split).joinToString(" "), left, right, base - size * 0.56f, strong, size, NAVY)
            centered(canvas, words.drop(split).joinToString(" "), left, right, base + size * 0.56f, strong, size, NAVY)
        }

        private fun drawRow(canvas: Canvas, part: Part, row: ResultListRow, top: Float) {
            val end = top + pages.rowHeight
            tint(canvas, part, top, end)
            val base = baseline(top, end, plain, textSize)
            centered(canvas, row.rank?.toString() ?: "–", part.left, part.left + RANK_WIDTH, base, strong, textSize, INK)
            leftAligned(canvas, row.name, part.left + RANK_WIDTH, part.nameRight, base, plain)
            part.classColumn?.let { centered(canvas, row.className, it.start, it.endInclusive, base, plain, textSize, INK) }
            part.groups.forEach { group ->
                val counts = group.counts(row) ?: return@forEach
                number(canvas, whole(counts.correct), "00", group.edges[0], group.edges[1], base, plain)
                number(canvas, whole(counts.wrong), "00", group.edges[1], group.edges[2], base, plain)
                number(canvas, decimal(counts.net), "00,00", group.edges[2], group.edges[3], base, strong)
            }
            part.score?.let { column -> row.score?.let { number(canvas, decimal(it), "000,00", column.start, column.endInclusive, base, strong) } }
        }

        private fun drawAverages(canvas: Canvas, part: Part, top: Float) {
            val end = top + pages.rowHeight
            rect(canvas, part.left, top, part.right, end, BAND)
            val base = baseline(top, end, strong, textSize)
            leftAligned(canvas, "ORTALAMA", part.left + RANK_WIDTH, part.nameRight, base, strong)
            part.groups.forEach { group ->
                val average = group.average ?: return@forEach
                listOf(tenth(average.correct), tenth(average.wrong), decimal(average.net)).forEachIndexed { index, text ->
                    centered(canvas, text, group.edges[index], group.edges[index + 1], base, strong, textSize, INK, inset = 1.5f)
                }
            }
            part.score?.let { column ->
                list.scoreAverage?.let { centered(canvas, decimal(it), column.start, column.endInclusive, base, strong, textSize, INK) }
            }
        }

        /** The net is what counts and the score decides the place, so both columns are tinted. */
        private fun tint(canvas: Canvas, part: Part, top: Float, end: Float) {
            part.groups.forEach { rect(canvas, it.edges[2], top, it.edges[3], end, NET_TINT) }
            part.score?.let { rect(canvas, it.start, top, it.endInclusive, end, SCORE_TINT) }
        }

        private fun drawLines(canvas: Canvas, part: Part, rowCount: Int, end: Float, withAverages: Boolean) {
            (1..rowCount).forEach { line ->
                val y = bodyTop + line * pages.rowHeight
                if (line < rowCount) line(canvas, part.left, y, part.right, y, HAIRLINE, 0.6f)
            }
            part.groups.forEach { group ->
                (1..2).forEach { line(canvas, group.edges[it], tableTop + HEADER_HEIGHT, group.edges[it], end, HAIRLINE, 0.6f) }
            }
            val borders = part.groups.map { it.left } + listOfNotNull(part.classColumn?.start, part.score?.start) + listOf(part.left + RANK_WIDTH)
            borders.distinct().forEach { x ->
                line(canvas, x, tableTop, x, end, GROUP_LINE, 0.8f)
            }
            val averages = bodyTop + rowCount * pages.rowHeight
            if (withAverages) line(canvas, part.left, averages, part.right, averages, FRAME, 1f)
            line(canvas, part.left, bodyTop, part.right, bodyTop, GROUP_LINE, 0.8f)
            stroke.color = FRAME
            stroke.strokeWidth = 1f
            canvas.drawRect(part.left, tableTop, part.right, end, stroke)
        }

        private fun drawFooter(canvas: Canvas, part: Part, index: Int, end: Float, last: Boolean) {
            plain.textSize = 6.8f
            plain.color = MUTED
            if (last) canvas.drawText(list.notes.joinToString(" "), part.left, end + 12f, plain)
            if (pageCount > 1) centered(canvas, "Sayfa ${index + 1} / $pageCount", LEFT, RIGHT, PAGE_HEIGHT - 17f, plain, 7.4f, MUTED)
        }

        /** The commas stand below each other, and the values as a whole in the middle: [widest] sets the place. */
        private fun number(canvas: Canvas, text: String, widest: String, left: Float, right: Float, base: Float, paint: Paint) {
            paint.color = INK
            paint.textSize = textSize
            val room = right - left - 3f
            val width = maxOf(paint.measureText(widest), paint.measureText(text))
            if (width > room) paint.textSize = textSize * room / width
            val fraction = widest.substringAfter(',', "").let { if (it.isEmpty()) "" else ",$it" }
            val comma = (left + right) / 2 + minOf(width, room) / 2 - paint.measureText(fraction)
            val whole = text.substringBefore(',')
            canvas.drawText(whole, comma - paint.measureText(whole), base, paint)
            if (fraction.isNotEmpty()) canvas.drawText(text.removePrefix(whole), comma, base, paint)
        }

        private fun centered(
            canvas: Canvas, text: String, left: Float, right: Float, base: Float, paint: Paint, size: Float, color: Int, inset: Float = 3f
        ) {
            paint.color = color
            paint.textSize = size
            val room = right - left - inset * 2
            val width = paint.measureText(text)
            if (width > room) paint.textSize = maxOf(size * room / width, size * 0.6f)
            val fitted = shortened(text, paint, room)
            canvas.drawText(fitted, (left + right - paint.measureText(fitted)) / 2, base, paint)
        }

        private fun leftAligned(canvas: Canvas, text: String, left: Float, right: Float, base: Float, paint: Paint) {
            paint.color = INK
            paint.textSize = textSize
            val room = right - left - NAME_INSET * 1.5f
            val width = paint.measureText(text)
            if (width > room) paint.textSize = maxOf(textSize * room / width, textSize * 0.8f)
            canvas.drawText(shortened(text, paint, room), left + NAME_INSET, base, paint)
        }

        private fun shortened(text: String, paint: Paint, room: Float): String {
            if (paint.measureText(text) <= room + 0.5f) return text
            var end = text.length
            while (end > 0 && paint.measureText(text.substring(0, end).trimEnd() + "…") > room) end--
            return text.substring(0, end).trimEnd() + "…"
        }

        /** Capitals and digits, not the invisible room for accents, are centred between [top] and [bottom]. */
        private fun baseline(top: Float, bottom: Float, paint: Paint, size: Float = paint.textSize): Float =
            (top + bottom) / 2 + size * CAP_HEIGHT / 2

        private fun rect(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, color: Int) {
            fill.color = color
            canvas.drawRect(left, top, right, bottom, fill)
        }

        private fun line(canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float) {
            stroke.color = color
            stroke.strokeWidth = width
            canvas.drawLine(x1, y1, x2, y2, stroke)
        }
    }

    private fun whole(value: Double): String = value.toInt().toString()
    private fun tenth(value: Double): String = String.format(TurkishText.LOCALE, "%.1f", value)
    private fun decimal(value: Double): String = String.format(TurkishText.LOCALE, "%.2f", value)

    internal const val PAGE_WIDTH = 842
    internal const val PAGE_HEIGHT = 595
    private const val LEFT = 28f
    private const val RIGHT = PAGE_WIDTH - 28f
    private const val MARGIN_BOTTOM = 34f
    private const val HEADER_HEIGHT = 21f
    private const val SUBHEADER_HEIGHT = 15f
    private const val HEADER_TEXT = 8.4f
    private const val RANK_WIDTH = 28f
    private const val CLASS_WIDTH = 34f
    private const val SCORE_WIDTH = 56f
    private const val MAX_GROUP_WIDTH = 112f
    private const val WIDE_NAMES = 230f
    private const val NAME_INSET = 5f
    private const val CAP_HEIGHT = 0.72f
    private const val MAX_LESSONS = 8

    /** Letter widths are not rounded to whole points, which would tear small text apart. */
    private const val TEXT_FLAGS = Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG

    private val INK = Color.rgb(24, 30, 42)
    private val NAVY = Color.rgb(34, 51, 84)
    private val MUTED = Color.rgb(92, 101, 117)
    /** Only light fills: they spare the toner of the school and stay readable on a copy. */
    private val HEADER = Color.rgb(217, 227, 242)
    private val SUBHEADER = Color.rgb(236, 241, 249)
    private val BAND = Color.rgb(226, 234, 246)
    private val NET_TINT = Color.rgb(245, 248, 252)
    private val SCORE_TINT = Color.rgb(255, 247, 224)
    private val HAIRLINE = Color.rgb(212, 219, 230)
    private val GROUP_LINE = Color.rgb(150, 164, 189)
    private val FRAME = Color.rgb(92, 110, 145)
}

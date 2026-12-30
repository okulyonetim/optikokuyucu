package com.okulyonetim.optikokuyucu.exam.outcome

import com.okulyonetim.optikokuyucu.exam.REPORT_TEXT_FLAGS
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.okulyonetim.optikokuyucu.exam.ExamReport
import com.okulyonetim.optikokuyucu.exam.ReportColors
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** A4 class report: one row per outcome, weakest first. Every page keeps the same outer margins. */
object OutcomeReportPdfExporter {
    const val MIME_TYPE = "application/pdf"

    fun export(
        report: ExamReport,
        className: String?,
        results: List<OutcomeResult>,
        typeface: Typeface?
    ): ByteArray {
        require(results.isNotEmpty()) { "Raporlanacak kazanım bulunamadı." }
        val normal = typeface ?: Typeface.create("sans-serif", Typeface.NORMAL)
        val style = Style(normal, Typeface.create(normal, Typeface.BOLD))
        val rows = results.map { result ->
            val lesson = result.lessonId?.let(report::lessonName)
            Row(result, wrap(listOfNotNull(lesson, result.outcome).joinToString(" · "), style.body, OUTCOME_WIDTH - 12f))
        }
        val pages = paginate(rows)
        val pdf = PdfDocument()
        try {
            pages.forEachIndexed { index, pageRows ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, index + 1).create())
                try {
                    drawPage(page.canvas, report, className, results, pageRows, index + 1, pages.size, style)
                } finally {
                    pdf.finishPage(page)
                }
            }
            return ByteArrayOutputStream().also(pdf::writeTo).toByteArray()
        } finally {
            pdf.close()
        }
    }

    private fun paginate(rows: List<Row>): List<List<Row>> {
        val available = PAGE_HEIGHT - MARGIN_BOTTOM - FOOTER_HEIGHT - TABLE_TOP - HEADER_HEIGHT
        val pages = mutableListOf(mutableListOf<Row>())
        var used = 0f
        rows.forEach { row ->
            if (pages.last().isNotEmpty() && used + row.height > available) {
                pages += mutableListOf<Row>()
                used = 0f
            }
            pages.last() += row
            used += row.height
        }
        return pages
    }

    private fun drawPage(
        canvas: Canvas,
        report: ExamReport,
        className: String?,
        results: List<OutcomeResult>,
        rows: List<Row>,
        pageNumber: Int,
        pageCount: Int,
        style: Style
    ) {
        canvas.drawColor(Color.WHITE)
        val width = RIGHT - LEFT
        canvas.drawText(fit("Kazanım Raporu · ${report.examName}", style.title, width), LEFT, MARGIN_TOP + 14f, style.title)
        val scope = listOf(report.schoolName, className ?: "Tüm sınıflar").filter(String::isNotBlank).joinToString(" · ")
        canvas.drawText(fit(scope, style.body, width), LEFT, MARGIN_TOP + 31f, style.body)
        canvas.drawText(
            "${results.size} kazanım · ${results.count { it.isMissing }} eksik (yarıdan az doğru)",
            LEFT, MARGIN_TOP + 46f, style.body
        )

        style.fill.color = HEADER_FILL
        canvas.drawRect(LEFT, TABLE_TOP, RIGHT, TABLE_TOP + HEADER_HEIGHT, style.fill)
        val headerBaseline = TABLE_TOP + HEADER_HEIGHT / 2f + 3.4f
        canvas.drawText("Kazanım", LEFT + 6f, headerBaseline, style.header)
        canvas.drawText("Soru", QUESTION_LEFT + 6f, headerBaseline, style.header)
        canvas.drawText("Doğru", RATE_LEFT + 6f, headerBaseline, style.header)

        var top = TABLE_TOP + HEADER_HEIGHT
        rows.forEach { row ->
            val result = row.result
            if (result.isMissing) {
                style.fill.color = MISSING_FILL
                canvas.drawRect(LEFT, top, RIGHT, top + row.height, style.fill)
            }
            row.lines.forEachIndexed { index, line ->
                canvas.drawText(line, LEFT + 6f, top + 14f + index * LINE_HEIGHT, style.body)
            }
            canvas.drawText(
                fit(result.questions.joinToString(", "), style.body, RATE_LEFT - QUESTION_LEFT - 12f),
                QUESTION_LEFT + 6f, top + 14f, style.body
            )
            canvas.drawText(
                "%${(result.rate * 100).roundToInt()}  (${result.correct}/${result.answered})",
                RATE_LEFT + 6f, top + 14f, style.strong
            )
            top += row.height
            canvas.drawLine(LEFT, top, RIGHT, top, style.line)
        }
        canvas.drawText("Sayfa $pageNumber / $pageCount", LEFT, PAGE_HEIGHT - MARGIN_BOTTOM, style.body)
    }

    private fun wrap(text: String, paint: Paint, width: Float): List<String> {
        val lines = mutableListOf<String>()
        var current = ""
        text.split(' ').filter(String::isNotEmpty).forEach { word ->
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= width || current.isEmpty()) {
                current = candidate
            } else {
                lines += current
                current = word
            }
        }
        if (current.isNotEmpty()) lines += current
        return if (lines.size <= MAX_LINES) lines.map { fit(it, paint, width) } else {
            lines.take(MAX_LINES - 1).map { fit(it, paint, width) } +
                fit(lines.drop(MAX_LINES - 1).joinToString(" "), paint, width)
        }
    }

    private fun fit(text: String, paint: Paint, width: Float): String {
        if (paint.measureText(text) <= width) return text
        var end = text.length
        while (end > 0 && paint.measureText(text.substring(0, end) + "…") > width) end--
        return text.substring(0, end) + "…"
    }

    private class Row(val result: OutcomeResult, val lines: List<String>) {
        val height: Float = max(22f, 9f + lines.size * LINE_HEIGHT)
    }

    private class Style(normal: Typeface, bold: Typeface) {
        val title = text(15f, ReportColors.NAVY, bold)
        val body = text(9f, ReportColors.INK, normal)
        val strong = text(9f, Color.BLACK, bold)
        val header = text(9f, ReportColors.NAVY, bold)
        val fill = Paint().apply { style = Paint.Style.FILL }
        val line = Paint().apply { color = ReportColors.HAIRLINE; strokeWidth = 0.6f }

        private fun text(size: Float, color: Int, face: Typeface) = Paint(REPORT_TEXT_FLAGS).apply {
            textSize = size
            this.color = color
            typeface = face
        }
    }

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val LEFT = 40f
    private const val RIGHT = 555f
    private const val MARGIN_TOP = 40f
    private const val MARGIN_BOTTOM = 40f
    private const val FOOTER_HEIGHT = 18f
    private const val TABLE_TOP = 98f
    private const val HEADER_HEIGHT = 22f
    private const val QUESTION_LEFT = 380f
    private const val RATE_LEFT = 475f
    private const val OUTCOME_WIDTH = QUESTION_LEFT - LEFT
    private const val LINE_HEIGHT = 12f
    private const val MAX_LINES = 4
    private val HEADER_FILL = ReportColors.HEADER
    private val MISSING_FILL = Color.rgb(253, 238, 232)
}

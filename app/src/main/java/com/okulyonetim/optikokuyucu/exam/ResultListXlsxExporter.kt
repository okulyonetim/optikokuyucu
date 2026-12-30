package com.okulyonetim.optikokuyucu.exam

import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The same list as [ResultListPdfExporter] as a workbook: real numbers and formulas, ready to print. */
object ResultListXlsxExporter {
    fun export(list: ResultList): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            fun put(path: String, content: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            put("[Content_Types].xml", CONTENT_TYPES)
            put("_rels/.rels", PACKAGE_RELATIONSHIPS)
            put("xl/workbook.xml", workbook(headerRow(list)))
            put("xl/_rels/workbook.xml.rels", WORKBOOK_RELATIONSHIPS)
            put("xl/styles.xml", styles())
            put("xl/worksheets/sheet1.xml", sheet(list))
        }
        return output.toByteArray()
    }

    private class Column(val width: Double, val style: Int, val averageStyle: Int, val value: (ResultListRow) -> Double?, val average: Double?)

    private fun headerRow(list: ResultList): Int = if (list.school.isBlank()) 2 else 3

    private fun sheet(list: ResultList): String {
        val numbers = mutableListOf<Column>()
        val groups = mutableListOf<Pair<String, Int>>()
        fun group(title: String, average: ResultListCounts?, counts: (ResultListRow) -> ResultListCounts?) {
            groups += title to 3
            numbers += Column(6.7, COUNT, COUNT_AVERAGE, { counts(it)?.correct }, average?.correct)
            numbers += Column(6.7, COUNT, COUNT_AVERAGE, { counts(it)?.wrong }, average?.wrong)
            numbers += Column(7.7, NET, AVERAGE, { counts(it)?.net }, average?.net)
        }
        list.lessons.forEachIndexed { index, lesson -> group(lesson, list.lessonAverages[index]) { it.lessons[index] } }
        groups += list.scoreLabel to 1
        numbers += Column(10.7, SCORE, AVERAGE, { it.score }, list.scoreAverage)
        if (list.showsTotal) group("Toplam", list.totalAverage) { it.total }

        val texts = if (list.showsClass) 3 else 2
        val columnCount = texts + numbers.size
        val last = columnName(columnCount)
        val top = headerRow(list)
        val first = top + 2
        val end = first + list.rows.size - 1
        val merges = mutableListOf<String>()

        val rows = buildString {
            var line = 1
            if (list.school.isNotBlank()) {
                row(line, 18.0) { append(text(1, line, list.school, SCHOOL)) }
                merges += "A$line:$last$line"
                line++
            }
            row(line, 30.0) { append(text(1, line, list.title, TITLE)) }
            merges += "A$line:$last$line"

            row(top, 24.0) {
                val names = listOfNotNull("Sıra", "Ad Soyad", "Sınıf".takeIf { list.showsClass })
                names.forEachIndexed { index, name ->
                    append(text(index + 1, top, name, if (index == 1) HEADER_LEFT else HEADER))
                    merges += "${columnName(index + 1)}$top:${columnName(index + 1)}${top + 1}"
                }
                var column = texts + 1
                groups.forEach { (title, width) ->
                    repeat(width) { append(text(column + it, top, title.takeIf { _ -> it == 0 }.orEmpty(), HEADER)) }
                    merges += if (width == 1) "${columnName(column)}$top:${columnName(column)}${top + 1}"
                    else "${columnName(column)}$top:${columnName(column + width - 1)}$top"
                    column += width
                }
            }
            row(top + 1, 18.0) {
                repeat(texts) { append(text(it + 1, top + 1, "", HEADER)) }
                var column = texts + 1
                groups.forEach { (_, width) ->
                    if (width == 1) append(text(column, top + 1, "", HEADER))
                    else listOf("D", "Y", "Net").forEachIndexed { index, label -> append(text(column + index, top + 1, label, SUBHEADER)) }
                    column += width
                }
            }
            list.rows.forEachIndexed { index, row ->
                val number = first + index
                row(number, 18.0) {
                    append(if (row.rank == null) text(1, number, "–", RANK) else number(1, number, row.rank.toDouble(), RANK))
                    append(text(2, number, row.name, NAME))
                    if (list.showsClass) append(text(3, number, row.className, CENTER))
                    numbers.forEachIndexed { offset, column ->
                        append(number(texts + 1 + offset, number, column.value(row), column.style))
                    }
                }
            }
            row(end + 1, 20.0) {
                append(text(1, end + 1, "", AVERAGE))
                append(text(2, end + 1, "ORTALAMA", AVERAGE_NAME))
                if (list.showsClass) append(text(3, end + 1, "", AVERAGE))
                numbers.forEachIndexed { offset, column ->
                    val name = columnName(texts + 1 + offset)
                    append(
                        number(texts + 1 + offset, end + 1, column.average, column.averageStyle, formula = "AVERAGE($name$first:$name$end)")
                    )
                }
            }
            if (list.notes.isNotEmpty()) {
                row(end + 2, 16.0) { append(text(1, end + 2, list.notes.joinToString(" "), NOTE)) }
                merges += "A${end + 2}:$last${end + 2}"
            }
        }
        val nameWidth = (list.rows.maxOfOrNull { it.name.length } ?: 0).coerceIn(16, 34) * 1.25 + 1
        val widths = listOfNotNull(6.0, nameWidth, 8.0.takeIf { list.showsClass }) + numbers.map { it.width }
        return buildString {
            append(XML).append("<worksheet xmlns=\"$MAIN\"><sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr>")
            append("<sheetViews><sheetView showGridLines=\"0\" workbookViewId=\"0\"><pane xSplit=\"2\" ySplit=\"${first - 1}\" ")
            append("topLeftCell=\"C$first\" activePane=\"bottomRight\" state=\"frozen\"/></sheetView></sheetViews><cols>")
            widths.forEachIndexed { index, width ->
                append("<col min=\"${index + 1}\" max=\"${index + 1}\" width=\"${plain(width)}\" customWidth=\"1\"/>")
            }
            append("</cols><sheetData>").append(rows).append("</sheetData>")
            append("<mergeCells count=\"${merges.size}\">")
            merges.forEach { append("<mergeCell ref=\"$it\"/>") }
            append("</mergeCells><printOptions horizontalCentered=\"1\"/>")
            append("<pageMargins left=\"0.4\" right=\"0.4\" top=\"0.55\" bottom=\"0.55\" header=\"0.3\" footer=\"0.3\"/>")
            append("<pageSetup paperSize=\"9\" orientation=\"landscape\" fitToWidth=\"1\" fitToHeight=\"0\"/></worksheet>")
        }
    }

    private fun StringBuilder.row(number: Int, height: Double, cells: StringBuilder.() -> Unit) {
        append("<row r=\"$number\" ht=\"${plain(height)}\" customHeight=\"1\">")
        cells()
        append("</row>")
    }

    private fun text(column: Int, row: Int, value: String, style: Int): String = if (value.isEmpty()) {
        "<c r=\"${columnName(column)}$row\" s=\"$style\"/>"
    } else {
        "<c r=\"${columnName(column)}$row\" s=\"$style\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${escape(value)}</t></is></c>"
    }

    private fun number(column: Int, row: Int, value: Double?, style: Int, formula: String? = null): String {
        if (value == null) return text(column, row, "", style)
        return "<c r=\"${columnName(column)}$row\" s=\"$style\">${formula?.let { "<f>$it</f>" }.orEmpty()}<v>${plain(value)}</v></c>"
    }

    private fun plain(value: Double): String =
        String.format(Locale.ROOT, "%.4f", value).trimEnd('0').trimEnd('.')

    private fun columnName(index: Int): String {
        var rest = index
        val name = StringBuilder()
        while (rest > 0) {
            rest--
            name.append('A' + rest % 26)
            rest /= 26
        }
        return name.reverse().toString()
    }

    private fun escape(value: String): String = value.filter { it.code >= 0x20 }
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun workbook(top: Int): String = "$XML<workbook xmlns=\"$MAIN\" xmlns:r=\"$OFFICE\"><sheets>" +
        "<sheet name=\"Sonuçlar\" sheetId=\"1\" r:id=\"rId1\"/></sheets><definedNames>" +
        "<definedName name=\"_xlnm.Print_Titles\" localSheetId=\"0\">'Sonuçlar'!\$${top}:\$${top + 1}</definedName></definedNames></workbook>"

    private fun styles(): String {
        fun font(size: Double, color: String, bold: Boolean) =
            "<font>${if (bold) "<b/>" else ""}<sz val=\"${plain(size)}\"/><color rgb=\"FF$color\"/><name val=\"Calibri\"/><family val=\"2\"/></font>"
        val fonts = listOf(
            font(11.0, "181E2A", false), font(11.0, "181E2A", true), font(11.0, "FFFFFF", true),
            font(18.0, "223354", true), font(10.0, "5C6575", false), font(9.0, "5C6575", false)
        )
        val fills = listOf("<patternFill patternType=\"none\"/>", "<patternFill patternType=\"gray125\"/>") +
            listOf("223354", "DAE2EF", "F1F5FA", "FFF2D0").map {
                "<patternFill patternType=\"solid\"><fgColor rgb=\"FF$it\"/><bgColor indexed=\"64\"/></patternFill>"
            }
        val sides = listOf("left", "right", "top", "bottom").joinToString("") { "<$it style=\"thin\"><color rgb=\"FFB4BFD1\"/></$it>" }
        fun cell(font: Int, fill: Int, border: Int, align: String, format: Int = 0, wrap: Boolean = false) =
            "<xf numFmtId=\"$format\" fontId=\"$font\" fillId=\"$fill\" borderId=\"$border\" xfId=\"0\" applyNumberFormat=\"1\" applyFont=\"1\" " +
                "applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"$align\" vertical=\"center\"" +
                "${if (align == "left") " indent=\"1\"" else ""}${if (wrap) " wrapText=\"1\"" else ""}/></xf>"
        // The order is that of the constants below. Format 1 is "0", format 2 is "0.00".
        val cells = listOf(
            cell(0, 0, 0, "general"),
            cell(4, 0, 0, "center"), cell(3, 0, 0, "center"), cell(2, 2, 1, "center", wrap = true), cell(2, 2, 1, "left"),
            cell(1, 3, 1, "center"), cell(1, 0, 1, "center", 1), cell(0, 0, 1, "left"), cell(0, 0, 1, "center"),
            cell(0, 0, 1, "center", 1), cell(1, 4, 1, "center", 2), cell(1, 5, 1, "center", 2),
            cell(1, 3, 1, "center", 2), cell(1, 3, 1, "left"), cell(5, 0, 0, "left"), cell(1, 3, 1, "center", ONE_DECIMAL)
        )
        return "$XML<styleSheet xmlns=\"$MAIN\"><numFmts count=\"1\"><numFmt numFmtId=\"$ONE_DECIMAL\" formatCode=\"0.0\"/></numFmts><fonts count=\"${fonts.size}\">${fonts.joinToString("")}</fonts>" +
            "<fills count=\"${fills.size}\">${fills.joinToString("") { "<fill>$it</fill>" }}</fills>" +
            "<borders count=\"2\"><border><left/><right/><top/><bottom/><diagonal/></border><border>$sides<diagonal/></border></borders>" +
            "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
            "<cellXfs count=\"${cells.size}\">${cells.joinToString("")}</cellXfs>" +
            "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>"
    }

    private const val SCHOOL = 1
    private const val TITLE = 2
    private const val HEADER = 3
    private const val HEADER_LEFT = 4
    private const val SUBHEADER = 5
    private const val RANK = 6
    private const val NAME = 7
    private const val CENTER = 8
    private const val COUNT = 9
    private const val NET = 10
    private const val SCORE = 11
    private const val AVERAGE = 12
    private const val AVERAGE_NAME = 13
    private const val NOTE = 14
    private const val COUNT_AVERAGE = 15
    private const val ONE_DECIMAL = 164

    private const val XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
    private const val MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val OFFICE = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val PACKAGE = "http://schemas.openxmlformats.org/package/2006"
    private const val TYPES = "application/vnd.openxmlformats-officedocument.spreadsheetml"
    private const val CONTENT_TYPES = "$XML<Types xmlns=\"$PACKAGE/content-types\">" +
        "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
        "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
        "<Override PartName=\"/xl/workbook.xml\" ContentType=\"$TYPES.sheet.main+xml\"/>" +
        "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"$TYPES.worksheet+xml\"/>" +
        "<Override PartName=\"/xl/styles.xml\" ContentType=\"$TYPES.styles+xml\"/></Types>"
    private const val PACKAGE_RELATIONSHIPS = "$XML<Relationships xmlns=\"$PACKAGE/relationships\">" +
        "<Relationship Id=\"rId1\" Type=\"$OFFICE/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>"
    private const val WORKBOOK_RELATIONSHIPS = "$XML<Relationships xmlns=\"$PACKAGE/relationships\">" +
        "<Relationship Id=\"rId1\" Type=\"$OFFICE/worksheet\" Target=\"worksheets/sheet1.xml\"/>" +
        "<Relationship Id=\"rId2\" Type=\"$OFFICE/styles\" Target=\"styles.xml\"/></Relationships>"
}

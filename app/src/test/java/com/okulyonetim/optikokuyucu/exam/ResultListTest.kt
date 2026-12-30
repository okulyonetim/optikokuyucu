package com.okulyonetim.optikokuyucu.exam

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResultListTest {
    @Test
    fun `the heading names the class and the exam in capitals`() {
        fun title(name: String, listed: List<String>, all: List<String> = listed) =
            ResultList.titleOf(report(name, all.map { row(it) }), listed.map { row(it) })

        assertEquals("7. SINIF ZAFER DENEME SONUÇLARI", title("Zafer Deneme", listOf("7-A")))
        assertEquals("7. SINIF ZAFER DENEME SONUÇLARI", title("Zafer Deneme", listOf("7-A", "7-B")))
        assertEquals("7-A SINIFI ZAFER DENEME SONUÇLARI", title("Zafer Deneme", listOf("7-A"), listOf("7-A", "7-B")))
        assertEquals("7-A VE 7-C SINIFLARI DENEME 1 SONUÇLARI", title("Deneme 1", listOf("7-C", "7-A"), listOf("7-A", "7-B", "7-C")))
        assertEquals("5, 6 VE 10. SINIFLAR DİL SINAVI SONUÇLARI", title("Dil Sınavı", listOf("10-A", "6-A", "5-B")))
        // The class in the name of the exam is not repeated, another grade in it stays.
        assertEquals("5. SINIF SÜREÇ DEĞERLENDİRME SINAVI 1 SONUÇLARI", title("5.SINIF SÜREÇ DEĞERLENDİRME SINAVI 1", listOf("5-A")))
        assertEquals("6-B SINIFI ZAFER SONUÇLARI", title("6. Sınıf Zafer", listOf("6-B"), listOf("6-A", "6-B")))
        assertEquals("7. SINIF 8. SINIF DENEMESİ SONUÇLARI", title("8. Sınıf Denemesi", listOf("7-A")))
        assertEquals("YIL SONU SONUÇLARI", title("Yıl Sonu Sonuçları", listOf("")))
    }

    @Test
    fun `lessons ranks and averages follow the list`() {
        val rows = listOf(
            row("7-A", 410.0, "din" to (8 to 2), "turkce" to (15 to 3)),
            row("7-B", 380.004, "din" to (6 to 0), "turkce" to (12 to 6)),
            row("7-B", 380.0, "din" to (4 to 1), "turkce" to (12 to 0)),
            row("7-A", 300.0, "din" to (2 to 1), "turkce" to (9 to 3)),
            row("7-A", null, "din" to (0 to 0), "turkce" to (2 to 0))
        )
        val list = ResultList.of(report("Deneme", rows), rows)

        assertEquals(listOf("Türkçe", "Din Kültürü"), list.lessons)
        assertEquals(listOf(1, 2, 2, 4, null), list.rows.map { it.rank })
        assertTrue(list.showsClass && list.showsTotal)
        assertEquals(ResultListCounts(15.0, 3.0, 14.0), list.rows.first().lessons.first())
        assertEquals(10.0, requireNotNull(list.lessonAverages[0]).correct, 0.0001)
        assertEquals(4.0, requireNotNull(list.lessonAverages[1]).correct, 0.0001)
        assertEquals(367.501, requireNotNull(list.scoreAverage), 0.0001)
        assertEquals(14.0, requireNotNull(list.totalAverage).correct, 0.0001)
        assertTrue(list.notes.first().contains("kontrol bekliyor"))

        assertEquals(listOf("Din Kültürü"), ResultList.of(report("Deneme", rows), rows, setOf("din")).lessons)
        assertEquals("VELİ TOPLANTISI", ResultList.of(report("Deneme", rows), rows, title = " Veli toplantısı ").title)
        val single = listOf(row("7-A", 90.0, "genel" to (18 to 2)))
        assertFalse(ResultList.of(report("Yazılı", single), single).showsTotal)
    }

    @Test
    fun `a class fits on one page and longer lists are spread evenly`() {
        assertEquals(listOf(32), ResultListPages.of(32, 440f).sizes)
        (1..400).forEach { count ->
            val pages = ResultListPages.of(count, 440f)
            val lines = pages.sizes.dropLast(1) + (pages.sizes.last() + 1)
            assertEquals(count, pages.sizes.sum())
            assertTrue("$count", lines.all { it * pages.rowHeight <= 440.01f })
            assertTrue("$count", pages.sizes.last() >= 1 && lines.max() - lines.min() <= 1)
            assertTrue("$count", pages.rowHeight in ResultListPages.MIN_ROW..ResultListPages.MAX_ROW)
        }
    }

    @Test
    fun `the workbook holds numbers formulas and well formed parts`() {
        val rows = listOf(
            row("7-A", 410.25, "turkce" to (15 to 3), "matematik" to (10 to 4), name = "ALİ & <VELİ>"),
            row("7-A", null, "turkce" to (12 to 6), "matematik" to (8 to 1))
        )
        val parts = unzip(ResultListXlsxExporter.export(ResultList.of(report("Deneme", rows), rows)))
        parts.values.forEach { DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ByteArrayInputStream(it.toByteArray())) }
        val sheet = parts.getValue("xl/worksheets/sheet1.xml")

        assertTrue(sheet.contains(">OKUL<") && sheet.contains(">7. SINIF DENEME SONUÇLARI<"))
        assertTrue(sheet.contains("<c r=\"I5\" s=\"11\"><v>410.25</v></c>"))
        assertTrue(sheet.contains("<c r=\"I6\" s=\"11\"/>"))
        assertTrue(sheet.contains("<c r=\"C7\" s=\"15\"><f>AVERAGE(C5:C6)</f><v>13.5</v></c>"))
        assertTrue(sheet.contains("orientation=\"landscape\"") && sheet.contains("ALİ &amp; &lt;VELİ&gt;"))
        assertNull(Regex("s=\"(1[6-9]|[2-9]\\d)\"").find(sheet))
    }

    private var next = 0

    private fun report(name: String, rows: List<ExamReportRow>) =
        ExamReport("exam", name, "Okul", 1L, rows, ExamScoringType.NORMAL)

    private fun row(
        className: String,
        points: Double? = 1.0,
        vararg lessons: Pair<String, Pair<Int, Int>>,
        name: String = "Öğrenci"
    ): ExamReportRow {
        val scores = lessons.map { (id, counts) ->
            ExamLessonScore(id, counts.first, counts.second, 0, 0, 0, 0, counts.first - counts.second / 3.0)
        }
        return ExamReportRow(
            ordinal = 1, scanRecordId = "scan-${next++}", studentName = name, className = className, studentNumber = "1",
            bookletCode = "A", capturedAtEpochMs = 1L, correct = scores.sumOf { it.correct }, wrong = scores.sumOf { it.wrong },
            blank = 0, doubleMark = 0, suspicious = 0, noKey = 0, points = points, maximumPoints = 500.0,
            status = if (points == null) ExamReportRowStatus.REVIEW_REQUIRED else ExamReportRowStatus.SCORED,
            net = scores.sumOf { it.net }, lessons = scores
        )
    }

    private fun unzip(bytes: ByteArray): Map<String, String> = ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes().toString(Charsets.UTF_8) }
    }
}

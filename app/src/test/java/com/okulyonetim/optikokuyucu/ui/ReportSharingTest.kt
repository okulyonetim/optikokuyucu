package com.okulyonetim.optikokuyucu.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ReportSharingTest {
    @Test
    fun `the file is called like the report`() {
        assertEquals("7. SINIF ZAFER DENEME SONUÇLARI", ReportSharing.fileName("7. SINIF ZAFER DENEME SONUÇLARI"))
        assertEquals("5 A 6 B Deneme", ReportSharing.fileName("  5/A: 6\\B  \"Deneme\"? "))
        assertEquals("Rapor", ReportSharing.fileName(" ../ "))
        assertEquals(80, ReportSharing.fileName("a".repeat(200)).length)
    }

    @Test
    fun `only the empty end of a page is cut off`() {
        assertEquals(620, ReportSharing.heightWithoutEmptyBottom(1000, 20) { it > 599 })
        assertEquals(1000, ReportSharing.heightWithoutEmptyBottom(1000, 20) { it > 990 })
        assertEquals(1000, ReportSharing.heightWithoutEmptyBottom(1000, 20) { it < 999 })
        assertEquals(1000, ReportSharing.heightWithoutEmptyBottom(1000, 20) { true })
    }
}

package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswer
import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswerState
import com.okulyonetim.optikokuyucu.omr.results.ScanRecord
import com.okulyonetim.optikokuyucu.omr.results.ScanSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NamelessSheetsTest {
    private var now = 0L
    private val sheets = NamelessSheets { now }

    private fun record(id: String, answers: String) = ScanRecord(
        id, "form", 1, 1L, ScanSource.LIVE_CAMERA, 1000, 1414, .9, .9, 30.0,
        answers.mapIndexed { index, answer -> RecordedAnswer("q$index", RecordedAnswerState.MARKED, "$answer", .8, emptyMap()) }, emptyList()
    )

    @Test
    fun `the same sheet is known again for a short while`() {
        sheets.remember(record("one", "ABCDABCDABCDABCDABCD"))
        now = 40_000
        // One mark may be read differently from another angle.
        assertEquals("one", sheets.seenBefore(record("two", "ABCDABCDABCDABCDABCA")))
        now = 80_000
        assertEquals("one", sheets.seenBefore(record("three", "ABCDABCDABCDABCDABCD")))
        now = 130_000
        assertNull(sheets.seenBefore(record("four", "ABCDABCDABCDABCDABCD")))
    }

    @Test
    fun `another sheet without a number is a new one`() {
        sheets.remember(record("one", "ABCDABCDABCDABCDABCD"))
        assertNull(sheets.seenBefore(record("two", "ABCDABCDABCDABCDDDDD")))
        assertNull(sheets.seenBefore(record("three", "ABCDA")))
    }
}

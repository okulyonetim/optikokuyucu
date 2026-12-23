package com.okulyonetim.optikokuyucu.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenTextTest {
    @Test
    fun `question numbers are shortened to ranges`() {
        assertEquals("1–5", questionRanges(listOf("1", "2", "3", "4", "5")))
        assertEquals("1–3, 7, 9–10", questionRanges(listOf("3", "1", "2", "7", "10", "9")))
        assertEquals("4", questionRanges(listOf("4")))
    }

    @Test
    fun `labels that are not numbers are left alone`() {
        assertEquals("1, 2a", questionRanges(listOf("1", "2a")))
    }
}

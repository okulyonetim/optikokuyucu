package com.okulyonetim.optikokuyucu.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class HeaderActionDescriptionTest {
    @Test
    fun `icon-only header buttons get spoken descriptions`() {
        assertEquals("Geri", headerActionDescription("‹"))
        assertEquals("Yenile", headerActionDescription("↻"))
        assertEquals("Koyu temaya geç", headerActionDescription("☾"))
        assertEquals("Açık temaya geç", headerActionDescription("☀"))
    }

    @Test
    fun `text buttons keep their own label`() {
        assertEquals("Kaydet", headerActionDescription("Kaydet"))
    }
}

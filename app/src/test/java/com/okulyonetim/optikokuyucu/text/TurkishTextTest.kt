package com.okulyonetim.optikokuyucu.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TurkishTextTest {
    @Test
    fun `upper case e-Okul names are found with any keyboard`() {
        assertTrue(TurkishText.matches("İSMAİL IŞIK", "ismail"))
        assertTrue(TurkishText.matches("İSMAİL IŞIK", "ışık"))
        assertTrue(TurkishText.matches("İSMAİL IŞIK", "ISIK"))
        assertTrue(TurkishText.matches("Çınar Güneş", "cinar"))
        assertTrue(TurkishText.matches("Çınar Güneş", "  "))
        assertFalse(TurkishText.matches("Çınar Güneş", "kaya"))
    }

    @Test
    fun `names follow the Turkish alphabet`() {
        assertEquals(
            listOf("ALİ", "CEM", "ÇAĞLA", "IŞIL", "İREM", "SELİN", "ŞULE", "ZEYNEP"),
            listOf("ZEYNEP", "ŞULE", "SELİN", "İREM", "IŞIL", "ÇAĞLA", "CEM", "ALİ").sortedWith(TurkishText.ORDER)
        )
    }

    @Test
    fun `classes are ordered by grade as a number`() {
        assertEquals(
            listOf("5-A", "5-Ç", "5-D", "10-A", "Hazırlık"),
            listOf("Hazırlık", "10-A", "5-D", "5-Ç", "5-A").sortedWith(TurkishText.CLASS_ORDER)
        )
    }
}

package com.okulyonetim.optikokuyucu.ui.theme

import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Every weight must be a file of its own. A variable font looked right in previews, but phones with
 * Android 16 ignored the requested weight and drew the whole app in the thinnest one.
 */
class OptikFontFilesTest {
    private val weights = mapOf("regular" to 400, "medium" to 500, "semibold" to 600, "bold" to 700)

    @Test
    fun `interface fonts are static and have the weight in their name`() {
        val files = File("src/main/res/font").listFiles { file -> file.name.startsWith("optik_sans_") }.orEmpty()
        assertEquals(7, files.size)
        files.forEach { file ->
            val font = ByteBuffer.wrap(file.readBytes())
            val tables = (0 until font.getShort(4)).associate { index ->
                val entry = 12 + index * 16
                String(ByteArray(4) { font.get(entry + it) }, Charsets.US_ASCII) to font.getInt(entry + 8)
            }
            assertFalse("${file.name} değişken yazı tipi", "fvar" in tables)
            val weight = font.getShort(tables.getValue("OS/2") + 4).toInt()
            assertEquals(file.name, weights.getValue(file.nameWithoutExtension.substringAfterLast('_')), weight)
        }
    }
}

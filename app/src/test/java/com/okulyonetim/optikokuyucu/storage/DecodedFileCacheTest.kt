package com.okulyonetim.optikokuyucu.storage

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DecodedFileCacheTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `an unchanged file is decoded once and a rewritten one again`() {
        val file = File(folder.root, "kayit.txt")
        var decodings = 0
        fun read() = AtomicFiles.readCached(file, "Deneme") { bytes ->
            decodings += 1
            String(bytes)
        }

        AtomicFiles.writeText(file, "bir")
        assertEquals(listOf("bir", "bir"), listOf(read(), read()))
        assertEquals(1, decodings)

        // Same length and possibly the same clock tick: the new content still has to be seen.
        AtomicFiles.writeText(file, "iki")
        assertEquals("iki", read())
        assertEquals(2, decodings)

        // Restored from a backup by something else than AtomicFiles.
        file.writeText("daha uzun")
        assertEquals("daha uzun", read())

        file.delete()
        assertNull(read())
    }
}

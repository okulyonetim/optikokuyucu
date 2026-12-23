package com.okulyonetim.optikokuyucu.omr.results

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanImageCodecTest {
    @Test
    fun roundTripsCanonicalLumaWithoutChangingPixels() {
        val luma = ByteArray(80 * 120) { index -> (index % 251).toByte() }
        val original = StoredScanImage(
            scanRecordId = "scan-42",
            width = 80,
            height = 120,
            luma = luma
        )

        val encoded = ScanImageCodec.encode(original)
        val decoded = ScanImageCodec.decode(encoded)

        assertEquals(original.scanRecordId, decoded.scanRecordId)
        assertEquals(original.width, decoded.width)
        assertEquals(original.height, decoded.height)
        assertArrayEquals(original.luma, decoded.luma)
        assertTrue(encoded.size < original.luma.size + 512)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsPixelCountThatDoesNotMatchDimensions() {
        StoredScanImage(
            scanRecordId = "scan-bad",
            width = 20,
            height = 30,
            luma = ByteArray(599)
        )
    }

    @Test
    fun rejectsTruncatedCompressedData() {
        val encoded = ScanImageCodec.encode(
            StoredScanImage(
                scanRecordId = "scan-truncated",
                width = 32,
                height = 24,
                luma = ByteArray(32 * 24) { 127.toByte() }
            )
        )
        val truncated = encoded.copyOf(encoded.size / 2)

        assertTrue(runCatching { ScanImageCodec.decode(truncated) }.isFailure)
    }

    @Test
    fun compressedImageRoundTripsAndOldFilesStayReadable() {
        val image = StoredScanImage("scan-7", 16, 8, ByteArray(128) { it.toByte() })

        val compressed = ScanImageCodec.encode(image, InvertingCompressor)
        val fromCompressed = ScanImageCodec.decode(compressed, InvertingCompressor)
        val fromOldFormat = ScanImageCodec.decode(ScanImageCodec.encode(image), InvertingCompressor)

        assertEquals("scan-7", fromCompressed.scanRecordId)
        assertArrayEquals(image.luma, fromCompressed.luma)
        assertArrayEquals(image.luma, fromOldFormat.luma)
        assertTrue(
            runCatching {
                ScanImageCodec.decode(compressed.copyOf(compressed.size - 5), InvertingCompressor)
            }.isFailure
        )
    }

    @Test
    fun fallsBackToLosslessWhenTheDeviceCannotCompress() {
        val image = StoredScanImage("scan-8", 16, 8, ByteArray(128) { it.toByte() })
        val unavailable = object : LumaCompressor {
            override fun compress(luma: ByteArray, width: Int, height: Int): ByteArray? = null
            override fun decompress(bytes: ByteArray, width: Int, height: Int): ByteArray = error("kullanılmamalı")
        }

        val encoded = ScanImageCodec.encode(image, unavailable)

        assertArrayEquals(ScanImageCodec.encode(image), encoded)
        assertArrayEquals(image.luma, ScanImageCodec.decode(encoded, unavailable).luma)
    }

    /** Stands in for WebP, which needs Android's Bitmap. */
    private object InvertingCompressor : LumaCompressor {
        override fun compress(luma: ByteArray, width: Int, height: Int): ByteArray = flip(luma)
        override fun decompress(bytes: ByteArray, width: Int, height: Int): ByteArray = flip(bytes)
        private fun flip(bytes: ByteArray) = ByteArray(bytes.size) { (255 - (bytes[it].toInt() and 0xFF)).toByte() }
    }
}

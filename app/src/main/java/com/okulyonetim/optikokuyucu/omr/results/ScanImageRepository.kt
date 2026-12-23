package com.okulyonetim.optikokuyucu.omr.results

import android.content.Context
import com.okulyonetim.optikokuyucu.storage.AtomicFiles
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build

/**
 * Canonically rectified grayscale image captured for one accepted [ScanRecord].
 *
 * The raw recognition record intentionally remains image-free and immutable. This companion image
 * is optional and can be deleted/rebuilt independently without changing answers or scores.
 */
data class StoredScanImage(
    val scanRecordId: String,
    val width: Int,
    val height: Int,
    val luma: ByteArray
) {
    init {
        require(scanRecordId.isNotBlank())
        require(width > 0 && height > 0)
        val pixelCount = width.toLong() * height.toLong()
        require(pixelCount in 1..MAX_SCAN_IMAGE_PIXELS.toLong()) {
            "Geçersiz canonical görüntü boyutu: ${width}x$height"
        }
        require(luma.size.toLong() == pixelCount) {
            "Canonical görüntü piksel sayısı boyutlarla eşleşmiyor."
        }
    }
}

interface ScanImageRepository {
    fun save(image: StoredScanImage)
    fun load(scanRecordId: String): StoredScanImage?
    fun delete(scanRecordId: String): Boolean
}

/** App-private image store; no storage permission or network is required. */
class FileScanImageRepository(context: Context) : ScanImageRepository {
    private val directory = File(context.filesDir, DIRECTORY_NAME).apply { mkdirs() }

    init {
        AtomicFiles.cleanStaleTemporaries(directory)
    }

    override fun save(image: StoredScanImage) {
        val bytes = ScanImageCodec.encode(image, WebpLumaCompressor)
        synchronized(AtomicFiles.lockFor(directory)) {
            AtomicFiles.writeBytes(fileFor(image.scanRecordId), bytes)
        }
    }

    override fun load(scanRecordId: String): StoredScanImage? {
        val file = fileFor(scanRecordId)
        if (!file.isFile || file.length() !in 1..MAX_STORED_IMAGE_BYTES) return null
        return AtomicFiles.readOrNull(file, "Tarama görüntüsü") { ScanImageCodec.decode(it, WebpLumaCompressor) }
            ?.takeIf { it.scanRecordId == scanRecordId }
    }

    override fun delete(scanRecordId: String): Boolean {
        val file = fileFor(scanRecordId)
        return !file.exists() || file.delete()
    }

    internal fun storedFile(id: String): File = fileFor(id)

    private fun fileFor(id: String): File = File(directory, keyFor(id) + FILE_SUFFIX)

    private fun keyFor(id: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(id.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { byte -> "%02x".format(byte.toInt() and 0xFF) }
    }

    private companion object {
        const val DIRECTORY_NAME = "omr-scan-images"
        const val FILE_SUFFIX = ".omri"
        const val MAX_STORED_IMAGE_BYTES = 16_000_000L
    }
}

/** Lossy grayscale compression, kept behind an interface because Bitmap does not exist in JVM tests. */
interface LumaCompressor {
    /** Null when this device cannot compress the image; the caller then stores it losslessly. */
    fun compress(luma: ByteArray, width: Int, height: Int): ByteArray?
    fun decompress(bytes: ByteArray, width: Int, height: Int): ByteArray
}

/**
 * WebP keeps a sheet at roughly 50-150 KB. The lossless format needed close to 1 MB per paper, almost
 * all of it camera noise. The stored picture is only looked at; scoring uses the recorded marks.
 */
internal object WebpLumaCompressor : LumaCompressor {
    override fun compress(luma: ByteArray, width: Int, height: Int): ByteArray? = runCatching {
        val pixels = IntArray(luma.size) { index ->
            val value = luma[index].toInt() and 0xFF
            Color.rgb(value, value, value)
        }
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        try {
            val output = ByteArrayOutputStream()
            @Suppress("DEPRECATION")
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                Bitmap.CompressFormat.WEBP
            }
            if (bitmap.compress(format, QUALITY, output)) output.toByteArray() else null
        } finally {
            bitmap.recycle()
        }
    }.getOrNull()

    override fun decompress(bytes: ByteArray, width: Int, height: Int): ByteArray {
        val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size)) {
            "Tarama görüntüsü çözülemedi."
        }
        try {
            require(bitmap.width == width && bitmap.height == height) { "Tarama görüntüsü boyutu uyuşmuyor." }
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            return ByteArray(pixels.size) { index -> Color.green(pixels[index]).toByte() }
        } finally {
            bitmap.recycle()
        }
    }

    private const val QUALITY = 80
}

/**
 * Versioned binary format for canonical grayscale scan images. Schema 1 is gzip-compressed raw luma
 * (still written when lossy compression is unavailable, always readable); schema 2 carries WebP.
 */
object ScanImageCodec {
    fun encode(image: StoredScanImage, compressor: LumaCompressor): ByteArray {
        val compressed = compressor.compress(image.luma, image.width, image.height) ?: return encode(image)
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(COMPRESSED_MAGIC)
            out.writeInt(COMPRESSED_SCHEMA_VERSION)
            out.writeUTF(image.scanRecordId)
            out.writeInt(image.width)
            out.writeInt(image.height)
            out.writeInt(compressed.size)
            out.write(compressed)
        }
        return bytes.toByteArray()
    }

    fun decode(bytes: ByteArray, compressor: LumaCompressor): StoredScanImage {
        require(bytes.size in Int.SIZE_BYTES..MAX_ENCODED_BYTES) { "Geçersiz tarama görüntüsü dosya boyutu." }
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            if (input.readInt() != COMPRESSED_MAGIC) return decode(bytes)
            val schema = input.readInt()
            require(schema == COMPRESSED_SCHEMA_VERSION) { "Desteklenmeyen tarama görüntüsü sürümü: $schema" }
            val id = input.readUTF()
            val width = input.readInt()
            val height = input.readInt()
            requireDimensions(width, height)
            val size = input.readInt()
            require(size == input.available()) { "Tarama görüntüsü dosyası eksik veya bozuk." }
            val compressed = ByteArray(size)
            input.readFully(compressed)
            return StoredScanImage(id, width, height, compressor.decompress(compressed, width, height))
        }
    }

    fun encode(image: StoredScanImage): ByteArray {
        val bytes = ByteArrayOutputStream()
        GZIPOutputStream(bytes).use { gzip ->
            DataOutputStream(gzip).use { out ->
                out.writeInt(MAGIC)
                out.writeInt(SCHEMA_VERSION)
                out.writeUTF(image.scanRecordId)
                out.writeInt(image.width)
                out.writeInt(image.height)
                out.write(image.luma)
            }
        }
        return bytes.toByteArray()
    }

    fun decode(bytes: ByteArray): StoredScanImage {
        require(bytes.isNotEmpty() && bytes.size <= MAX_ENCODED_BYTES) {
            "Geçersiz tarama görüntüsü dosya boyutu."
        }
        DataInputStream(GZIPInputStream(ByteArrayInputStream(bytes))).use { input ->
            require(input.readInt() == MAGIC) { "Geçersiz tarama görüntüsü dosyası." }
            val schema = input.readInt()
            require(schema == SCHEMA_VERSION) { "Desteklenmeyen tarama görüntüsü sürümü: $schema" }
            val id = input.readUTF()
            val width = input.readInt()
            val height = input.readInt()
            requireDimensions(width, height)
            val luma = ByteArray(width * height)
            input.readFully(luma)
            require(input.read() == -1) { "Tarama görüntüsü dosyasında beklenmeyen ek veri var." }
            return StoredScanImage(
                scanRecordId = id,
                width = width,
                height = height,
                luma = luma
            )
        }
    }

    private fun requireDimensions(width: Int, height: Int) {
        require(width > 0 && height > 0 && width.toLong() * height.toLong() <= MAX_SCAN_IMAGE_PIXELS.toLong()) {
            "Geçersiz canonical görüntü boyutu: ${width}x$height"
        }
    }

    private const val MAGIC = 0x4F4D5249 // OMRI
    private const val SCHEMA_VERSION = 1
    private const val COMPRESSED_MAGIC = 0x4F4D5257 // OMRW
    private const val COMPRESSED_SCHEMA_VERSION = 2
    private const val MAX_ENCODED_BYTES = 16_000_000
}

const val MAX_SCAN_IMAGE_PIXELS = 8_000_000

package com.okulyonetim.optikokuyucu.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Hands a finished report to another app such as WhatsApp or e-mail.
 *
 * The copies lie in the private cache; the other app may read exactly the files that were shared.
 * Building them reads and writes files, so call [pdf] and [images] away from the main thread.
 */
internal object ReportSharing {
    const val PDF_TYPE = "application/pdf"
    private const val IMAGE_TYPE = "image/png"

    fun pdf(context: Context, bytes: ByteArray, name: String): SharedReport {
        val file = File(newFolder(context), "${fileName(name)}.pdf").apply { writeBytes(bytes) }
        return SharedReport(listOf(file), PDF_TYPE, name)
    }

    /** One picture per page: chats show a picture at once, a PDF has to be opened first. */
    fun images(context: Context, bytes: ByteArray, name: String): SharedReport {
        val folder = newFolder(context)
        val files = readPdf(context, bytes) { renderer ->
            List(renderer.pageCount) { index ->
                val page = renderer.pageBitmap(index, IMAGE_LONG_SIDE)
                val picture = page.withoutEmptyBottom()
                val number = if (renderer.pageCount > 1) " ${index + 1}" else ""
                File(folder, "${fileName(name)}$number.png").also { file ->
                    file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    if (picture !== page) picture.recycle()
                    page.recycle()
                }
            }
        }
        return SharedReport(files, IMAGE_TYPE, name)
    }

    /** Opens the share sheet of the phone. */
    fun open(context: Context, report: SharedReport, message: String? = null) {
        val uris = report.files.map { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it) }
        val share = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
            type = report.type
            if (uris.size == 1) putExtra(Intent.EXTRA_STREAM, uris.single())
            else putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(uris))
            putExtra(Intent.EXTRA_SUBJECT, report.name)
            message?.let { putExtra(Intent.EXTRA_TEXT, it) }
            clipData = ClipData.newRawUri(report.name, uris.first()).apply {
                uris.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(share, "Paylaş"))
    }

    /**
     * A folder of its own for every share, because the other app may still be reading the last one.
     * Results of students are not kept longer than a day.
     */
    private fun newFolder(context: Context): File {
        val parent = File(context.cacheDir, "result-reports")
        val now = System.currentTimeMillis()
        parent.listFiles().orEmpty()
            .filter { now - it.lastModified() > TimeUnit.DAYS.toMillis(1) }
            .forEach { it.deleteRecursively() }
        return File(parent, now.toString()).apply { mkdirs() }
    }

    /** The name the other person sees. */
    fun fileName(name: String): String = name.replace(Regex("[^\\p{L}\\p{N}. _-]+"), " ")
        .replace(Regex("\\s+"), " ").trim(' ', '.', '-', '_').take(80).trim().ifBlank { "Rapor" }

    /** The list of a small class fills half a page. The margin below it gets as wide as at the sides. */
    private fun Bitmap.withoutEmptyBottom(): Bitmap {
        val row = IntArray(width)
        val height = heightWithoutEmptyBottom(height, margin = width / 30) { y ->
            getPixels(row, 0, width, 0, y, width, 1)
            row.all { it == android.graphics.Color.WHITE }
        }
        return if (height == this.height) this else Bitmap.createBitmap(this, 0, 0, width, height)
    }

    internal fun heightWithoutEmptyBottom(height: Int, margin: Int, isEmpty: (Int) -> Boolean): Int {
        val last = (height - 1 downTo 0).firstOrNull { !isEmpty(it) } ?: return height
        return (last + 1 + margin).coerceAtMost(height)
    }

    /** Sharp enough to read a full class on a zoomed phone screen. */
    private const val IMAGE_LONG_SIDE = 2600
}

internal class SharedReport(val files: List<File>, val type: String, val name: String)

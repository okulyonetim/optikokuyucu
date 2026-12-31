package com.okulyonetim.optikokuyucu.exam

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.okulyonetim.optikokuyucu.ocr.PictureText
import com.okulyonetim.optikokuyucu.omr.gallery.SheetPhoto
import com.okulyonetim.optikokuyucu.omr.scoring.ManualAnswerSection
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.io.InputStream

/**
 * Takes the words of an answer key from a PDF or a picture on the phone itself; the file is not
 * uploaded anywhere. Letters of a text PDF are copied exactly. Only when a file is a scanned picture
 * are they recognised, and then the caller is told so.
 */
object AnswerKeyPdfReader {
    fun read(context: Context, uri: Uri, sections: List<ManualAnswerSection>): PdfAnswerKeys {
        val appContext = context.applicationContext
        if (appContext.contentResolver.getType(uri)?.startsWith("image/") == true) {
            val photo = SheetPhoto.load(appContext, uri)
            return AnswerKeyPdfParser.parse(recognised(photo, page = 1, scale = PAGE_WIDTH / minOf(photo.width, photo.height)), sections, scanned = true)
        }
        PDFBoxResourceLoader.init(appContext)
        // The page renderer needs a real file, a cloud folder only gives a stream.
        val copy = File.createTempFile("anahtar", ".pdf", appContext.cacheDir)
        try {
            requireNotNull(appContext.contentResolver.openInputStream(uri)) { "Dosya açılamadı." }.use { input ->
                copy.outputStream().use(input::copyTo)
            }
            val words = copy.inputStream().use(::wordsIn)
            return if (AnswerKeyPdfParser.hasAnswers(words)) AnswerKeyPdfParser.parse(words, sections)
            else AnswerKeyPdfParser.parse(wordsOnPictures(copy), sections, scanned = true)
        } finally {
            copy.delete()
        }
    }

    internal fun wordsIn(input: InputStream): List<PdfWord> =
        PDDocument.load(input).use { document -> WordCollector().collect(document) }

    private fun wordsOnPictures(file: File): List<PdfWord> =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                (0 until minOf(renderer.pageCount, MAX_SCANNED_PAGES)).flatMap { index ->
                    renderer.openPage(index).use { page ->
                        val picture = Bitmap.createBitmap((page.width * SCAN_SCALE).toInt(), (page.height * SCAN_SCALE).toInt(), Bitmap.Config.ARGB_8888)
                        try {
                            picture.eraseColor(Color.WHITE)
                            page.render(picture, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            recognised(picture, index + 1, 1f / SCAN_SCALE)
                        } finally {
                            picture.recycle()
                        }
                    }
                }
            }
        }

    /** The middle of a word stands in for its baseline; a comma or a "Ç" would pull the lower edge down. */
    private fun recognised(picture: Bitmap, page: Int, scale: Float): List<PdfWord> {
        val short = minOf(picture.width, picture.height)
        // Letters of a picture sent by WhatsApp are often only eight pixels high.
        val size = (READ_SIDE / short).coerceIn(1f, MAX_ENLARGED)
        val large = if (size > 1f) picture.scaled(size) else picture
        val words = PictureText.read(large).map { word ->
            PdfWord(word.text, page, word.left.toFloat(), word.right.toFloat(), word.centerY.toFloat(), (word.bottom - word.top).toFloat())
        }
        if (words.isEmpty()) return words
        // The check needs far fewer pixels than a photo has.
        val part = (CHECK_SIDE / minOf(large.width, large.height)).coerceAtMost(1f)
        val print = SheetPhoto.gray(if (part < 1f) large.scaled(part) else large)
        return PictureKeyLetters(print).checked(words.map { it.times(part) }).map { it.times(scale / size / part) }
    }

    private fun Bitmap.scaled(by: Float): Bitmap = Bitmap.createScaledBitmap(this, (width * by).toInt(), (height * by).toInt(), true)

    private fun PdfWord.times(by: Float): PdfWord = copy(left = left * by, right = right * by, baseline = baseline * by, height = height * by)

    private class WordCollector : PDFTextStripper() {
        private val words = mutableListOf<PdfWord>()

        fun collect(document: PDDocument): List<PdfWord> {
            sortByPosition = true
            endPage = MAX_PAGES
            getText(document)
            return words
        }

        /** Called with a stretch of text that may run across several table cells. */
        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            val word = StringBuilder()
            var left = 0f
            var right = 0f
            var height = 0f
            fun finish(baseline: Float) {
                if (word.isNotEmpty()) words += PdfWord(word.toString(), currentPageNo, left, right, baseline, height)
                word.clear()
                height = 0f
            }
            textPositions.forEach { glyph ->
                val letter = glyph.unicode.orEmpty()
                val start = glyph.xDirAdj
                if (letter.isBlank() || (word.isNotEmpty() && start - right > maxOf(glyph.heightDir, MIN_CELL_GAP))) finish(glyph.yDirAdj)
                if (letter.isNotBlank()) {
                    if (word.isEmpty()) left = start
                    word.append(letter.trim())
                    right = start + glyph.widthDirAdj
                    height = maxOf(height, glyph.heightDir)
                }
            }
            textPositions.lastOrNull()?.let { finish(it.yDirAdj) }
        }
    }

    private const val MAX_PAGES = 30
    private const val MAX_SCANNED_PAGES = 8
    private const val MIN_CELL_GAP = 4f
    /** 200 dots per inch: small print stays readable and a page still fits into memory. */
    private const val SCAN_SCALE = 2.8f
    private const val READ_SIDE = 1900f
    private const val MAX_ENLARGED = 4f
    private const val CHECK_SIDE = 1900f
    /** A4 in points, the unit all distances of the parser are given in. */
    private const val PAGE_WIDTH = 595f
}

package com.okulyonetim.optikokuyucu.exam

import android.content.Context
import android.net.Uri
import com.okulyonetim.optikokuyucu.omr.scoring.ManualAnswerSection
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.InputStream

/** Takes the words of an answer key PDF on the phone itself; the file is not uploaded anywhere. */
object AnswerKeyPdfReader {
    fun read(context: Context, uri: Uri, sections: List<ManualAnswerSection>): PdfAnswerKeys {
        val appContext = context.applicationContext
        PDFBoxResourceLoader.init(appContext)
        val words = requireNotNull(appContext.contentResolver.openInputStream(uri)) { "Dosya açılamadı." }.use(::wordsIn)
        return AnswerKeyPdfParser.parse(words, sections)
    }

    internal fun wordsIn(input: InputStream): List<PdfWord> =
        PDDocument.load(input).use { document -> WordCollector().collect(document) }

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
            fun finish(baseline: Float) {
                if (word.isNotEmpty()) words += PdfWord(word.toString(), currentPageNo, left, right, baseline)
                word.clear()
            }
            textPositions.forEach { glyph ->
                val letter = glyph.unicode.orEmpty()
                val start = glyph.xDirAdj
                if (letter.isBlank() || (word.isNotEmpty() && start - right > maxOf(glyph.heightDir, MIN_CELL_GAP))) finish(glyph.yDirAdj)
                if (letter.isNotBlank()) {
                    if (word.isEmpty()) left = start
                    word.append(letter.trim())
                    right = start + glyph.widthDirAdj
                }
            }
            textPositions.lastOrNull()?.let { finish(it.yDirAdj) }
        }
    }

    private const val MAX_PAGES = 30
    private const val MIN_CELL_GAP = 4f
}

package com.okulyonetim.optikokuyucu.omr.designer

import com.okulyonetim.optikokuyucu.omr.fiducial.BubbleBlocks
import com.okulyonetim.optikokuyucu.omr.fiducial.BubbleGrid
import com.okulyonetim.optikokuyucu.omr.fiducial.SheetBubble
import com.okulyonetim.optikokuyucu.omr.fiducial.TaughtForm
import com.okulyonetim.optikokuyucu.text.TurkishText
import kotlin.math.abs
import kotlin.math.hypot

/** A word that was read from the sheet, with its place in the space of the form. */
data class PrintedWord(val text: String, val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val centerX: Double get() = (left + right) / 2
    val centerY: Double get() = (top + bottom) / 2
}

/** Guesses what the printed blocks stand for, so that the teacher only has to correct them. */
object TaughtFormSuggestions {
    /** Names a teacher can pick; they are the ones the scoring of the official tests knows. */
    val lessonNames: List<String> = listOf(
        "Türkçe", "İnkılap Tarihi", "Din Kültürü", "İngilizce", "Matematik", "Fen Bilimleri", "Sosyal Bilgiler", "Hayat Bilgisi"
    )

    private val HEADINGS = listOf(
        "turkce" to "Türkçe", "inkilap" to "İnkılap Tarihi", "ataturkculuk" to "İnkılap Tarihi", "sosyal" to "Sosyal Bilgiler",
        "hayat" to "Hayat Bilgisi", "din" to "Din Kültürü", "ingilizce" to "İngilizce", "yabanci" to "İngilizce",
        "matematik" to "Matematik", "fen" to "Fen Bilimleri", "fizik" to "Fizik", "kimya" to "Kimya", "biyoloji" to "Biyoloji",
        "geometri" to "Geometri", "edebiyat" to "Edebiyat", "cografya" to "Coğrafya", "tarih" to "Tarih", "felsefe" to "Felsefe"
    )

    private val STUDENT = listOf("ogrenci", "ogr", "numara")
    private val OTHER_NUMBERS = listOf("okul", "kurum", "kimlik", "tckimlik", "gsm", "telefon", "sinif", "sube", "salon", "grup")

    /** The bubbles of the printed block at this place, or null beside every bubble. */
    fun gridAt(form: TaughtForm, x: Double, y: Double): BubbleGrid? {
        val nearest = form.bubbles.minByOrNull { hypot(it.x - x, it.y - y) } ?: return null
        if (hypot(nearest.x - x, nearest.y - y) > REACH) return null
        blocks(form).firstOrNull { grid ->
            nearest.x in grid.left - 1..grid.right + 1 && nearest.y in grid.top - 1..grid.bottom + 1
        }?.let { return it }
        // Single bubbles on one line are one field, such as "A   B" for the booklet.
        val alone = singles(form)
        return if (nearest in alone) grid(neighbours(alone, nearest)) else null
    }

    /** The bubbles inside a frame that was drawn with a finger, or null when they make no grid. */
    fun gridIn(form: TaughtForm, left: Double, top: Double, right: Double, bottom: Double): BubbleGrid? =
        grid(form.bubbles.filter { it.x in left..right && it.y in top..bottom })

    fun of(form: TaughtForm, words: List<PrintedWord> = emptyList()): List<TaughtArea> {
        val blocks = blocks(form)
        val names = blocks.associateWith { lessonName(it, words) }
        val number = blocks.filter { it.columns.size in 3..TaughtArea.MAX_DIGITS && names[it] == null && looksLikeNumber(it, blocks) }
            // School code, student number and identity number stand side by side; the heading tells, or else
            // the length: four to six digits are usual.
            .minWithOrNull(compareBy({ numberHeading(it, words) }, { abs(it.columns.size - 5) }))
        val lessons = blocks
            .filter { it !== number && it.columns.size in 3..5 && it.rows.size >= MIN_QUESTIONS && (names[it] != null || !looksLikeNumber(it, blocks)) }
            .map { TaughtArea(TaughtAreaKind.LESSON, names[it].orEmpty(), it) }
            .inSheetOrder()
            .mapIndexed { index, area -> area.copy(name = area.name.ifEmpty { "Ders ${index + 1}" }) }
        return (lessons + listOfNotNull(number?.let { TaughtArea(TaughtAreaKind.NUMBER, TaughtAreaKind.NUMBER.label, it) }, booklet(form, blocks, words)))
            .filter { it.problem() == null }
    }

    private fun booklet(form: TaughtForm, blocks: List<BubbleGrid>, words: List<PrintedWord>): TaughtArea? {
        val alone = singles(form)
        val fields = (alone.mapNotNull { grid(neighbours(alone, it)) } + blocks)
            .filter { it.rows.size == 1 && it.columns.size in 2..4 }
            .distinct()
        val heading = words.filter { TurkishText.searchKey(it.text).startsWith("kitap") }
        // Letters of a heading can look like bubbles too; without the word next to them nothing is certain.
        val field = if (heading.isEmpty()) fields.singleOrNull() else fields.minByOrNull { field ->
            heading.minOf { hypot(maxOf(field.left - it.right, it.left - field.right, 0.0), it.centerY - field.top) }
        }
        return field?.let { TaughtArea(TaughtAreaKind.BOOKLET, TaughtAreaKind.BOOKLET.label, it) }
    }

    /** 0 when the heading names the student, 2 when it names something else that has a number. */
    private fun numberHeading(grid: BubbleGrid, words: List<PrintedWord>): Int {
        val above = words.filter { it.bottom < grid.top && it.top > grid.top - HEADING_HEIGHT && it.centerX in grid.left - HEADING_SIDE..grid.right + HEADING_SIDE }
            .map { word -> TurkishText.searchKey(word.text).filter(Char::isLetter) }
        return when {
            above.any { word -> STUDENT.any(word::startsWith) } -> 0
            above.any { word -> OTHER_NUMBERS.any(word::startsWith) } -> 2
            else -> 1
        }
    }

    /** The lesson printed above the block. */
    private fun lessonName(grid: BubbleGrid, words: List<PrintedWord>): String? {
        val found = words
            .filter { it.bottom < grid.top && it.top > grid.top - HEADING_HEIGHT && it.centerX in grid.left - HEADING_SIDE..grid.right + HEADING_SIDE }
            .mapNotNull { word -> lessonIn(word.text)?.let { word to it } }
        // The closest heading, and its first line when several names stand below each other.
        val closest = found.maxOfOrNull { (word, _) -> word.bottom } ?: return null
        return found.filter { (word, _) -> word.bottom > closest - HEADING_LINES }.minWith(compareBy({ (word, _) -> word.top }, { (word, _) -> word.left })).second
    }

    /** The lesson a heading names, or null when it names none. */
    fun lessonIn(text: String): String? = text.split(' ', '/', '-', '.').firstNotNullOfOrNull(::lessonOf)

    private fun lessonOf(word: String): String? {
        val key = TurkishText.searchKey(word).filter(Char::isLetter)
        // "Din" and "Fen" are too short to accept as the beginning of any longer word.
        return HEADINGS.firstOrNull { (start, _) -> if (start.length > 3) key.startsWith(start) else key == start }?.second
    }

    private fun looksLikeNumber(grid: BubbleGrid, all: List<BubbleGrid>): Boolean {
        if (grid.rows.size != 10) return false
        // Ten questions with four choices look the same as a four-digit number. Lessons stand in a row.
        return all.none { it !== grid && it.columns.size == grid.columns.size && it.columns.size in 3..5 && abs(it.top - grid.top) < REACH }
    }

    /** Printed blocks; a gap after every fifth row does not end a lesson. */
    private fun blocks(form: TaughtForm): List<BubbleGrid> {
        val open = form.bubbles.groupBy { it.block }.values.filter { it.size > 1 }.mapNotNull(::grid).sortedBy { it.top }.toMutableList()
        val result = mutableListOf<BubbleGrid>()
        while (open.isNotEmpty()) {
            var grid = open.removeAt(0)
            while (true) {
                val next = open.firstOrNull { continues(grid, it) } ?: break
                open.remove(next)
                grid = BubbleGrid(grid.columns, grid.rows + next.rows)
            }
            result += grid
        }
        return result
    }

    private fun continues(upper: BubbleGrid, lower: BubbleGrid): Boolean {
        if (upper.columns.size != lower.columns.size || upper.rows.size < 2 || lower.top <= upper.bottom) return false
        val pitch = upper.rows.zipWithNext { a, b -> b - a }.min()
        return lower.top - upper.bottom < pitch * MAX_GROUP_GAP && upper.columns.indices.all { abs(upper.columns[it] - lower.columns[it]) < SAME_COLUMN }
    }

    private fun grid(bubbles: List<SheetBubble>): BubbleGrid? = BubbleBlocks.gridIn(bubbles, TaughtForm.BUBBLE_RADIUS)

    private fun singles(form: TaughtForm): List<SheetBubble> = form.bubbles.groupBy { it.block }.values.filter { it.size == 1 }.flatten()

    /** Bubbles on both sides of [start] as long as the gaps stay small. */
    private fun neighbours(bubbles: List<SheetBubble>, start: SheetBubble): List<SheetBubble> {
        val sorted = bubbles.filter { abs(it.y - start.y) < SAME_LINE }.sortedBy { it.x }
        val at = sorted.indexOf(start)
        var from = at
        while (from > 0 && sorted[from].x - sorted[from - 1].x < MAX_GAP) from -= 1
        var to = at
        while (to < sorted.lastIndex && sorted[to + 1].x - sorted[to].x < MAX_GAP) to += 1
        return sorted.subList(from, to + 1)
    }

    private const val MIN_QUESTIONS = 5
    private const val REACH = 24.0
    private const val SAME_LINE = 5.0
    private const val SAME_COLUMN = 5.0
    private const val MAX_GAP = 100.0
    private const val MAX_GROUP_GAP = 2.4
    private const val HEADING_HEIGHT = 170.0
    private const val HEADING_SIDE = 45.0
    private const val HEADING_LINES = 60.0
}

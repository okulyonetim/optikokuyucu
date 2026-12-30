package com.okulyonetim.optikokuyucu.exam

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tan

/**
 * Makes words that were recognised on a scanned page usable for the layouts, which expect the exact
 * words of a text file. The page is levelled, and question numbers are corrected from their even
 * spacing: a column that reads 1, 2, 8, 4 with equal steps is 1, 2, 3, 4. Letters are never guessed;
 * a cell that shows something else becomes "#", an unreadable answer the teacher has to fill in.
 */
internal object ScannedKeyWords {
    fun repaired(words: List<PdfWord>): List<PdfWord> = words.groupBy { it.page }.values.flatMap { page ->
        val level = levelled(page).map { it.copy(text = tidy(it.text)) }.filter { it.text.isNotEmpty() }
        val down = correct(level, across = { it.center }, along = { it.baseline }, sameLine = COLUMN_WIDTH) { spot, number, sample ->
            sample.copy(text = number.toString(), baseline = spot)
        }
        val rows = correct(down, across = { it.baseline }, along = { it.center }, sameLine = LINE_HEIGHT) { spot, number, sample ->
            val half = (sample.right - sample.left) / 2
            sample.copy(text = number.toString(), left = spot - half, right = spot + half)
        }
        markUnreadable(rows)
    }

    /** Turns the page so that the words of a row share one baseline. */
    private fun levelled(words: List<PdfWord>): List<PdfWord> {
        fun sharpness(slope: Float): Int {
            val counts = HashMap<Int, Int>()
            words.forEach { word -> counts.merge(((word.baseline - word.center * slope) / 2f).roundToInt(), 1, Int::plus) }
            return counts.values.sumOf { it * it }
        }
        val slope = (-30..30).map { tan(Math.toRadians(it / 10.0)).toFloat() }.maxWith(compareBy({ sharpness(it) }, { -abs(it) }))
        return if (slope == 0f) words else words.map { it.copy(baseline = it.baseline - it.center * slope) }
    }

    private fun tidy(text: String): String {
        val plain = text.trim('|', '_', ',', ';', '\'', '"', '‘', '’', '“', '”', '[', ']', '{', '}', ' ')
        val joined = JOINED.matchEntire(plain) ?: return plain
        return digits(joined.groupValues[1]) + joined.groupValues[2] + joined.groupValues[3]
    }

    private fun digits(text: String): String = text.map { char ->
        when (char) {
            'l', 'I', 'i', 'İ', 'ı', '|', '!' -> '1'
            'O', 'o', 'Q' -> '0'
            'S', 's' -> '5'
            'Z', 'z' -> '2'
            else -> char
        }
    }.joinToString("")

    private fun numberIn(text: String): Int? = digits(text.trim('.', ')', '-', ':', ' ')).toIntOrNull()?.takeIf { it in 1..MAX_NUMBER }

    /** Finds evenly spaced question numbers in one direction, corrects them and adds the ones that were missed. */
    private fun correct(
        words: List<PdfWord>,
        across: (PdfWord) -> Float,
        along: (PdfWord) -> Float,
        sameLine: Float,
        placed: (Float, Int, PdfWord) -> PdfWord
    ): List<PdfWord> {
        val left = words.toMutableList()
        val added = mutableListOf<PdfWord>()
        val candidates = words.filter { it.text.length <= 4 && numberIn(it.text) != null }.toMutableList()
        while (candidates.size >= MIN_NUMBERS) {
            val run = bestRun(candidates, across, along, sameLine) ?: break
            candidates.removeAll(run.members.toSet())
            // The whole line up to the last number: whatever stands exactly at a number's place is that number.
            val numbers = (minOf(run.first, 1).coerceAtLeast(1)..run.last).toList().filter { it >= run.first || run.first <= MAX_MISSED_START }
            numbers.forEach { number ->
                val spot = run.start + (number - run.first) * run.step
                val sample = run.members.minBy { abs(along(it) - spot) }
                val here = left.filter { abs(across(it) - across(sample)) < sameLine && abs(along(it) - spot) < run.step * 0.3f && it.text.length <= 4 }
                val replaced = here.minByOrNull { abs(along(it) - spot) }
                if (replaced != null) {
                    left.remove(replaced)
                    candidates.remove(replaced)
                    added += replaced.copy(text = number.toString())
                } else added += placed(spot, number, sample)
            }
        }
        return left + added
    }

    private class Run(val first: Int, val last: Int, val start: Float, val step: Float, val members: List<PdfWord>)

    private fun bestRun(candidates: List<PdfWord>, across: (PdfWord) -> Float, along: (PdfWord) -> Float, sameLine: Float): Run? {
        var best: Run? = null
        candidates.forEach { anchor ->
            val line = candidates.filter { abs(across(it) - across(anchor)) < sameLine }.sortedBy(along)
            if (line.size < MIN_NUMBERS || line.size < (best?.members?.size ?: 0)) return@forEach
            for (i in line.indices) for (j in i + 1..minOf(line.lastIndex, i + 4)) {
                val from = requireNotNull(numberIn(line[i].text))
                val to = requireNotNull(numberIn(line[j].text))
                val step = (along(line[j]) - along(line[i])) / (to - from).coerceAtLeast(1)
                if (to <= from || step !in MIN_STEP..MAX_STEP) continue
                val members = line.filter { word ->
                    val number = requireNotNull(numberIn(word.text))
                    abs(along(word) - (along(line[i]) + (number - from) * step)) < step * 0.3f
                }
                if (members.size < MIN_NUMBERS || members.size <= (best?.members?.size ?: 0)) continue
                val low = members.minBy(along)
                val high = members.maxBy(along)
                val first = requireNotNull(numberIn(low.text))
                val last = requireNotNull(numberIn(high.text))
                // Most of the numbers have to be there; a few chance hits are no column.
                if (members.size < (last - first + 1) * 0.5) continue
                best = Run(first, last, along(low), (along(high) - along(low)) / (last - first), members)
            }
        }
        return best
    }

    /** In a column of answers everything that is no answer is an unreadable one. */
    private fun markUnreadable(words: List<PdfWord>): List<PdfWord> {
        val answers = words.filter { it.text.length == 1 && it.text[0] in 'A'..'E' }
        return words.map { word ->
            if (word.text.length > 2 || word in answers || numberIn(word.text) != null && word.text.all(Char::isDigit) && word.text != "8" && word.text != "0") return@map word
            val column = answers.count { abs(it.center - word.center) < COLUMN_WIDTH / 2 }
            if (column >= MIN_NUMBERS && !isNumberColumn(words, word)) word.copy(text = "#") else word
        }
    }

    private fun isNumberColumn(words: List<PdfWord>, word: PdfWord): Boolean =
        words.count { it.text.all(Char::isDigit) && abs(it.center - word.center) < COLUMN_WIDTH / 2 } >= MIN_NUMBERS

    private const val MAX_NUMBER = 200
    private const val MIN_NUMBERS = 4
    private const val MAX_MISSED_START = 4
    private const val COLUMN_WIDTH = 9f
    private const val LINE_HEIGHT = 4f
    private const val MIN_STEP = 6f
    private const val MAX_STEP = 60f
    private val JOINED = Regex("([\\dlIiİı|!OoQSsZz]{1,3})([.):\\-–]+)([A-E]?)")
}

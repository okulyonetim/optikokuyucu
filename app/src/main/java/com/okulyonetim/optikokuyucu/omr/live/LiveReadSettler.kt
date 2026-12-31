package com.okulyonetim.optikokuyucu.omr.live

import com.okulyonetim.optikokuyucu.omr.bubble.BubbleReadResult
import com.okulyonetim.optikokuyucu.omr.bubble.QuestionState
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkColumnState
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkGridReadResult
import kotlin.math.max

/**
 * Ends the wait for a sheet on which a mark or two never read the same way in several frames in a row.
 *
 * [LiveReadConsensus] asks for identical frames, and one half-erased mark can deny them for ever. After
 * [WINDOW] frames of one held sheet, everything nearly all of them agree on is taken, and the rest is
 * handed over as suspicious, so that the teacher decides instead of the paper not being read at all.
 */
class LiveReadSettler {
    private class Frame(val bubbles: BubbleReadResult, val grids: MarkGridReadResult)

    private val frames = ArrayDeque<Frame>()

    fun reset() = frames.clear()

    fun offer(bubbles: BubbleReadResult, grids: MarkGridReadResult): Pair<BubbleReadResult, MarkGridReadResult>? {
        frames.addLast(Frame(bubbles, grids))
        if (frames.size < WINDOW) return null
        var open = 0
        val questions = bubbles.questions.mapIndexed { index, last ->
            val seen = frames.map { it.bubbles.questions[index] }
            val agreed = agreedOn(seen.map { it.state to it.selectedChoice }) { (state, _) -> state == QuestionState.MARKED }
            seen.lastOrNull { it.state to it.selectedChoice == agreed } ?: meanOf(seen.map { it.choiceScores }).let { scores ->
                open += 1
                last.copy(state = QuestionState.SUSPICIOUS, selectedChoice = scores.maxByOrNull { it.value }?.key, confidence = OPEN_CONFIDENCE, choiceScores = scores)
            }
        }
        val fields = grids.grids.mapIndexed { index, grid ->
            grid.copy(columns = grid.columns.mapIndexed { place, last ->
                val seen = frames.map { it.grids.grids[index].columns[place] }
                val agreed = agreedOn(seen.map { it.state to it.selectedValue }) { (state, _) -> state == MarkColumnState.MARKED }
                seen.lastOrNull { it.state to it.selectedValue == agreed } ?: meanOf(seen.map { it.scores }).let { scores ->
                    open += 1
                    last.copy(state = MarkColumnState.SUSPICIOUS, selectedValue = scores.maxByOrNull { it.value }?.key, confidence = OPEN_CONFIDENCE, scores = scores)
                }
            })
        }
        frames.removeFirst()
        // Much of the sheet changing means that it moves or was swapped, not that its marks are faint.
        val items = questions.size + fields.sumOf { it.columns.size }
        return if (open <= max(MIN_OPEN, items / ITEMS_PER_OPEN)) BubbleReadResult(questions) to MarkGridReadResult(fields) else null
    }

    /** The reading of nearly all frames; null as well when two frames saw different answers. */
    private fun <T> agreedOn(readings: List<T>, isMarked: (T) -> Boolean): T? =
        if (readings.filter(isMarked).distinct().size > 1) null
        else readings.groupingBy { it }.eachCount().maxBy { it.value }.takeIf { it.value >= AGREEING }?.key

    private fun meanOf(scores: List<Map<String, Double>>): Map<String, Double> =
        scores.last().keys.associateWith { key -> scores.sumOf { it[key] ?: 0.0 } / scores.size }

    companion object {
        const val WINDOW = 8
        private const val AGREEING = 6
        private const val MIN_OPEN = 3
        private const val ITEMS_PER_OPEN = 12
        private const val OPEN_CONFIDENCE = 0.3
    }
}

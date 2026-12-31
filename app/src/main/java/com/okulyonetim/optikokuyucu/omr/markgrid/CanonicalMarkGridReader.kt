package com.okulyonetim.optikokuyucu.omr.markgrid

import com.okulyonetim.optikokuyucu.omr.bubble.BubbleInkScorer
import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import com.okulyonetim.optikokuyucu.omr.bubble.OmrSensitivity
import com.okulyonetim.optikokuyucu.omr.bubble.OmrSensitivityPolicy
import com.okulyonetim.optikokuyucu.omr.bubble.PrintedGround
import com.okulyonetim.optikokuyucu.omr.bubble.toGrayImageOrNull
import com.okulyonetim.optikokuyucu.omr.geometry.ImagePoint
import com.okulyonetim.optikokuyucu.omr.template.MarkGridSpec
import com.okulyonetim.optikokuyucu.omr.template.OmrTemplate
import org.opencv.core.Mat

enum class MarkColumnState {
    MARKED,
    BLANK,
    DOUBLE_MARK,
    SUSPICIOUS
}

data class MarkDecision(
    val state: MarkColumnState,
    val selectedValue: String?,
    val confidence: Double,
    val scores: Map<String, Double>
)

/** Pure score decision layer so thresholds are unit-testable without camera/OpenCV input. */
object MarkGridDecisionEngine {
    /**
     * Number, class and booklet columns use a lower faint-mark floor than questions: a leading digit
     * read as blank turns student 412 into student 12, so any visible trace must stop the automatic
     * match instead of silently shortening the number.
     */
    const val GRID_FAINT_FLOOR = 0.5
    const val QUESTION_FAINT_FLOOR = 0.65

    fun classify(
        scores: Map<String, Double>,
        sensitivity: OmrSensitivity = OmrSensitivity.NORMAL,
        faintFloorRatio: Double = GRID_FAINT_FLOOR
    ): MarkDecision {
        val thresholds = OmrSensitivityPolicy.thresholds(sensitivity)
        val sorted = scores.entries.sortedByDescending { it.value }
        val best = sorted.getOrNull(0)
        val second = sorted.getOrNull(1)
        if (best == null) {
            return MarkDecision(MarkColumnState.BLANK, null, 0.0, scores)
        }

        val bestScore = best.value
        val secondScore = second?.value ?: 0.0
        val gap = bestScore - secondScore
        val strongMarkCount = sorted.count { it.value >= thresholds.strongMarkScore }

        return when {
            thresholds.isFaintMark(bestScore, gap, faintFloorRatio) ->
                MarkDecision(
                    state = MarkColumnState.SUSPICIOUS,
                    selectedValue = best.key,
                    confidence = (bestScore * 0.55).coerceIn(0.0, 1.0),
                    scores = scores
                )

            bestScore < thresholds.minMarkScore ->
                MarkDecision(
                    state = MarkColumnState.BLANK,
                    selectedValue = null,
                    confidence = (1.0 - bestScore).coerceIn(0.0, 1.0),
                    scores = scores
                )

            // Two independently strong fills are a double mark even if glare/shadow makes one
            // visibly lighter than the other. Requiring nearly equal darkness caused real double
            // marks to collapse into a single answer when illumination was spatially uneven.
            strongMarkCount >= 2 ->
                MarkDecision(
                    state = MarkColumnState.DOUBLE_MARK,
                    selectedValue = null,
                    confidence = (secondScore / thresholds.strongMarkScore).coerceIn(0.0, 1.0),
                    scores = scores
                )

            // A weaker second candidate is accepted as double only when it is close to the winner.
            // This preserves rejection of erase residue, print dirt and other weak secondary traces.
            secondScore >= thresholds.doubleMarkScore && gap < thresholds.doubleGap ->
                MarkDecision(
                    state = MarkColumnState.DOUBLE_MARK,
                    selectedValue = null,
                    confidence = (1.0 - gap / thresholds.doubleGap).coerceIn(0.0, 1.0),
                    scores = scores
                )

            gap >= thresholds.confidentGap ->
                MarkDecision(
                    state = MarkColumnState.MARKED,
                    selectedValue = best.key,
                    confidence = ((bestScore * 0.65) + (gap * 1.8 * 0.35)).coerceIn(0.0, 1.0),
                    scores = scores
                )

            else ->
                MarkDecision(
                    state = MarkColumnState.SUSPICIOUS,
                    selectedValue = best.key,
                    confidence = (bestScore * 0.55).coerceIn(0.0, 1.0),
                    scores = scores
                )
        }
    }
}

data class MarkColumnRead(
    val columnId: String,
    val state: MarkColumnState,
    val selectedValue: String?,
    val confidence: Double,
    val scores: Map<String, Double>
)

data class MarkGridRead(
    val gridId: String,
    val columns: List<MarkColumnRead>
) {
    /** Complete value is intentionally withheld if any column is uncertain. */
    val value: String?
        get() = if (columns.isNotEmpty() && columns.all { it.state == MarkColumnState.MARKED }) {
            columns.joinToString(separator = "") { requireNotNull(it.selectedValue) }
        } else {
            null
        }

    val suspiciousCount: Int
        get() = columns.count {
            it.state == MarkColumnState.SUSPICIOUS || it.state == MarkColumnState.DOUBLE_MARK
        }

    val blankCount: Int get() = columns.count { it.state == MarkColumnState.BLANK }
}

data class MarkGridReadResult(
    val grids: List<MarkGridRead>
) {
    fun grid(id: String): MarkGridRead? = grids.firstOrNull { it.gridId == id }

    companion object {
        val Empty = MarkGridReadResult(emptyList())
    }
}

/**
 * Reads generic mark grids (student number, booklet code, school number, etc.) after the form has
 * already been rectified into canonical template coordinates.
 */
class CanonicalMarkGridReader(
    private val template: OmrTemplate,
    private val sensitivity: OmrSensitivity = OmrSensitivity.NORMAL
) {
    fun readCanonical(gray: Mat): MarkGridReadResult {
        val image = gray.toGrayImageOrNull() ?: return MarkGridReadResult.Empty
        return readCanonical(image)
    }

    private val ground by lazy { PrintedGround.ofGrids(template) }

    /** Same as [readCanonical] for a frame that was already copied out of OpenCV (shared by all readers). */
    fun readCanonical(image: GrayImage): MarkGridReadResult {
        val onPrint = ground?.scores(image)
        return MarkGridReadResult(template.markGrids.map { grid -> readGrid(image, grid, onPrint) })
    }

    private fun readGrid(image: GrayImage, grid: MarkGridSpec, onPrint: Map<String, Double>?): MarkGridRead {
        val columns = grid.columns.map { column ->
            val scores = column.marks.associate { mark ->
                mark.id to (onPrint?.get("${grid.id}/${column.id}/${mark.id}") ?: BubbleInkScorer.score(
                    image = image,
                    center = ImagePoint(mark.center.x, mark.center.y),
                    radius = mark.radius
                ))
            }
            val decision = MarkGridDecisionEngine.classify(scores, sensitivity)
            MarkColumnRead(
                columnId = column.id,
                state = decision.state,
                selectedValue = decision.selectedValue,
                confidence = decision.confidence,
                scores = decision.scores
            )
        }
        return MarkGridRead(grid.id, columns)
    }
}

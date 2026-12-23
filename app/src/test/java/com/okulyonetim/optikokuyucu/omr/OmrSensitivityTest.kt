package com.okulyonetim.optikokuyucu.omr

import com.okulyonetim.optikokuyucu.omr.bubble.OmrSensitivity
import com.okulyonetim.optikokuyucu.omr.bubble.OmrSensitivityPolicy
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkColumnRead
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkColumnState
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkGridDecisionEngine
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkGridRead
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkGridReadResult
import com.okulyonetim.optikokuyucu.omr.template.OmrRecognitionBindings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OmrSensitivityTest {
    @Test
    fun `normal profile preserves known good morning thresholds exactly`() {
        val normal = OmrSensitivityPolicy.thresholds(OmrSensitivity.NORMAL)

        assertEquals(0.12, normal.minMarkScore, 0.000001)
        assertEquals(0.20, normal.strongMarkScore, 0.000001)
        assertEquals(0.11, normal.doubleMarkScore, 0.000001)
        assertEquals(0.055, normal.doubleGap, 0.000001)
        assertEquals(0.045, normal.confidentGap, 0.000001)
    }

    @Test
    fun `a light isolated mark is accepted by the high profile and flagged by the others`() {
        val scores = mapOf("0" to 0.02, "1" to 0.10, "2" to 0.02, "3" to 0.02)

        assertEquals(
            MarkColumnState.SUSPICIOUS,
            MarkGridDecisionEngine.classify(scores, OmrSensitivity.NORMAL).state
        )
        assertEquals(
            MarkColumnState.MARKED,
            MarkGridDecisionEngine.classify(scores, OmrSensitivity.HIGH).state
        )
        assertEquals(
            MarkColumnState.SUSPICIOUS,
            MarkGridDecisionEngine.classify(scores, OmrSensitivity.LOW).state
        )
    }

    @Test
    fun `a row whose bubbles are all slightly dark stays blank`() {
        val scores = mapOf("A" to 0.11, "B" to 0.09, "C" to 0.10, "D" to 0.08)

        assertEquals(MarkColumnState.BLANK, MarkGridDecisionEngine.classify(scores).state)
    }

    @Test
    fun `a faint first digit never shortens the student number`() {
        fun column(id: String, digit: String, score: Double): MarkColumnRead {
            val decision = MarkGridDecisionEngine.classify(
                (0..9).associate { "$it" to if ("$it" == digit) score else 0.02 }
            )
            return MarkColumnRead(id, decision.state, decision.selectedValue, decision.confidence, decision.scores)
        }
        val grid = MarkGridRead(
            "number-1",
            listOf(column("1", "4", 0.115), column("2", "1", 0.40), column("3", "2", 0.40))
        )

        assertEquals(MarkColumnState.SUSPICIOUS, grid.columns.first().state)
        assertNull(OmrRecognitionBindings("number-1").studentNumber(MarkGridReadResult(listOf(grid))))
    }
}

package com.okulyonetim.optikokuyucu.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleStripTest {
    @Test
    fun `a few students keep the largest bubbles on one row`() {
        val grid = BubbleGrid.fit(count = 12, width = 900f, maxPitch = 48f, minPitch = 18f, maxRows = 3)
        assertEquals(48f, grid.pitch, 0f)
        assertEquals(1, grid.rows)
    }

    @Test
    fun `rows start at a multiple of five so columns line up`() {
        val grid = BubbleGrid.fit(count = 90, width = 900f, maxPitch = 48f, minPitch = 18f, maxRows = 3)
        assertEquals(0, grid.columns % BubbleGrid.GROUP)
        assertTrue(grid.rows <= 3)
    }

    @Test
    fun `every bubble stays inside the strip`() {
        listOf(1, 5, 6, 20, 47, 120, 200).forEach { count ->
            listOf(300f, 640f, 1080f).forEach { width ->
                val grid = BubbleGrid.fit(count, width, maxPitch = 48f, minPitch = 18f, maxRows = 3)
                (0 until count).forEach { index ->
                    assertTrue("$count/$width: ${grid.x(index)}", grid.x(index) + grid.pitch / 2f <= width + 0.1f)
                    assertTrue(grid.y(index) + grid.pitch / 2f <= grid.height + 0.1f)
                }
            }
        }
    }

    @Test
    fun `when nothing fits the rows grow instead of the bubbles vanishing`() {
        val grid = BubbleGrid.fit(count = 200, width = 300f, maxPitch = 48f, minPitch = 18f, maxRows = 2)
        assertEquals(18f, grid.pitch, 0f)
        assertTrue(grid.rows > 2)
    }

    @Test
    fun `read sheets come first and missing ones follow`() {
        val marks = readingMarks(read = 3, total = 5)
        assertEquals(List(3) { BubbleMark.READ } + List(2) { BubbleMark.EMPTY }, marks)
    }

    @Test
    fun `an exam without participants shows only what was read`() {
        assertEquals(4, readingMarks(read = 4, total = 0).size)
        assertTrue(readingMarks(read = 0, total = 0).isEmpty())
    }

    @Test
    fun `a crowded exam never looks finished or untouched by rounding`() {
        assertEquals(1, readingMarks(read = 1, total = 900).count { it == BubbleMark.READ })
        assertEquals(1, readingMarks(read = 899, total = 900).count { it == BubbleMark.EMPTY })
        assertTrue(readingMarks(read = 900, total = 900).all { it == BubbleMark.READ })
    }
}

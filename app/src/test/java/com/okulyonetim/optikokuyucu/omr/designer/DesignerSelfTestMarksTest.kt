package com.okulyonetim.optikokuyucu.omr.designer

import com.okulyonetim.optikokuyucu.omr.bubble.BubbleReadResult
import com.okulyonetim.optikokuyucu.omr.bubble.QuestionRead
import com.okulyonetim.optikokuyucu.omr.bubble.QuestionState
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkColumnRead
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkColumnState
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkGridRead
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkGridReadResult
import org.junit.Assert.assertEquals
import org.junit.Test

class DesignerSelfTestMarksTest {
    private val base = DesignerPageGeometry.apply(DesignerDocument("form", 1, "Form"))
    private val form = DesignerFormWizard.build(FormWizardSpec(lessons = listOf(FormWizardLesson("Fen", 12))), base)!!
    private val template = DesignerTemplateCompiler.compile(form)

    private fun readAs(marks: DesignerSelfTestMarks, wrongQuestions: Set<String> = emptySet(), wrongDigits: Set<String> = emptySet()) =
        BubbleReadResult(template.bubbleRows.map { row ->
            val choice = marks.questions[row.id]
            val state = if (row.id in wrongQuestions) QuestionState.SUSPICIOUS else if (choice == null) QuestionState.BLANK else QuestionState.MARKED
            QuestionRead(row.id, state, choice, 0.9, emptyMap())
        }) to MarkGridReadResult(template.markGrids.map { grid ->
            MarkGridRead(grid.id, grid.columns.map { column ->
                val value = marks.grids[grid.id]?.get(column.id)
                val state = if (column.id in wrongDigits) MarkColumnState.MARKED else if (value == null) MarkColumnState.BLANK else MarkColumnState.MARKED
                MarkColumnRead(column.id, state, if (column.id in wrongDigits) "7" else value, 0.9, emptyMap())
            })
        })

    @Test
    fun `a correct reading has no differences`() {
        val marks = DesignerSelfTestMarks.pattern(template)
        val (questions, grids) = readAs(marks)

        assertEquals(emptyList<String>(), marks.differences(form, template, questions, grids))
        assertEquals("12 soru ve 4 numara/kitapçık sütunu doğru okundu.", marks.summary())
    }

    @Test
    fun `wrong places are listed by area name`() {
        val marks = DesignerSelfTestMarks.pattern(template)
        val (questions, grids) = readAs(marks, setOf("fen:3", "fen:7", "fen:8", "fen:9"), setOf("2"))

        assertEquals(listOf("Öğrenci No 2", "Fen 3, 7–9"), marks.differences(form, template, questions, grids))
    }

    @Test
    fun `a mark on an empty sheet is a difference`() {
        val (questions, grids) = readAs(DesignerSelfTestMarks.EMPTY, setOf("fen:1"))

        assertEquals(listOf("Fen 1"), DesignerSelfTestMarks.EMPTY.differences(form, template, questions, grids))
    }
}

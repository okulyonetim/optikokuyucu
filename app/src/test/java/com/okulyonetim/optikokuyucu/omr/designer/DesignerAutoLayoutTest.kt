package com.okulyonetim.optikokuyucu.omr.designer

import com.okulyonetim.optikokuyucu.omr.template.TemplateRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignerAutoLayoutTest {
    private val base = DesignerPageGeometry.apply(DesignerDocument("form", 1, "Form"))
    private val scholarship = DesignerFormWizard.build(FormWizardSpec.PRESETS.first { it.first == "Bursluluk" }.second, base)!!

    private fun DesignerDocument.lesson(id: String) = components.first { it.id == id } as QuestionGroupComponent
    private fun assertUsable(document: DesignerDocument) {
        assertTrue(TemplateReadabilityAnalyzer.analyze(document).canSave)
        DesignerItems.all(document).forEach {
            assertNull(DesignerEditSafety.placementIssue(document, DesignerItems.placementBounds(document, it)!!))
        }
    }

    @Test
    fun `a larger page keeps the arrangement made by hand`() {
        val arranged = DesignerItems.translate(scholarship, listOf(DesignerItemRef.component("turkce")), 0.0, 60.0)

        val onA3 = DesignerAutoLayout.changePage(arranged, DesignerPaperSize.A3)!!

        assertUsable(onA3)
        assertEquals(60.0, onA3.lesson("turkce").topY - onA3.lesson("matematik").topY, 1e-6)
        assertEquals(
            arranged.lesson("fen-bilimleri").firstChoiceX - arranged.lesson("matematik").firstChoiceX,
            onA3.lesson("fen-bilimleri").firstChoiceX - onA3.lesson("matematik").firstChoiceX,
            1e-6
        )
    }

    @Test
    fun `turning or shrinking the page places all areas anew without losing any`() {
        listOf(
            DesignerAutoLayout.changePage(scholarship, orientation = DesignerPageOrientation.LANDSCAPE),
            DesignerAutoLayout.changePage(scholarship, DesignerPaperSize.A5)
        ).forEach { changed ->
            assertNotNull(changed)
            assertUsable(changed!!)
            assertEquals(DesignerItems.all(scholarship), DesignerItems.all(changed))
            assertEquals(scholarship.components.map { DesignerEditorLayout.componentBubbleRadius(it) },
                changed.components.map { DesignerEditorLayout.componentBubbleRadius(it) })
        }
    }

    @Test
    fun `a form that cannot fit leaves the decision to the teacher`() {
        assertNull(DesignerAutoLayout.changePage(scholarship, DesignerPaperSize.A6))
        assertNotNull(DesignerAutoLayout.changePage(base, DesignerPaperSize.A6))
    }

    @Test
    fun `overlapping areas are separated and long lessons are split into columns`() {
        val area = DesignerAreaCatalog.createAnswerArea(base).copy(questionCount = 60)
        val messy = base.copy(components = listOf(area, area.copy(id = "answers-2", questionIdPrefix = "answers-2")))

        val arranged = DesignerAutoLayout.arrange(messy)!!

        assertUsable(arranged)
        assertTrue(arranged.lesson("answers-1").columns > 1)
        assertEquals(60, arranged.lesson("answers-1").questionCount)
    }

    @Test
    fun `a frame moves together with its content and side text keeps its edge`() {
        val number = DesignerAreaCatalog.createNumberArea(base)
        val inside = DesignerComponentGeometry.printedBounds(number)
        val frame = DesignerBoxElement(
            "frame", TemplateRect(inside.left - 12, inside.top - 12, inside.width + 24, inside.height + 24), 1.2
        )
        val text = DesignerAreaCatalog.createDescriptionArea(base).copy(text = "Katlamayınız")
        val side = DesignerTextPresets.sideText(base, text, rightSide = true)
        val document = base.copy(
            components = listOf(number, DesignerAreaCatalog.createAnswerArea(base).copy(topY = 900.0)),
            visualElements = listOf(frame, side)
        )

        val turned = DesignerAutoLayout.changePage(document, orientation = DesignerPageOrientation.LANDSCAPE)!!

        assertUsable(turned)
        val movedFrame = DesignerItems.bounds(turned, DesignerItemRef.visual("frame"))!!
        val movedNumber = turned.components.filterIsInstance<NumericGridComponent>().single()
        assertEquals(frame.bounds.left - number.startX, movedFrame.left - movedNumber.startX, 1e-6)
        assertEquals(frame.bounds.top - number.topY, movedFrame.top - movedNumber.topY, 1e-6)
        assertTrue(DesignerItems.bounds(turned, DesignerItemRef.visual(side.id))!!.left > turned.space.width * 0.8)
    }
}

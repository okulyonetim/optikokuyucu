package com.okulyonetim.optikokuyucu.omr.designer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignerArrangementTest {
    private val base = DesignerPageGeometry.apply(DesignerDocument("form", 1, "Form"))
    private val first = DesignerAreaCatalog.createAnswerArea(base).copy(id = "a", questionIdPrefix = "a", label = "Fen", firstChoiceX = 150.0, topY = 300.0)
    private val document = base.copy(
        components = listOf(
            first,
            first.copy(id = "b", questionIdPrefix = "b", label = "Matematik", firstChoiceX = 320.0, topY = 360.0),
            first.copy(id = "c", questionIdPrefix = "c", label = "Türkçe", firstChoiceX = 700.0, topY = 330.0)
        )
    )
    private val all = document.components.map { DesignerItemRef.component(it.id) }
    private fun DesignerDocument.box(item: DesignerItemRef) = DesignerItems.placementBounds(this, item)!!

    @Test
    fun `several areas are aligned to each other`() {
        val aligned = DesignerArrangement.align(document, all, DesignerAlignment.TOP)

        assertEquals(1, all.map { Math.round(aligned.box(it).top * 1000) }.distinct().size)
        assertEquals(document.box(all[0]).top, aligned.box(all[2]).top, 1e-6)
        assertEquals(document.box(all[1]).left, aligned.box(all[1]).left, 1e-6)
    }

    @Test
    fun `a single area is aligned to the usable page`() {
        val page = DesignerAutoLayout.contentArea(document)

        val right = DesignerArrangement.align(document, all.take(1), DesignerAlignment.RIGHT)
        val center = DesignerArrangement.align(document, all.take(1), DesignerAlignment.CENTER)

        assertEquals(page.right, right.box(all[0]).right, 1e-6)
        assertEquals(page.center.x, center.box(all[0]).center.x, 1e-6)
    }

    @Test
    fun `gaps become equal while the outer areas stay`() {
        val even = DesignerArrangement.distribute(document, all, DesignerDistribution.HORIZONTAL)
        val boxes = all.map { even.box(it) }

        assertEquals(document.box(all[0]), boxes[0])
        assertEquals(document.box(all[2]).left, boxes[2].left, 1e-6)
        assertEquals(boxes[1].left - boxes[0].right, boxes[2].left - boxes[1].right, 1e-6)
        assertEquals(document, DesignerArrangement.distribute(document, all.take(2), DesignerDistribution.HORIZONTAL))
    }

    @Test
    fun `conflicts are named in words and point to the place`() {
        fun conflicts(form: DesignerDocument) = DesignerConflicts.find(form, DesignerTemplateCompiler.compile(form))
        val overlapping = DesignerItems.translate(document, all.take(1), 130.0, 0.0)
        val nameField = DesignerAreaCatalog.createStudentNameArea(document).copy(text = "Ad Soyad:")
        val textOnMarks = document.copy(
            visualElements = listOf(nameField.copy(bounds = nameField.bounds.copy(left = 150.0, top = 320.0)))
        )

        assertTrue(conflicts(document).isEmpty())
        val conflict = conflicts(overlapping).first()
        assertEquals("Fen ile Matematik üst üste geliyor.", conflict.message)
        assertTrue(conflict.blocking)
        assertTrue(conflict.overlap!!.width > 0)
        assertEquals("“Ad Soyad:” yazısı baloncuklara çok yakın.", conflicts(textOnMarks).first().message)
    }

    @Test
    fun `a title printed over foreign bubbles is a warning, not a save error`() {
        val form = document.copy(
            components = listOf(first.copy(label = "Çok uzun bir ders adı buraya sığmaz", topY = 380.0), first.copy(id = "b", questionIdPrefix = "b", label = "Matematik", firstChoiceX = 260.0))
        )
        val conflict = DesignerConflicts.find(form, DesignerTemplateCompiler.compile(form)).first { !it.blocking }

        assertEquals("Çok uzun bir ders adı buraya sığmaz başlığı veya soru numaraları Matematik baloncuklarının üstüne geliyor.", conflict.message)
        assertFalse(TemplateReadabilityAnalyzer.analyze(form).issues.any {
            it.type == ReadabilityIssueType.OMR_LABEL_OVERLAP && it.severity == ReadabilitySeverity.ERROR
        })
    }
}

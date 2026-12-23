package com.okulyonetim.optikokuyucu.ui

import com.okulyonetim.optikokuyucu.omr.designer.DesignerAreaCatalog
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerItemRef
import com.okulyonetim.optikokuyucu.omr.designer.DesignerItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignerEditorStateTest {
    private val empty = DesignerDocument("form", 1, "Form")
    private val area = DesignerAreaCatalog.createAnswerArea(empty)
    private val withArea = empty.copy(components = listOf(area))
    private val item = listOf(DesignerItemRef.component(area.id))

    @Test
    fun `a whole drag is one undo step`() {
        val editor = DesignerEditorState(empty)
        editor.edit(withArea)
        editor.beginGesture()
        repeat(20) { step -> editor.edit(DesignerItems.translate(withArea, item, step.toDouble(), 0.0)) }
        editor.endGesture()

        editor.undo()
        assertEquals(withArea, editor.document)
        editor.undo()
        assertEquals(empty, editor.document)
        assertFalse(editor.canUndo)
        assertTrue(editor.canRedo)
    }

    @Test
    fun `undo after saving keeps the new version number`() {
        val editor = DesignerEditorState(withArea)
        editor.edit(DesignerItems.translate(withArea, item, 30.0, 0.0))

        editor.onStored(editor.document.copy(version = 2, name = "Yeni ad"))
        editor.undo()

        assertEquals(2, editor.document.version)
        assertEquals("Yeni ad", editor.document.name)
        assertEquals(withArea.components, editor.document.components)
    }
}

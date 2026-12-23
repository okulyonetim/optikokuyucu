package com.okulyonetim.optikokuyucu.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerHistory

/** The form being edited together with its undo history. Every change goes through [edit]. */
@Stable
internal class DesignerEditorState(initial: DesignerDocument) {
    private val history = DesignerHistory(initial)

    var document by mutableStateOf(initial)
        private set
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    /** During a drag all intermediate positions become one undo step. */
    fun edit(next: DesignerDocument) =
        show(if (history.isTransactionActive()) history.updateTransaction(next) else history.commit(next))

    fun beginGesture() {
        history.beginTransaction()
    }

    fun endGesture() = show(history.endTransaction())

    fun undo() = show(history.undo())

    fun redo() = show(history.redo())

    /** The saved form may carry a new version number; undo must not bring the old one back. */
    fun onStored(stored: DesignerDocument) =
        show(history.rebase { it.copy(id = stored.id, version = stored.version, name = stored.name) })

    fun restart(document: DesignerDocument) = show(history.reset(document))

    private fun show(value: DesignerDocument) {
        document = value
        canUndo = history.canUndo()
        canRedo = history.canRedo()
    }
}

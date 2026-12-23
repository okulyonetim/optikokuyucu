package com.okulyonetim.optikokuyucu.omr.designer

import com.okulyonetim.optikokuyucu.omr.template.TemplateRect

enum class DesignerItemKind { COMPONENT, VISUAL }

/** Points to one area or visual element of a form. */
data class DesignerItemRef(val kind: DesignerItemKind, val id: String) {
    companion object {
        fun component(id: String) = DesignerItemRef(DesignerItemKind.COMPONENT, id)
        fun visual(id: String) = DesignerItemRef(DesignerItemKind.VISUAL, id)
    }
}

/** Lets the editor treat marking areas and visual elements alike. */
object DesignerItems {
    fun all(document: DesignerDocument): List<DesignerItemRef> =
        document.components.map { DesignerItemRef.component(it.id) } +
            document.visualElements.map { DesignerItemRef.visual(it.id) }

    /** Bubbles or visual content only; what the selection frame shows. */
    fun bounds(document: DesignerDocument, item: DesignerItemRef): TemplateRect? =
        measure(document, item, DesignerComponentGeometry::bounds)

    /** Includes titles and digit boxes; what has to stay inside the page. */
    fun placementBounds(document: DesignerDocument, item: DesignerItemRef): TemplateRect? =
        measure(document, item, DesignerComponentGeometry::interactionBounds)

    /** Moves the items by exactly the same distance, so their arrangement does not change. */
    fun translate(document: DesignerDocument, items: Collection<DesignerItemRef>, dx: Double, dy: Double): DesignerDocument =
        items.fold(document) { current, item ->
            when (item.kind) {
                DesignerItemKind.COMPONENT -> DesignerMobilePrecision.translateComponentExact(current, item.id, dx, dy)
                DesignerItemKind.VISUAL -> DesignerMobilePrecision.translateVisualExact(current, item.id, dx, dy)
            }
        }

    fun delete(document: DesignerDocument, items: Collection<DesignerItemRef>): DesignerDocument =
        items.fold(document) { current, item ->
            when (item.kind) {
                DesignerItemKind.COMPONENT -> DesignerDocumentEditor.deleteComponent(current, item.id)
                DesignerItemKind.VISUAL -> DesignerDocumentEditor.deleteVisualElement(current, item.id)
            }
        }

    /** The name a teacher recognises; ids such as "answers-3" mean nothing on screen. */
    fun name(document: DesignerDocument, item: DesignerItemRef): String = when (item.kind) {
        DesignerItemKind.COMPONENT -> document.components.firstOrNull { it.id == item.id }?.let(::componentName)
        DesignerItemKind.VISUAL -> document.visualElements.firstOrNull { it.id == item.id }?.let(::visualName)
    } ?: "Öğe"

    fun componentName(component: DesignerOmrComponent): String =
        DesignerEditorLayout.componentLabel(component).trim().ifBlank {
            when (component) {
                is QuestionGroupComponent -> "Cevap alanı"
                is NumericGridComponent -> "Numara alanı"
                is SingleChoiceComponent -> "Kitapçık alanı"
            }
        }

    private fun visualName(element: DesignerVisualElement): String = when (element) {
        is DesignerTextElement -> {
            val text = element.text.trim().replace('\n', ' ')
            if (text.isEmpty()) "Yazı" else "“${if (text.length > 24) text.take(24) + "…" else text}” yazısı"
        }
        is DesignerImageElement -> "Resim"
        is DesignerBoxElement -> "Kutu"
        is DesignerLineElement -> "Çizgi"
    }

    private fun measure(
        document: DesignerDocument,
        item: DesignerItemRef,
        componentBounds: (DesignerOmrComponent) -> TemplateRect
    ): TemplateRect? = when (item.kind) {
        DesignerItemKind.COMPONENT -> document.components.firstOrNull { it.id == item.id }?.let(componentBounds)
        DesignerItemKind.VISUAL ->
            document.visualElements.firstOrNull { it.id == item.id }?.let(DesignerVisualGeometry::bounds)
    }
}

package com.okulyonetim.optikokuyucu.omr.designer

import com.okulyonetim.optikokuyucu.omr.template.TemplateRect

enum class DesignerAlignment(val displayName: String) {
    LEFT("Sola"),
    CENTER("Ortala"),
    RIGHT("Sağa"),
    TOP("Üste"),
    MIDDLE("Ortaya"),
    BOTTOM("Alta")
}

enum class DesignerDistribution(val displayName: String) {
    HORIZONTAL("Yatay eşit aralık"),
    VERTICAL("Dikey eşit aralık")
}

/** Alignment and even spacing of selected items. Sizes never change. */
object DesignerArrangement {
    const val MIN_ITEMS_TO_DISTRIBUTE = 3

    /** One item is aligned to the usable page; several items are aligned to each other. */
    fun align(
        document: DesignerDocument,
        items: Collection<DesignerItemRef>,
        alignment: DesignerAlignment
    ): DesignerDocument {
        val boxes = boxes(document, items)
        if (boxes.isEmpty()) return document
        val target = if (boxes.size == 1) DesignerAutoLayout.contentArea(document) else union(boxes.map { it.second })
        return boxes.fold(document) { current, (item, box) ->
            val dx = when (alignment) {
                DesignerAlignment.LEFT -> target.left - box.left
                DesignerAlignment.CENTER -> target.left + target.width / 2.0 - (box.left + box.width / 2.0)
                DesignerAlignment.RIGHT -> target.right - box.right
                else -> 0.0
            }
            val dy = when (alignment) {
                DesignerAlignment.TOP -> target.top - box.top
                DesignerAlignment.MIDDLE -> target.top + target.height / 2.0 - (box.top + box.height / 2.0)
                DesignerAlignment.BOTTOM -> target.bottom - box.bottom
                else -> 0.0
            }
            DesignerItems.translate(current, listOf(item), dx, dy)
        }
    }

    /** Keeps the outer two items where they are and makes all gaps between neighbours equal. */
    fun distribute(
        document: DesignerDocument,
        items: Collection<DesignerItemRef>,
        direction: DesignerDistribution
    ): DesignerDocument {
        val horizontal = direction == DesignerDistribution.HORIZONTAL
        fun start(box: TemplateRect) = if (horizontal) box.left else box.top
        fun size(box: TemplateRect) = if (horizontal) box.width else box.height
        val boxes = boxes(document, items).sortedBy { start(it.second) + size(it.second) / 2.0 }
        if (boxes.size < MIN_ITEMS_TO_DISTRIBUTE) return document
        val first = start(boxes.first().second)
        val last = boxes.last().second.let { start(it) + size(it) }
        val gap = (last - first - boxes.sumOf { size(it.second) }) / (boxes.size - 1)
        var position = first
        return boxes.fold(document) { current, (item, box) ->
            val delta = position - start(box)
            position += size(box) + gap
            DesignerItems.translate(
                current, listOf(item), if (horizontal) delta else 0.0, if (horizontal) 0.0 else delta
            )
        }
    }

    private fun boxes(document: DesignerDocument, items: Collection<DesignerItemRef>) =
        items.distinct().mapNotNull { item ->
            val locked = item.kind == DesignerItemKind.VISUAL &&
                document.visualElements.any { it.id == item.id && it.locked }
            if (locked) null else DesignerItems.placementBounds(document, item)?.let { item to it }
        }

    private fun union(boxes: List<TemplateRect>): TemplateRect {
        val left = boxes.minOf { it.left }
        val top = boxes.minOf { it.top }
        return TemplateRect(left, top, boxes.maxOf { it.right } - left, boxes.maxOf { it.bottom } - top)
    }
}

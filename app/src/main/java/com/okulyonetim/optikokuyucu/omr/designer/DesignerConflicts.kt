package com.okulyonetim.optikokuyucu.omr.designer

import com.okulyonetim.optikokuyucu.omr.template.OmrTemplate
import com.okulyonetim.optikokuyucu.omr.template.TemplateRect
import kotlin.math.max
import kotlin.math.min

/** Two things on the form that get in each other's way, in words and as places to highlight. */
data class DesignerConflict(
    val message: String,
    val areas: List<TemplateRect>,
    /** Where exactly the two meet, if they really cover each other. */
    val overlap: TemplateRect?,
    /** The form cannot be saved like this; otherwise it is only likely to be read badly. */
    val blocking: Boolean
)

/**
 * Names the problems the save check would report. Cheap enough to run while an area is dragged; the
 * rules themselves stay in the two safety analyzers.
 */
object DesignerConflicts {
    fun find(document: DesignerDocument, template: OmrTemplate?): List<DesignerConflict> {
        val issues = DesignerOmrSafetyAnalyzer.analyze(document) +
            template?.let { DesignerVisualSafetyAnalyzer.analyze(document, it) }.orEmpty()
        return issues.mapNotNull { issue -> describe(document, issue) }
            .distinctBy { it.message }
            .sortedByDescending { it.blocking }
    }

    private fun describe(document: DesignerDocument, issue: ReadabilityIssue): DesignerConflict? {
        val items = issue.elementIds.mapNotNull(::itemOf).filter { DesignerItems.bounds(document, it) != null }
        if (items.isEmpty()) return null
        val names = items.map { DesignerItems.name(document, it) }
        val message = when (issue.type) {
            ReadabilityIssueType.OMR_AREA_OVERLAP -> "${names[0]} ile ${names[1]} üst üste geliyor."
            ReadabilityIssueType.OMR_LABEL_OVERLAP ->
                "${names[0]} başlığı veya soru numaraları ${names[1]} baloncuklarının üstüne geliyor."
            ReadabilityIssueType.VISUAL_MARK_CLEARANCE -> "${names[0]} baloncuklara çok yakın."
            ReadabilityIssueType.VISUAL_FIDUCIAL_CLEARANCE -> "${names[0]} köşe işaretine çok yakın."
            ReadabilityIssueType.OMR_AREA_OUTSIDE_PAGE,
            ReadabilityIssueType.VISUAL_EDGE_CLEARANCE -> "${names[0]} sayfanın dışına taşıyor."
            ReadabilityIssueType.QUESTION_NUMBER_OVERLAP -> "${names[0]} ile ${names[1]} aynı soru numaralarını kullanıyor."
            else -> return null
        }
        val areas = items.mapNotNull { DesignerItems.bounds(document, it) }
        return DesignerConflict(
            message = message,
            areas = areas,
            overlap = areas.takeIf { it.size == 2 }?.let { (first, second) -> intersection(first, second) },
            blocking = issue.severity == ReadabilitySeverity.ERROR
        )
    }

    private fun intersection(first: TemplateRect, second: TemplateRect): TemplateRect? {
        val left = max(first.left, second.left)
        val top = max(first.top, second.top)
        val width = min(first.right, second.right) - left
        val height = min(first.bottom, second.bottom) - top
        return if (width > 0.0 && height > 0.0) TemplateRect(left, top, width, height) else null
    }

    private fun itemOf(elementId: String): DesignerItemRef? = when {
        elementId.startsWith(COMPONENT) -> DesignerItemRef.component(elementId.removePrefix(COMPONENT))
        elementId.startsWith(VISUAL) -> DesignerItemRef.visual(elementId.removePrefix(VISUAL))
        else -> null
    }

    private const val COMPONENT = "component:"
    private const val VISUAL = "visual:"
}

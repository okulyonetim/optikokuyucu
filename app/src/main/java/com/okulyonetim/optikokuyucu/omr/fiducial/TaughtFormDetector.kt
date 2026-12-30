package com.okulyonetim.optikokuyucu.omr.fiducial

import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import com.okulyonetim.optikokuyucu.omr.geometry.ImagePoint
import com.okulyonetim.optikokuyucu.omr.geometry.ProjectiveTransform
import com.okulyonetim.optikokuyucu.omr.template.OmrTemplate
import com.okulyonetim.optikokuyucu.omr.template.TemplatePoint

/** Reports a located taught form the way the marker detector reports one of the app's own forms. */
internal class TaughtFormDetector(form: TaughtForm, private val template: OmrTemplate) {
    private val locator = TaughtFormLocator(form)
    private val answers: List<TemplatePoint> =
        template.bubbleRows.flatMap { row -> row.bubbles.map { it.center } } +
            template.markGrids.flatMap { grid -> grid.columns.flatMap { column -> column.marks.map { it.center } } }

    fun detect(image: GrayImage): FiducialDetectionResult {
        val registration = locator.locate(image) ?: return FiducialDetectionResult.Empty
        // A bubble beyond the edge of the photo would be read as left empty.
        if (!shows(image, registration.templateToImage)) return FiducialDetectionResult.Empty
        return detectionOf(registration, template, image.width, image.height) ?: FiducialDetectionResult.Empty
    }

    private fun shows(image: GrayImage, transform: ProjectiveTransform): Boolean = answers.all { point ->
        val margin = TaughtForm.BUBBLE_RADIUS * 1.2
        listOf(-margin to -margin, margin to -margin, margin to margin, -margin to margin).all { (dx, dy) ->
            transform.map(point.x + dx, point.y + dy)?.let { (x, y) -> x >= 0 && y >= 0 && x < image.width && y < image.height } == true
        }
    }
}

/** True for a form that was bought and not printed by the app: it carries none of the corner markers. */
val OmrTemplate.isBought: Boolean
    get() = taughtForm != null || PrintedForms.of(fiducials) != null

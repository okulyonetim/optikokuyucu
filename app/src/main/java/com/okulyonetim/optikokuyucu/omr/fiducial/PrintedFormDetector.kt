package com.okulyonetim.optikokuyucu.omr.fiducial

import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import com.okulyonetim.optikokuyucu.omr.geometry.ImagePoint
import com.okulyonetim.optikokuyucu.omr.geometry.ImageQuadrilateral
import com.okulyonetim.optikokuyucu.omr.geometry.QuadrilateralQualityEvaluator
import com.okulyonetim.optikokuyucu.omr.template.FiducialCorner
import com.okulyonetim.optikokuyucu.omr.template.FiducialSpec
import com.okulyonetim.optikokuyucu.omr.template.OmrTemplate

/** Reports a located bought form the way the marker detector reports one of the app's own forms. */
internal class PrintedFormDetector(form: PrintedForm, private val template: OmrTemplate) {
    private val locator = PrintedFormLocator(form, template)

    fun detect(image: GrayImage): FiducialDetectionResult {
        val match = locator.locate(image) ?: return FiducialDetectionResult.Empty
        val transform = match.registration?.templateToImage
        val corners = template.fiducials.mapNotNull { spec -> transform?.mapTemplate(spec.bounds.center)?.let { spec to it } }
        if (corners.size != template.fiducials.size) {
            // Only the left edge is in view: half of the corners, no page yet.
            return FiducialDetectionResult.Empty.copy(
                detectedMarkers = template.fiducials
                    .filter { it.corner == FiducialCorner.TOP_LEFT || it.corner == FiducialCorner.BOTTOM_LEFT }
                    .associate { it.markerId to marker(it, ImagePoint(0.0, 0.0)) }
            )
        }
        val byCorner = corners.associate { (spec, point) -> spec.corner to point }
        val quad = ImageQuadrilateral(
            topLeft = byCorner.getValue(FiducialCorner.TOP_LEFT),
            topRight = byCorner.getValue(FiducialCorner.TOP_RIGHT),
            bottomRight = byCorner.getValue(FiducialCorner.BOTTOM_RIGHT),
            bottomLeft = byCorner.getValue(FiducialCorner.BOTTOM_LEFT)
        )
        return FiducialDetectionResult(
            detectedMarkers = corners.associate { (spec, point) -> spec.markerId to marker(spec, point) },
            pageQuadrilateral = quad,
            quality = QuadrilateralQualityEvaluator.evaluate(quad, image.width, image.height),
            canonicalRegistration = match.registration
        )
    }

    private fun marker(spec: FiducialSpec, point: ImagePoint) =
        DetectedFiducial(markerId = spec.markerId, corners = emptyList(), center = point)
}

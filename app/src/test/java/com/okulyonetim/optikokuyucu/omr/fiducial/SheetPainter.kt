package com.okulyonetim.optikokuyucu.omr.fiducial

import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import com.okulyonetim.optikokuyucu.omr.geometry.CanonicalHomographySolver
import com.okulyonetim.optikokuyucu.omr.geometry.ImagePoint
import com.okulyonetim.optikokuyucu.omr.geometry.ImageQuadrilateral
import com.okulyonetim.optikokuyucu.omr.geometry.ProjectiveTransform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** Draws an invented answer sheet and takes photos of it, so that no publisher's form is needed here. */
internal class SheetPainter(val width: Int, val height: Int, private val seed: Int) {
    private val pixels = FloatArray(width * height) { PAPER }

    private fun ink(x: Int, y: Int, value: Float, share: Float) {
        if (x !in 0 until width || y !in 0 until height || share <= 0f) return
        val index = y * width + x
        pixels[index] = pixels[index] * (1 - share.coerceAtMost(1f)) + value * share.coerceAtMost(1f)
    }

    fun box(left: Int, top: Int, right: Int, bottom: Int, value: Float = 45f) {
        for (y in top until bottom) for (x in left until right) ink(x, y, value, 1f)
    }

    /** Letters of an unknown alphabet; the same word always looks the same. */
    fun text(word: String, left: Int, top: Int, size: Int = 3, value: Float = 50f) {
        word.forEachIndexed { index, char ->
            if (char == ' ') return@forEachIndexed
            val strokes = Random(char.code * 31 + seed)
            for (row in 0 until 7) for (column in 0 until 5) {
                if (strokes.nextInt(100) < 48) {
                    val x = left + (index * 6 + column) * size
                    val y = top + row * size
                    for (dy in 0 until size) for (dx in 0 until size) ink(x + dx, y + dy, value, 1f)
                }
            }
        }
    }

    /** [heavy] prints a large dark letter, as some publishers do; it alone is a third of a mark. */
    fun bubble(x: Double, y: Double, filled: Boolean, heavy: Boolean = false) {
        for (py in (y - RADIUS - 2).toInt()..(y + RADIUS + 2).toInt()) for (px in (x - RADIUS - 2).toInt()..(x + RADIUS + 2).toInt()) {
            val distance = hypot(px + 0.5 - x, py + 0.5 - y)
            ink(px, py, 95f, (1.3 - abs(distance - RADIUS)).toFloat())
            // The letter in the bubble.
            if (abs(px + 0.5 - x) < 0.9 && abs(py + 0.5 - y) < 3.5) ink(px, py, 120f, 0.7f)
            if (heavy && abs(px + 0.5 - x) < 4.0 && abs(py + 0.5 - y) < 5.5 && (py - y.toInt()) % 3 != 0) ink(px, py, 55f, 0.9f)
            if (filled) ink(px, py, 60f, (RADIUS - 0.5 - distance).toFloat())
        }
    }

    /** The sheet lying on a dark table; [corners] say where its corners end up in the photo. A [curl] lifts its middle by that many units. */
    fun photo(photoWidth: Int, photoHeight: Int, corners: List<Pair<Double, Double>>, curl: Double = 0.0): GrayImage {
        val toSheet = requireNotNull(
            CanonicalHomographySolver.solveFourPointTransform(
                corners, listOf(0.0 to 0.0, width.toDouble() to 0.0, width.toDouble() to height.toDouble(), 0.0 to height.toDouble())
            )
        )
        val noise = Random(seed)
        val result = ByteArray(photoWidth * photoHeight)
        for (y in 0 until photoHeight) for (x in 0 until photoWidth) {
            var sum = 0f
            // Four samples a pixel, as a camera averages the light that falls on it.
            for (sample in 0 until 4) {
                val place = toSheet.map(x + 0.25 + sample % 2 * 0.5, y + 0.25 + sample / 2 * 0.5)
                val sx = place?.first?.toInt() ?: -1
                val sy = place?.let { (it.second + curl * sin(PI * it.second / height)).toInt() } ?: -1
                val inside = place != null && place.first >= 0 && place.second >= 0 && sx < width && sy < height
                sum += if (inside) pixels[sy * width + sx] else TABLE
            }
            // Darker towards one side, as under a lamp.
            val light = 1f - 0.22f * x / photoWidth
            result[y * photoWidth + x] = (sum / 4 * light + noise.nextInt(-5, 6)).toInt().coerceIn(0, 255).toByte()
        }
        return GrayImage(photoWidth, photoHeight, result)
    }

    companion object {
        const val RADIUS = 9.0
        private const val PAPER = 232f
        private const val TABLE = 72f

        fun corners(points: List<Pair<Double, Double>>): ImageQuadrilateral {
            val (a, b, c, d) = points.map { ImagePoint(it.first, it.second) }
            return ImageQuadrilateral(a, b, c, d)
        }

        fun identity() = ProjectiveTransform(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0))
    }
}

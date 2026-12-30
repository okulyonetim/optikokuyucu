package com.okulyonetim.optikokuyucu.omr.fiducial

import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import com.okulyonetim.optikokuyucu.omr.geometry.ProjectiveTransform

/**
 * Draws the part of [source] that [toSource] points at into a new image of [width] x [height] pixels.
 * One output pixel covers [unit] units of the coordinates [toSource] expects. Outside the photo the
 * result is white. Plain arrays, so everything built on it runs in JVM tests.
 */
internal fun warpGray(source: GrayImage, toSource: ProjectiveTransform, width: Int, height: Int, unit: Double = 1.0): GrayImage {
    val h = toSource.coefficients()
    val pixels = ByteArray(width * height)
    val maxX = source.width - 1
    val maxY = source.height - 1
    for (y in 0 until height) {
        val v = (y + 0.5) * unit
        var a = h[1] * v + h[2] + h[0] * unit * 0.5
        var b = h[4] * v + h[5] + h[3] * unit * 0.5
        var c = h[7] * v + h[8] + h[6] * unit * 0.5
        val base = y * width
        for (x in 0 until width) {
            val sx = (a / c - 0.5).toFloat()
            val sy = (b / c - 0.5).toFloat()
            a += h[0] * unit
            b += h[3] * unit
            c += h[6] * unit
            if (sx < 0f || sy < 0f || sx >= maxX || sy >= maxY) {
                pixels[base + x] = -1
                continue
            }
            val x0 = sx.toInt()
            val y0 = sy.toInt()
            val fx = sx - x0
            val fy = sy - y0
            val at = y0 * source.width + x0
            val top = (source.pixels[at].toInt() and 0xFF) * (1f - fx) + (source.pixels[at + 1].toInt() and 0xFF) * fx
            val next = at + source.width
            val bottom = (source.pixels[next].toInt() and 0xFF) * (1f - fx) + (source.pixels[next + 1].toInt() and 0xFF) * fx
            pixels[base + x] = (top * (1f - fy) + bottom * fy + 0.5f).toInt().toByte()
        }
    }
    return GrayImage(width, height, pixels)
}

/** Averages blocks of [factor] x [factor] pixels. */
internal fun GrayImage.shrunk(factor: Int): GrayImage {
    if (factor <= 1) return this
    val w = width / factor
    val h = height / factor
    val result = ByteArray(w * h)
    val area = factor * factor
    for (y in 0 until h) for (x in 0 until w) {
        var sum = 0
        for (dy in 0 until factor) {
            val from = (y * factor + dy) * width + x * factor
            for (index in from until from + factor) sum += pixels[index].toInt() and 0xFF
        }
        result[y * w + x] = ((sum + area / 2) / area).toByte()
    }
    return GrayImage(w, h, result)
}

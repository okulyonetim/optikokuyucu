package com.okulyonetim.optikokuyucu.omr.fiducial

import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import com.okulyonetim.optikokuyucu.omr.geometry.ProjectiveTransform
import com.okulyonetim.optikokuyucu.omr.template.FiducialCorner
import com.okulyonetim.optikokuyucu.omr.template.FiducialSpec
import com.okulyonetim.optikokuyucu.omr.template.TemplateRect
import com.okulyonetim.optikokuyucu.omr.template.TemplateSize
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A solid printed shape: a timing mark, a corner square, a heading bar. Such shapes are found in a
 * photo without knowing where the sheet is. [angle] is the direction of the long side in radians.
 */
internal data class SolidMark(
    val x: Double,
    val y: Double,
    val length: Double,
    val thickness: Double,
    val angle: Double,
    /** Found among the coloured bars instead of the black marks; the two are never mixed up. */
    val coloured: Boolean
)

/**
 * A bought form that a teacher has shown to the app: what is needed to find the same sheet again in
 * a photo. Everything is given in the space of the form, in which a bubble has [BUBBLE_RADIUS].
 */
class TaughtForm internal constructor(
    val space: TemplateSize,
    /** The empty sheet with even light, one pixel for [PICTURE_UNIT] units. */
    val picture: GrayImage,
    /** In the proportions of the paper: x is multiplied by [bubbleShape]. */
    internal val solids: List<SolidMark>,
    val bubbles: List<SheetBubble>,
    /**
     * Width of a printed bubble by its height. In the space of the form every bubble is round, so a
     * sheet with ovals is narrower there than on paper.
     */
    val bubbleShape: Double
) {
    /** One pixel per unit, for a form that was saved without its photo. */
    internal fun enlargedPicture(): GrayImage = warpGray(
        picture, ProjectiveTransform(doubleArrayOf(1.0 / PICTURE_UNIT, 0.0, 0.0, 0.0, 1.0 / PICTURE_UNIT, 0.0, 0.0, 0.0, 1.0)), space.width.toInt(), space.height.toInt()
    )

    /** The form with the bubbles of [grids], also of those that were laid over the print by hand. */
    internal fun including(grids: List<BubbleGrid>): TaughtForm {
        var all = bubbles
        grids.forEach { grid ->
            val places = grid.columns.flatMap { x -> grid.rows.map { y -> x to y } }
            if (places.all { (x, y) -> all.any { abs(it.x - x) < BUBBLE_RADIUS / 2 && abs(it.y - y) < BUBBLE_RADIUS / 2 } }) return@forEach
            val block = (all.maxOfOrNull { it.block } ?: -1) + 1
            all = all.filterNot { it.x > grid.left - BUBBLE_RADIUS && it.x < grid.right + BUBBLE_RADIUS && it.y > grid.top - BUBBLE_RADIUS && it.y < grid.bottom + BUBBLE_RADIUS } +
                places.map { (x, y) -> SheetBubble(x, y, block) }
        }
        return if (all === bubbles) this else TaughtForm(space, picture, solids, all, bubbleShape)
    }

    private val encoded: ByteArray by lazy { TaughtFormCodec.encode(this) }

    fun toBytes(): ByteArray = encoded.copyOf()

    override fun equals(other: Any?): Boolean = this === other || other is TaughtForm && encoded.contentEquals(other.encoded)
    override fun hashCode(): Int = encoded.contentHashCode()

    companion object {
        const val BUBBLE_RADIUS = 10.0
        const val PICTURE_UNIT = 2.0

        /**
         * The app's own forms are found by four corner markers and every template has to name four. A
         * taught form has none; these stand for its corners and are never printed or searched.
         */
        fun fiducials(space: TemplateSize): List<FiducialSpec> = FiducialCorner.entries.mapIndexed { index, corner ->
            val right = corner == FiducialCorner.TOP_RIGHT || corner == FiducialCorner.BOTTOM_RIGHT
            val bottom = corner == FiducialCorner.BOTTOM_RIGHT || corner == FiducialCorner.BOTTOM_LEFT
            FiducialSpec(
                corner = corner,
                markerId = FIRST_MARKER_ID + index,
                bounds = TemplateRect(
                    left = if (right) space.width - CORNER else 0.0,
                    top = if (bottom) space.height - CORNER else 0.0,
                    width = CORNER,
                    height = CORNER
                )
            )
        }

        fun fromBytes(bytes: ByteArray): TaughtForm = TaughtFormCodec.decode(bytes)

        private const val FIRST_MARKER_ID = 900
        private const val CORNER = 20.0
    }
}

private object TaughtFormCodec {
    fun encode(form: TaughtForm): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(DeflaterOutputStream(bytes)).use { out ->
            out.writeByte(VERSION)
            out.writeDouble(form.space.width)
            out.writeDouble(form.space.height)
            out.writeDouble(form.bubbleShape)
            out.writeInt(form.solids.size)
            form.solids.forEach { mark ->
                listOf(mark.x, mark.y, mark.length, mark.thickness, mark.angle).forEach { out.writeFloat(it.toFloat()) }
                out.writeBoolean(mark.coloured)
            }
            out.writeInt(form.bubbles.size)
            form.bubbles.forEach { bubble ->
                out.writeFloat(bubble.x.toFloat())
                out.writeFloat(bubble.y.toFloat())
                out.writeShort(bubble.block)
            }
            out.writeInt(form.picture.width)
            out.writeInt(form.picture.height)
            // Sixteen shades are plenty for lines and letters and pack four times better.
            val pixels = form.picture.pixels
            for (index in pixels.indices step 2) {
                val second = if (index + 1 < pixels.size) shade(pixels[index + 1]) else 0
                out.writeByte(shade(pixels[index]) shl 4 or second)
            }
        }
        return bytes.toByteArray()
    }

    fun decode(bytes: ByteArray): TaughtForm = DataInputStream(InflaterInputStream(ByteArrayInputStream(bytes))).use { input ->
        require(input.readByte().toInt() == VERSION) { "Bu form uygulamanın daha yeni bir sürümüyle tanıtılmış." }
        val space = TemplateSize(input.readDouble(), input.readDouble())
        val bubbleShape = input.readDouble()
        val solids = List(count(input, 5_000)) {
            SolidMark(
                x = input.readFloat().toDouble(), y = input.readFloat().toDouble(), length = input.readFloat().toDouble(),
                thickness = input.readFloat().toDouble(), angle = input.readFloat().toDouble(), coloured = input.readBoolean()
            )
        }
        val bubbles = List(count(input, 20_000)) {
            SheetBubble(input.readFloat().toDouble(), input.readFloat().toDouble(), input.readShort().toInt())
        }
        val width = count(input, 4_000)
        val height = count(input, 4_000)
        val packed = ByteArray((width * height + 1) / 2).also(input::readFully)
        val pixels = ByteArray(width * height) { index ->
            val shade = if (index % 2 == 0) packed[index / 2].toInt() shr 4 and 0xF else packed[index / 2].toInt() and 0xF
            (shade * 17).toByte()
        }
        TaughtForm(space, GrayImage(width, height, pixels), solids, bubbles, bubbleShape)
    }

    private fun shade(pixel: Byte): Int = ((pixel.toInt() and 0xFF) / 17.0).roundToInt()
    private fun count(input: DataInputStream, max: Int): Int = input.readInt().also { require(it in 0..max) { "Form dosyası bozuk." } }
    private const val VERSION = 1
}

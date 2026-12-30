package com.okulyonetim.optikokuyucu.omr.gallery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage

/** A photo of a sheet the way the teacher sees it: upright and at a size the phone can work with. */
object SheetPhoto {
    fun load(context: Context, uri: Uri, maxEdge: Int = MAX_EDGE): Bitmap {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return loadOld(context, uri, maxEdge)
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > maxEdge) {
                val scale = maxEdge.toDouble() / longest
                decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
            }
        }
    }

    /** Up to Android 8 the size and the direction of a photo have to be handled here. */
    private fun loadOld(context: Context, uri: Uri, maxEdge: Int): Bitmap {
        fun <T> open(use: (java.io.InputStream) -> T): T =
            requireNotNull(context.contentResolver.openInputStream(uri)) { "Görsel açılamadı." }.use(use)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (inSampleSize * 2) >= maxEdge) inSampleSize *= 2
        }
        val bitmap = requireNotNull(open { BitmapFactory.decodeStream(it, null, options) }) { "Görsel açılamadı." }
        val direction = runCatching { open { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) } }.getOrNull()
        return when (direction) {
            ExifInterface.ORIENTATION_ROTATE_90 -> turned(bitmap, 90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> turned(bitmap, 180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> turned(bitmap, 270f)
            else -> bitmap
        }
    }

    fun turned(photo: Bitmap, degrees: Float = 90f): Bitmap =
        Bitmap.createBitmap(photo, 0, 0, photo.width, photo.height, Matrix().apply { postRotate(degrees) }, true)

    fun gray(photo: Bitmap): GrayImage {
        val pixels = ByteArray(photo.width * photo.height)
        val row = IntArray(photo.width)
        for (y in 0 until photo.height) {
            photo.getPixels(row, 0, photo.width, 0, y, photo.width, 1)
            for (x in row.indices) {
                val color = row[x]
                val value = ((color shr 16 and 0xFF) * 299 + (color shr 8 and 0xFF) * 587 + (color and 0xFF) * 114) / 1000
                pixels[y * photo.width + x] = value.toByte()
            }
        }
        return GrayImage(photo.width, photo.height, pixels)
    }

    fun picture(image: GrayImage): Bitmap {
        val colors = IntArray(image.pixels.size) { val v = image.pixels[it].toInt() and 0xFF; 0xFF shl 24 or (v shl 16) or (v shl 8) or v }
        return Bitmap.createBitmap(colors, image.width, image.height, Bitmap.Config.ARGB_8888)
    }

    private const val MAX_EDGE = 3000
}

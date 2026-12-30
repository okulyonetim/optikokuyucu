package com.okulyonetim.optikokuyucu.ocr

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.okulyonetim.optikokuyucu.omr.designer.PrintedWord

/** Printed words on a picture, read on the phone itself. Must not be called on the main thread. */
object PictureText {
    fun read(picture: Bitmap): List<PrintedWord> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            Tasks.await(recognizer.process(InputImage.fromBitmap(picture, 0))).textBlocks
                .flatMap { it.lines }
                .flatMap { it.elements }
                .mapNotNull { element ->
                    val box = element.boundingBox ?: return@mapNotNull null
                    PrintedWord(element.text.trim(), box.left.toDouble(), box.top.toDouble(), box.right.toDouble(), box.bottom.toDouble())
                }
                .filter { it.text.isNotEmpty() }
        } finally {
            recognizer.close()
        }
    }
}

package com.okulyonetim.optikokuyucu.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.ui.theme.OptikBorder
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import java.io.File

private data class RenderedPdfPage(
    val bitmap: Bitmap,
    val pageCount: Int
)

@Composable
fun PdfReportPreview(
    pdfBytes: ByteArray,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hash = remember(pdfBytes) { pdfBytes.contentHashCode() }
    var pageIndex by remember(hash) { mutableStateOf(0) }
    val rendered = remember(hash, pageIndex) {
        runCatching { renderPdfPage(context.applicationContext, pdfBytes, pageIndex) }.getOrNull()
    }

    DisposableEffect(rendered?.bitmap) {
        onDispose {
            val bitmap = rendered?.bitmap
            if (bitmap != null && !bitmap.isRecycled) bitmap.recycle()
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        if (rendered == null) {
            ProductEmptyState(
                title = "PDF önizlenemedi",
                body = "Rapor PDF'i oluşturuldu ancak sayfa görüntüsü hazırlanamadı."
            )
        } else {
            if (rendered.pageCount > 1) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ProductBarAction(Icons.Rounded.ChevronLeft, "Önceki sayfa", enabled = pageIndex > 0) { pageIndex-- }
                    Text(
                        "Sayfa ${pageIndex + 1} / ${rendered.pageCount}",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center
                    )
                    ProductBarAction(Icons.Rounded.ChevronRight, "Sonraki sayfa", enabled = pageIndex + 1 < rendered.pageCount) { pageIndex++ }
                }
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = OptikShape.xs,
                border = BorderStroke(OptikBorder.hairline, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Image(
                    bitmap = rendered.bitmap.asImageBitmap(),
                    contentDescription = "Rapor PDF önizleme sayfası ${pageIndex + 1}",
                    modifier = Modifier.fillMaxWidth(),
                    contentScale = ContentScale.FillWidth
                )
            }
        }
    }
}

private fun renderPdfPage(context: Context, pdfBytes: ByteArray, pageIndex: Int): RenderedPdfPage =
    readPdf(context, pdfBytes) { renderer ->
        RenderedPdfPage(
            bitmap = renderer.pageBitmap(pageIndex.coerceIn(0, renderer.pageCount - 1), PREVIEW_LONG_SIDE),
            pageCount = renderer.pageCount
        )
    }

/** [PdfRenderer] reads only from a file, so the document lies in the cache while [block] runs. */
internal fun <T> readPdf(context: Context, pdfBytes: ByteArray, block: (PdfRenderer) -> T): T {
    val cacheFile = File.createTempFile("report-preview-", ".pdf", context.cacheDir)
    try {
        cacheFile.writeBytes(pdfBytes)
        // The renderer closes the descriptor; it stays open only when the file is no valid PDF.
        val descriptor = ParcelFileDescriptor.open(cacheFile, ParcelFileDescriptor.MODE_READ_ONLY)
        try {
            return PdfRenderer(descriptor).use { renderer ->
                require(renderer.pageCount > 0) { "PDF sayfası bulunamadı." }
                block(renderer)
            }
        } finally {
            runCatching { descriptor.close() }
        }
    } finally {
        cacheFile.delete()
    }
}

internal fun PdfRenderer.pageBitmap(index: Int, longSide: Int): Bitmap = openPage(index).use { page ->
    val scale = longSide / maxOf(page.width, page.height).toFloat()
    val bitmap = Bitmap.createBitmap(
        (page.width * scale).toInt().coerceAtLeast(1),
        (page.height * scale).toInt().coerceAtLeast(1),
        Bitmap.Config.ARGB_8888
    )
    bitmap.eraseColor(android.graphics.Color.WHITE)
    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
    bitmap
}

private const val PREVIEW_LONG_SIDE = 1800

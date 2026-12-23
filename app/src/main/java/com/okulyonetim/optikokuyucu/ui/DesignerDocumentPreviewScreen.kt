package com.okulyonetim.optikokuyucu.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerGalleryTestAsset
import com.okulyonetim.optikokuyucu.omr.designer.DesignerPreviewSampleData
import com.okulyonetim.optikokuyucu.ui.theme.OptikBorder
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing

/** Print-like read-only view backed by the same DesignerDocument/DesignerPrintRenderer path as PDF. */
@Composable
internal fun DesignerDocumentPreviewScreen(
    document: DesignerDocument,
    openCvReady: Boolean,
    onBack: () -> Unit,
    onEdit: () -> Unit
) {
    val sampleDocument = remember(document) { DesignerPreviewSampleData.document(document) }
    val sampleNumbers = remember(document) { DesignerPreviewSampleData.numericHeaderValues(document) }
    val sampleNumberMarks = remember(document) { DesignerPreviewSampleData.markedGridChoices(document) }
    val bitmapResult = remember(sampleDocument, sampleNumbers, sampleNumberMarks, openCvReady) {
        if (!openCvReady) {
            Result.failure<Bitmap>(IllegalStateException("OpenCV hazır değil."))
        } else {
            runCatching {
                DesignerGalleryTestAsset.render(
                    document = sampleDocument,
                    markedGridChoices = sampleNumberMarks,
                    numericHeaderValues = sampleNumbers
                )
            }
        }
    }
    val bitmap = bitmapResult.getOrNull()
    DisposableEffect(bitmap) {
        onDispose { bitmap?.takeIf { !it.isRecycled }?.recycle() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        ProductTopBar(
            title = document.name,
            subtitle = "Örnek öğrenciyle baskı görünümü",
            onBack = onBack,
            actions = { ProductBarButton("Düzenle", onClick = onEdit) }
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = OptikSpacing.page, end = OptikSpacing.page, bottom = OptikSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "${document.name} önizlemesi",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(OptikShape.xs)
                        .border(OptikBorder.hairline, MaterialTheme.colorScheme.outlineVariant, OptikShape.xs),
                    contentScale = ContentScale.FillWidth
                )
            } else {
                ProductNotice(bitmapResult.exceptionOrNull()?.message ?: "Önizleme oluşturulamadı.", tone = ProductBadgeTone.RED)
            }

            // PDF export still uses the original template. Example values exist only in preview.
            DesignerPdfExportCard(document = document)
        }
    }
}

package com.okulyonetim.optikokuyucu.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.okulyonetim.optikokuyucu.camera.CameraFrameAnalyzer
import com.okulyonetim.optikokuyucu.camera.CameraFrameStats
import com.okulyonetim.optikokuyucu.camera.LiveOmrReadResult
import com.okulyonetim.optikokuyucu.omr.bubble.OmrSensitivity
import com.okulyonetim.optikokuyucu.omr.diagnostics.OmrSelfTestResult
import com.okulyonetim.optikokuyucu.omr.fiducial.isBought
import com.okulyonetim.optikokuyucu.omr.geometry.ImagePoint
import com.okulyonetim.optikokuyucu.omr.geometry.ImageQuadrilateral
import com.okulyonetim.optikokuyucu.omr.template.OmrTemplate
import com.okulyonetim.optikokuyucu.omr.template.StandardOmrTemplate
import com.okulyonetim.optikokuyucu.omr.tracking.PageTrackingPhase
import com.okulyonetim.optikokuyucu.settings.CameraScanSettings
import com.okulyonetim.optikokuyucu.settings.CameraScanSettingsRepository
import com.okulyonetim.optikokuyucu.ui.theme.OptikOverlay
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import java.util.concurrent.Executors
import kotlin.math.max
import kotlinx.coroutines.delay

private const val ANALYSIS_WIDTH = 1920
private const val ANALYSIS_HEIGHT = 1080

@Composable
fun OmrCameraScreen(
    openCvReady: Boolean,
    selfTest: OmrSelfTestResult,
    template: OmrTemplate,
    onAcceptedRead: (LiveOmrReadResult) -> ScanFeedback = { ScanFeedback.SUCCESS },
    title: String = "Optik Tarama",
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    onOpenGallery: (() -> Unit)? = null,
    showRawReadCard: Boolean = true,
    onCameraSettingsChanged: (CameraScanSettings) -> Unit = {}
) {
    val context = LocalContext.current
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> cameraGranted = granted }

    LaunchedEffect(Unit) {
        if (!cameraGranted) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    if (cameraGranted) {
        CameraPreviewContent(
            openCvReady = openCvReady,
            selfTest = selfTest,
            template = template,
            onAcceptedRead = onAcceptedRead,
            title = title,
            subtitle = subtitle,
            onBack = onBack,
            onOpenGallery = onOpenGallery,
            showRawReadCard = showRawReadCard,
            onCameraSettingsChanged = onCameraSettingsChanged
        )
    } else {
        CameraPermissionContent(
            title = title,
            onBack = onBack,
            onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) }
        )
    }
}

@Composable
private fun CameraPermissionContent(
    title: String,
    onBack: (() -> Unit)?,
    onRequestPermission: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        ProductTopBar(
            title = title,
            onBack = onBack
        )
        ProductEmptyState(
            title = "Kamera izni gerekli",
            body = "Kağıtları okuyabilmek için kameraya erişim ver. Görüntüler telefonunda işlenir.",
            action = { ProductPrimaryButton("Kamera izni ver", onRequestPermission, icon = Icons.Rounded.PhotoCamera) }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CameraPreviewContent(
    openCvReady: Boolean,
    selfTest: OmrSelfTestResult,
    template: OmrTemplate,
    onAcceptedRead: (LiveOmrReadResult) -> ScanFeedback,
    title: String,
    subtitle: String?,
    onBack: (() -> Unit)?,
    onOpenGallery: (() -> Unit)?,
    showRawReadCard: Boolean,
    onCameraSettingsChanged: (CameraScanSettings) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = remember(context) {
        requireNotNull(context.findActivity() as? LifecycleOwner) {
            "Kamera için LifecycleOwner bulunamadı."
        }
    }
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val feedbackPlayer = remember(context) { ScanFeedbackPlayer(context.applicationContext) }
    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
            scaleType = PreviewView.ScaleType.FILL_CENTER
            // Reading a pile of papers takes minutes without a single touch.
            keepScreenOn = true
        }
    }
    val settingsRepository = remember(context) {
        CameraScanSettingsRepository(context.applicationContext)
    }
    val currentOnAcceptedRead by rememberUpdatedState(onAcceptedRead)
    val currentOnCameraSettingsChanged by rememberUpdatedState(onCameraSettingsChanged)

    var cameraSettings by remember { mutableStateOf(settingsRepository.load()) }
    var showOptions by remember { mutableStateOf(false) }
    var stats by remember { mutableStateOf(CameraFrameStats.Empty) }
    var liveRead by remember { mutableStateOf<LiveOmrReadResult?>(null) }
    var cameraMessage by remember { mutableStateOf("Kamera hazırlanıyor…") }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var torchEnabled by remember { mutableStateOf(false) }

    fun saveCameraSettings(next: CameraScanSettings) {
        settingsRepository.save(next)
        cameraSettings = next
        currentOnCameraSettingsChanged(next)
    }

    LaunchedEffect(Unit) {
        currentOnCameraSettingsChanged(cameraSettings)
    }

    LaunchedEffect(liveRead?.sequence) {
        val sequence = liveRead?.sequence ?: return@LaunchedEffect
        delay(3_000)
        if (liveRead?.sequence == sequence) liveRead = null
    }

    val analyzer = remember(openCvReady, template, cameraSettings.sensitivity) {
        CameraFrameAnalyzer(
            openCvReady = openCvReady,
            onStats = { newStats ->
                mainExecutor.execute {
                    stats = newStats
                    cameraMessage = when {
                        liveRead != null && !newStats.readArmed -> "Okuma tamamlandı"
                        newStats.trackingPhase == PageTrackingPhase.LOCKED -> "Kağıt okunuyor"
                        newStats.trackingPhase == PageTrackingPhase.TRACKING -> "Kağıt bulundu"
                        else -> "Kağıdı çerçeveye getir"
                    }
                }
            },
            onLiveRead = { result ->
                val feedback = currentOnAcceptedRead(result)
                mainExecutor.execute {
                    liveRead = result
                    cameraMessage = when (feedback) {
                        ScanFeedback.SUCCESS -> "Kağıt okundu"
                        ScanFeedback.NEEDS_REVIEW -> "Okundu, kontrol gerekiyor"
                        ScanFeedback.NOT_SAVED -> "Bu kağıt eklenmedi"
                    }
                    feedbackPlayer.play(feedback)
                }
            },
            template = template,
            sensitivity = cameraSettings.sensitivity
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            analysisExecutor.shutdown()
            feedbackPlayer.release()
        }
    }

    DisposableEffect(lifecycleOwner, previewView, analyzer) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            try {
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            // 960x540 gave a standard bubble only ~3-4 px of radius; 1080p roughly
                            // doubles that, which the ink-ring sampling needs for small/dense forms.
                            Size(ANALYSIS_WIDTH, ANALYSIS_HEIGHT),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .build()
                    .also { useCase -> useCase.setAnalyzer(analysisExecutor, analyzer) }

                cameraProvider.unbindAll()
                boundCamera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
                cameraMessage = "Kağıdı çerçeveye getir"
            } catch (error: Exception) {
                cameraMessage = "Kamera başlatılamadı: ${error.message ?: error.javaClass.simpleName}"
            }
        }
        cameraProviderFuture.addListener(listener, mainExecutor)

        onDispose {
            torchEnabled = false
            boundCamera = null
            if (cameraProviderFuture.isDone) {
                runCatching { cameraProviderFuture.get().unbindAll() }
            }
        }
    }

    val printedForm = remember(template) { template.isBought }
    val scanStateText = when {
        liveRead != null && !stats.readArmed -> "Sıradaki kağıdı göster"
        stats.trackingPhase == PageTrackingPhase.LOCKED && stats.registrationUnreliable ->
            "Form eşleşmiyor. Kağıdı düzelt, doğru sınavda olduğunu kontrol et."
        stats.trackingPhase == PageTrackingPhase.LOCKED && stats.unstableItems.isNotEmpty() ->
            "Okunamayan işaret: ${stats.unstableItems.take(5).joinToString(", ")}. Biraz yaklaş."
        stats.trackingPhase == PageTrackingPhase.LOCKED -> "Telefonu sabit tut"
        stats.trackingPhase == PageTrackingPhase.TRACKING -> "Telefonu sabit tut"
        printedForm -> "Kağıdın tamamı kenarlarıyla görünsün"
        else -> "Dört köşedeki işaret de görünsün"
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(modifier = Modifier.fillMaxSize(), factory = { previewView })

        OmrGuideOverlay(
            modifier = Modifier.fillMaxSize(),
            templateAspect = template.space.aspectRatio.toFloat(),
            detectedPage = stats.pageQuadrilateral,
            sourceWidth = stats.width,
            sourceHeight = stats.height,
            rotationDegrees = stats.rotationDegrees,
            phase = stats.trackingPhase,
            confidence = stats.pageConfidence
        )

        CameraProductHeader(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = OptikSpacing.md, vertical = OptikSpacing.sm),
            title = title,
            subtitle = subtitle,
            openCvReady = openCvReady,
            selfTest = selfTest,
            torchEnabled = torchEnabled,
            torchAvailable = boundCamera?.cameraInfo?.hasFlashUnit() == true,
            onBack = onBack,
            onOpenGallery = onOpenGallery,
            onOpenOptions = { showOptions = true },
            onToggleTorch = {
                val camera = boundCamera ?: return@CameraProductHeader
                if (!camera.cameraInfo.hasFlashUnit()) return@CameraProductHeader
                val next = !torchEnabled
                camera.cameraControl.enableTorch(next)
                torchEnabled = next
            }
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(OptikSpacing.md),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
        ) {
            if (showRawReadCard) {
                liveRead?.let { result -> LiveReadResultCard(result = result) }
            }
            CameraStatusPanel(
                message = cameraMessage,
                stateText = scanStateText,
                stats = stats
            )
        }
    }

    if (showOptions) {
        ProductActionSheet(title = "Okuma ayarları", onDismiss = { showOptions = false }) {
            CameraOptionsSheet(
                settings = cameraSettings,
                onSensitivityChanged = { sensitivity ->
                    saveCameraSettings(cameraSettings.copy(sensitivity = sensitivity))
                },
                onShowStudentSummaryChanged = { enabled ->
                    saveCameraSettings(cameraSettings.copy(showStudentSummary = enabled))
                }
            )
        }
    }
}

@Composable
private fun CameraOptionsSheet(
    settings: CameraScanSettings,
    onSensitivityChanged: (OmrSensitivity) -> Unit,
    onShowStudentSummaryChanged: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = OptikSpacing.xl, vertical = OptikSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
    ) {
        Text("İşaret hassasiyeti", style = MaterialTheme.typography.titleSmall)
        ProductSegmentedChoice(
            options = listOf(OmrSensitivity.LOW to "Düşük", OmrSensitivity.NORMAL to "Normal", OmrSensitivity.HIGH to "Yüksek"),
            selected = settings.sensitivity,
            onSelect = onSensitivityChanged
        )
        Text(
            "Kurşun kalem soluksa Yüksek, baskı çok koyuysa Düşük seç.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(settings.showStudentSummary, role = Role.Switch, onValueChange = onShowStudentSummaryChanged)
                .padding(vertical = OptikSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Öğrenci sonucunu göster", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Her kağıttan sonra adı ve neti kısa süre görünür.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = settings.showStudentSummary, onCheckedChange = null)
        }
    }
}

@Composable
private fun CameraPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    ProductPanel(
        modifier = modifier.fillMaxWidth(),
        color = OptikOverlay.panel,
        contentColor = OptikOverlay.panelContent,
        content = content
    )
}

@Composable
private fun CameraProductHeader(
    modifier: Modifier,
    title: String,
    subtitle: String?,
    openCvReady: Boolean,
    selfTest: OmrSelfTestResult,
    torchEnabled: Boolean,
    torchAvailable: Boolean,
    onBack: (() -> Unit)?,
    onOpenGallery: (() -> Unit)?,
    onOpenOptions: () -> Unit,
    onToggleTorch: () -> Unit
) {
    CameraPanel(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(OptikSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) ProductBarAction(Icons.AutoMirrored.Rounded.ArrowBack, "Geri", onClick = onBack)
            Column(modifier = Modifier.weight(1f).padding(start = if (onBack == null) OptikSpacing.md else OptikSpacing.xs)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = OptikOverlay.panelMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (torchAvailable) {
                ProductBarAction(
                    if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                    if (torchEnabled) "Işığı kapat" else "Işığı aç",
                    onClick = onToggleTorch
                )
            }
            if (onOpenGallery != null) ProductBarAction(Icons.Rounded.PhotoLibrary, "Galeriden oku", onClick = onOpenGallery)
            ProductBarAction(Icons.Rounded.Tune, "Okuma ayarları", onClick = onOpenOptions)
        }
        if (!openCvReady || !selfTest.passed) {
            Text(
                if (!openCvReady) "Okuma motoru başlatılamadı. Uygulamayı kapatıp yeniden aç." else "Okuma motoru kendi testinden geçemedi.",
                modifier = Modifier.padding(start = OptikSpacing.lg, end = OptikSpacing.lg, bottom = OptikSpacing.md),
                style = MaterialTheme.typography.bodySmall,
                color = OptikOverlay.trackingAccent
            )
        }
    }
}

/** Alt şerit: ne yapılacağı, kağıdın kaç köşesinin görüldüğü ve bu oturumda okunan kağıt sayısı. */
@Composable
private fun CameraStatusPanel(message: String, stateText: String, stats: CameraFrameStats) {
    CameraPanel {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = OptikSpacing.lg, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(OptikSpacing.lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)) {
                Text(message, style = MaterialTheme.typography.titleSmall)
                Text(
                    stateText,
                    style = MaterialTheme.typography.bodySmall,
                    color = OptikOverlay.panelMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            PageCorners(stats.markerCount, stats.trackingPhase)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stats.liveReadCount.toString(), style = numeralStyle(OptikTextSize.heading))
                Text("okundu", style = MaterialTheme.typography.labelSmall, color = OptikOverlay.panelMuted)
            }
        }
    }
}

/** Kağıdın dört köşe işareti; görülen köşenin baloncuğu dolar. */
@Composable
private fun PageCorners(found: Int, phase: PageTrackingPhase) {
    val color = if (phase == PageTrackingPhase.LOCKED) OptikOverlay.locked else OptikOverlay.tracking
    Canvas(
        Modifier.size(width = 26.dp, height = 34.dp).clearAndSetSemantics { contentDescription = "Dört köşeden $found tanesi görülüyor" }
    ) {
        val radius = 5.dp.toPx()
        val line = 1.5.dp.toPx()
        listOf(
            Offset(radius, radius),
            Offset(size.width - radius, radius),
            Offset(radius, size.height - radius),
            Offset(size.width - radius, size.height - radius)
        ).forEachIndexed { index, center ->
            if (index < found) drawCircle(color, radius, center)
            else drawCircle(OptikOverlay.panelMuted, radius - line / 2f, center, style = Stroke(line))
        }
    }
}

@Composable
private fun LiveReadResultCard(result: LiveOmrReadResult) {
    val bubbles = result.bubbleResult
    val student = result.markGridResult.grids.firstOrNull { it.gridId == "studentNumber" }?.value
    val booklet = result.markGridResult.grids.firstOrNull { it.gridId == "booklet" }?.value
    CameraPanel {
        Column(
            modifier = Modifier.padding(horizontal = OptikSpacing.lg, vertical = OptikSpacing.md),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)
        ) {
            Text("Form okundu", style = MaterialTheme.typography.titleSmall, color = OptikOverlay.locked)
            Text(
                "Numara ${student ?: "–"}, kitapçık ${booklet ?: "–"}, ${bubbles.markedCount} işaretli, ${bubbles.blankCount} boş",
                style = MaterialTheme.typography.bodySmall,
                color = OptikOverlay.panelMuted
            )
            if (bubbles.doubleMarkCount > 0 || bubbles.suspiciousCount > 0) {
                Text(
                    "${bubbles.doubleMarkCount} çift işaret, ${bubbles.suspiciousCount} şüpheli işaret",
                    style = MaterialTheme.typography.bodySmall,
                    color = OptikOverlay.trackingAccent
                )
            }
        }
    }
}

@Composable
private fun OmrGuideOverlay(
    modifier: Modifier = Modifier,
    templateAspect: Float = StandardOmrTemplate.DEFAULT.space.aspectRatio.toFloat(),
    detectedPage: ImageQuadrilateral? = null,
    sourceWidth: Int = 0,
    sourceHeight: Int = 0,
    rotationDegrees: Int = 0,
    phase: PageTrackingPhase = PageTrackingPhase.SEARCHING,
    confidence: Double = 0.0
) {
    Canvas(modifier = modifier) {
        val accent = when (phase) {
            PageTrackingPhase.LOCKED -> OptikOverlay.locked
            PageTrackingPhase.TRACKING -> OptikOverlay.tracking
            else -> Color.White.copy(alpha = if (confidence > 0.0) 0.95f else 0.70f)
        }

        if (detectedPage != null && sourceWidth > 0 && sourceHeight > 0) {
            val rotation = ((rotationDegrees % 360) + 360) % 360
            val rotatedWidth = if (rotation == 90 || rotation == 270) sourceHeight.toFloat() else sourceWidth.toFloat()
            val rotatedHeight = if (rotation == 90 || rotation == 270) sourceWidth.toFloat() else sourceHeight.toFloat()
            val scale = max(size.width / rotatedWidth, size.height / rotatedHeight)
            val offsetX = (size.width - rotatedWidth * scale) / 2f
            val offsetY = (size.height - rotatedHeight * scale) / 2f

            fun mapPoint(point: ImagePoint): Offset {
                val x: Float
                val y: Float
                when (rotation) {
                    90 -> {
                        x = (sourceHeight - point.y).toFloat()
                        y = point.x.toFloat()
                    }
                    180 -> {
                        x = (sourceWidth - point.x).toFloat()
                        y = (sourceHeight - point.y).toFloat()
                    }
                    270 -> {
                        x = point.y.toFloat()
                        y = (sourceWidth - point.x).toFloat()
                    }
                    else -> {
                        x = point.x.toFloat()
                        y = point.y.toFloat()
                    }
                }
                return Offset(offsetX + x * scale, offsetY + y * scale)
            }

            val points = listOf(
                mapPoint(detectedPage.topLeft),
                mapPoint(detectedPage.topRight),
                mapPoint(detectedPage.bottomRight),
                mapPoint(detectedPage.bottomLeft)
            )
            val path = Path().apply {
                moveTo(points[0].x, points[0].y)
                lineTo(points[1].x, points[1].y)
                lineTo(points[2].x, points[2].y)
                lineTo(points[3].x, points[3].y)
                close()
            }
            drawPath(path, color = Color.Black.copy(alpha = 0.24f), style = Stroke(width = 9f))
            drawPath(path, color = accent, style = Stroke(width = 5f))
            points.forEach { point ->
                drawCircle(color = Color.Black.copy(alpha = 0.45f), radius = 10f, center = point)
                drawCircle(color = accent, radius = 6f, center = point)
            }
        } else {
            val maxWidth = size.width * 0.84f
            val maxHeight = size.height * 0.66f
            val width: Float
            val height: Float
            if (maxWidth / maxHeight > templateAspect) {
                height = maxHeight
                width = height * templateAspect
            } else {
                width = maxWidth
                height = width / templateAspect
            }
            val left = (size.width - width) / 2f
            val top = (size.height - height) / 2f

            // Kağıdın köşelerinin geleceği yerler, uygulama simgesindeki köşe ayraçları gibi.
            val arm = width * 0.14f
            val bend = 14.dp.toPx()
            val right = left + width
            val bottom = top + height
            fun corner(x: Float, y: Float, dx: Float, dy: Float) = Path().apply {
                moveTo(x, y + dy * arm)
                lineTo(x, y + dy * bend)
                quadraticTo(x, y, x + dx * bend, y)
                lineTo(x + dx * arm, y)
            }
            listOf(
                corner(left, top, 1f, 1f),
                corner(right, top, -1f, 1f),
                corner(left, bottom, 1f, -1f),
                corner(right, bottom, -1f, -1f)
            ).forEach { path ->
                drawPath(path, Color.Black.copy(alpha = 0.28f), style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
                drawPath(path, Color.White.copy(alpha = 0.92f), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

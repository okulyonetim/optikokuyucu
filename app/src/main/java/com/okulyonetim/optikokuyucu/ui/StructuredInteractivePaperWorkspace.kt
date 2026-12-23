package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.omr.designer.DesignerAlignmentGuideMatch
import com.okulyonetim.optikokuyucu.omr.designer.DesignerComponentGeometry
import com.okulyonetim.optikokuyucu.omr.designer.DesignerConflicts
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocumentEditor
import com.okulyonetim.optikokuyucu.omr.designer.DesignerEditSafety
import com.okulyonetim.optikokuyucu.omr.designer.DesignerEditorLayout
import com.okulyonetim.optikokuyucu.omr.designer.DesignerItemKind
import com.okulyonetim.optikokuyucu.omr.designer.DesignerItemRef
import com.okulyonetim.optikokuyucu.omr.designer.DesignerItems
import com.okulyonetim.optikokuyucu.omr.designer.DesignerMobilePrecision
import com.okulyonetim.optikokuyucu.omr.designer.DesignerMobileViewport
import com.okulyonetim.optikokuyucu.omr.designer.DesignerPageGeometry
import com.okulyonetim.optikokuyucu.omr.designer.DesignerPageOrientation
import com.okulyonetim.optikokuyucu.omr.designer.DesignerPrecisionFrame
import com.okulyonetim.optikokuyucu.omr.designer.DesignerResizeHandleGeometry
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTemplateCompiler
import com.okulyonetim.optikokuyucu.omr.designer.DesignerVisualGeometry
import com.okulyonetim.optikokuyucu.omr.designer.DesignerVisualTransform
import com.okulyonetim.optikokuyucu.omr.designer.NumericGridComponent
import com.okulyonetim.optikokuyucu.omr.designer.QuestionGroupComponent
import com.okulyonetim.optikokuyucu.omr.designer.SingleChoiceComponent
import com.okulyonetim.optikokuyucu.omr.template.TemplatePoint
import com.okulyonetim.optikokuyucu.omr.template.TemplateRect
import com.okulyonetim.optikokuyucu.ui.theme.OptikOverlay
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikTheme
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun InteractivePaperWorkspace(
    document: DesignerDocument,
    selection: List<DesignerItemRef>,
    onSelectionChange: (List<DesignerItemRef>) -> Unit,
    multiSelect: Boolean,
    onMultiSelectChange: (Boolean) -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onDocumentChange: (DesignerDocument) -> Unit,
    onDirectDragActiveChange: (Boolean) -> Unit = {}
) {
    val feedback = LocalAppFeedback.current
    val dimensions = DesignerPageGeometry.dimensions(document.formSpec.paperSize)
    val physicalWidthMm = dimensions?.let {
        if (document.formSpec.orientation == DesignerPageOrientation.PORTRAIT) it.widthMm else it.heightMm
    }
    val physical = dimensions?.let {
        val w = if (document.formSpec.orientation == DesignerPageOrientation.PORTRAIT) it.widthMm else it.heightMm
        val h = if (document.formSpec.orientation == DesignerPageOrientation.PORTRAIT) it.heightMm else it.widthMm
        "${formatWorkspaceMillimetres(w)} × ${formatWorkspaceMillimetres(h)} mm"
    } ?: "Özel ölçü"
    val editorDisplayWidthScale = DesignerPageGeometry.editorDisplayWidthScale(
        document.formSpec.paperSize,
        document.formSpec.orientation
    )
    val safe = remember(document.space) { DesignerPageGeometry.safeArea(document.space) }
    val compileResult = remember(document) { runCatching { DesignerTemplateCompiler.compile(document) } }
    val compiled = compileResult.getOrNull()
    val compileIssue = compileResult.exceptionOrNull()
    val conflicts = remember(document, compiled) { DesignerConflicts.find(document, compiled) }
    val rows = remember(compiled) { compiled?.bubbleRows?.associateBy { it.id }.orEmpty() }
    val images = rememberDesignerImageBitmaps(document.visualElements)
    val currentDocument by rememberUpdatedState(document)
    val currentSelection by rememberUpdatedState(selection)
    val currentMultiSelect by rememberUpdatedState(multiSelect)
    val currentOnSelectionChange by rememberUpdatedState(onSelectionChange)
    val currentOnDocumentChange by rememberUpdatedState(onDocumentChange)
    val currentOnDirectDragActiveChange by rememberUpdatedState(onDirectDragActiveChange)
    val selectionColor = MaterialTheme.colorScheme.tertiary
    val safeFill = MaterialTheme.colorScheme.primary.copy(alpha = 0.035f)
    val safeStroke = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    val exclusionFill = MaterialTheme.colorScheme.error.copy(alpha = 0.06f)
    val exclusionStroke = MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
    val guideColor = MaterialTheme.colorScheme.secondary
    // The paper is white in both themes, so the highlight must not follow the dark theme.
    val conflictColor = OptikOverlay.wrong
    val density = LocalDensity.current

    var displayMode by remember(document.id) { mutableStateOf(StructuredPaperDisplayMode.EDIT) }
    var zoom by remember(document.id, document.formSpec.paperSize, document.formSpec.orientation) {
        mutableStateOf(DesignerMobileViewport.FIT_ZOOM.toFloat())
    }
    var pan by remember(document.id, document.formSpec.paperSize, document.formSpec.orientation) { mutableStateOf(Offset.Zero) }
    var panMode by remember(document.id, document.formSpec.paperSize, document.formSpec.orientation) { mutableStateOf(false) }
    var viewportSize by remember(document.id, document.formSpec.paperSize, document.formSpec.orientation) { mutableStateOf(IntSize.Zero) }
    var activeGuides by remember(document.id, document.formSpec.paperSize, document.formSpec.orientation) {
        mutableStateOf(DesignerAlignmentGuideMatch())
    }
    val currentZoom by rememberUpdatedState(zoom)
    val currentPan by rememberUpdatedState(pan)
    val editorChromeVisible = displayMode.editorChromeVisible
    val directEditingEnabled = displayMode.directEditingEnabled
    val navigationEnabled = displayMode.viewportNavigationAlwaysEnabled || panMode
    val omrColor = if (displayMode.usesPrintInk) Color.Black else OptikOverlay.formInk

    LaunchedEffect(document.id, document.version, compileIssue?.message) {
        if (compileIssue != null) {
            feedback.warning(
                "Formdaki bir öğe sayfa sınırını aşıyor. Uygulama kapanmadı; öğeyi küçültün veya sayfanın içine taşıyın."
            )
        }
    }

    DisposableEffect(document.id) {
        onDispose { currentOnDirectDragActiveChange(false) }
    }

    fun switchMode(mode: StructuredPaperDisplayMode) {
        if (displayMode == mode) return
        currentOnDirectDragActiveChange(false)
        displayMode = mode
        panMode = false
        activeGuides = DesignerAlignmentGuideMatch()
        if (mode == StructuredPaperDisplayMode.PREVIEW) currentOnSelectionChange(emptyList())
    }

    fun clampPanFor(newZoom: Float, proposed: Offset): Offset {
        val clamped = DesignerMobileViewport.clampPan(
            viewportSize.width.toDouble(),
            viewportSize.height.toDouble(),
            newZoom.toDouble(),
            proposed.x.toDouble(),
            proposed.y.toDouble()
        )
        return Offset(clamped.x.toFloat(), clamped.y.toFloat())
    }

    fun setZoom(newValue: Double) {
        val value = DesignerMobileViewport.clampZoom(newValue).toFloat()
        zoom = value
        pan = clampPanFor(value, pan)
    }

    val transformableState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextZoom = DesignerMobileViewport.clampZoom(zoom.toDouble() * zoomChange.toDouble()).toFloat()
        zoom = nextZoom
        pan = clampPanFor(nextZoom, pan + panChange)
    }

    fun toCanonical(offset: Offset, width: Int, height: Int): TemplatePoint {
        val z = currentZoom.coerceAtLeast(0.001f)
        val centerX = width / 2.0
        val centerY = height / 2.0
        val baseX = centerX + (offset.x - centerX - currentPan.x) / z
        val baseY = centerY + (offset.y - centerY - currentPan.y) / z
        return TemplatePoint(
            baseX / width.toDouble() * currentDocument.space.width,
            baseY / height.toDouble() * currentDocument.space.height
        )
    }

    fun hitTest(point: TemplatePoint): DesignerItemRef? =
        DesignerVisualGeometry.hitTest(currentDocument, point)?.let(DesignerItemRef::visual)
            ?: DesignerComponentGeometry.hitTest(currentDocument, point)?.let(DesignerItemRef::component)

    fun insideSafe(candidate: DesignerDocument, items: List<DesignerItemRef>): Boolean =
        items.all { item ->
            val bounds = DesignerItems.placementBounds(candidate, item) ?: return false
            DesignerEditSafety.isPlacementSafe(candidate, bounds)
        } && (items.none { it.kind == DesignerItemKind.COMPONENT } ||
            runCatching { DesignerTemplateCompiler.compile(candidate) }.isSuccess)

    fun stationaryBounds(candidate: DesignerDocument, moving: DesignerItemRef): List<TemplateRect> =
        DesignerItems.all(candidate).filter { it != moving }.mapNotNull { DesignerItems.bounds(candidate, it) }

    val viewportWidthDp = with(density) { viewportSize.width.toDp().value.toDouble() }
    val hundredZoom = if (physicalWidthMm != null && viewportWidthDp > 0.0) {
        DesignerMobileViewport.oneHundredPercentZoom(viewportWidthDp, physicalWidthMm)
    } else null
    val zoomPercent = hundredZoom?.let { (zoom / it * 100.0).roundToInt() } ?: (zoom * 100f).roundToInt()

    ProductCompactCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        "${document.formSpec.paperSize.displayName} · $physical",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text(
                        if (displayMode == StructuredPaperDisplayMode.EDIT) {
                            "Kareler 2,5 mm · hareket 1 mm adımlarla"
                        } else {
                            "Baskı önizlemesi · düzenleme işaretleri gizli"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ProductStatusBadge(document.formSpec.orientation.displayName.uppercase(), ProductBadgeTone.NEUTRAL)
            }

            if (compileIssue != null) {
                Text(
                    "⚠ Sayfa dışına taşan bir OMR alanı var. Konumunu veya boyutunu düzeltin.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProductFilterPill(
                    label = "Düzenle",
                    selected = displayMode == StructuredPaperDisplayMode.EDIT,
                    onClick = { switchMode(StructuredPaperDisplayMode.EDIT) }
                )
                ProductFilterPill(
                    label = "Önizle",
                    selected = displayMode == StructuredPaperDisplayMode.PREVIEW,
                    onClick = { switchMode(StructuredPaperDisplayMode.PREVIEW) }
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { setZoom(zoom / 1.25) }) { Text("−") }
                Text("$zoomPercent%", style = MaterialTheme.typography.labelMedium)
                TextButton(onClick = { setZoom(zoom * 1.25) }) { Text("+") }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProductFilterPill(
                    label = "Sığdır",
                    selected = false,
                    onClick = {
                        zoom = DesignerMobileViewport.FIT_ZOOM.toFloat()
                        pan = Offset.Zero
                    }
                )
                if (hundredZoom != null) {
                    ProductFilterPill(
                        label = "100%",
                        selected = false,
                        onClick = {
                            hundredZoom.let(::setZoom)
                            pan = clampPanFor(zoom, Offset.Zero)
                        }
                    )
                }
                if (displayMode == StructuredPaperDisplayMode.EDIT) {
                    ProductFilterPill(
                        label = if (panMode) "Gezdir ✓" else "Gezdir",
                        selected = panMode,
                        onClick = {
                            panMode = !panMode
                            activeGuides = DesignerAlignmentGuideMatch()
                            currentOnDirectDragActiveChange(false)
                        }
                    )
                }
            }

            if (editorChromeVisible) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ProductFilterPill(
                        label = if (multiSelect) "Çoklu Seç ✓" else "Çoklu Seç",
                        selected = multiSelect,
                        onClick = { onMultiSelectChange(!multiSelect) }
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onUndo, enabled = canUndo) { Text("↶ Geri Al") }
                    TextButton(onClick = onRedo, enabled = canRedo) { Text("↷ Yinele") }
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .fillMaxWidth(editorDisplayWidthScale.toFloat())
                    .aspectRatio(document.space.aspectRatio.toFloat())
                    .clip(OptikShape.xs)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .onSizeChanged { viewportSize = it; pan = clampPanFor(zoom, pan) }
                    .transformable(state = transformableState, enabled = navigationEnabled)
                    .pointerInput(document.id, panMode, displayMode) {
                        if (directEditingEnabled && !panMode) {
                            detectTapGestures { offset ->
                                if (size.width > 0 && size.height > 0) {
                                    val hit = hitTest(toCanonical(offset, size.width, size.height))
                                    currentOnSelectionChange(
                                        when {
                                            !currentMultiSelect -> listOfNotNull(hit)
                                            hit == null -> currentSelection
                                            hit in currentSelection -> currentSelection - hit
                                            else -> currentSelection + hit
                                        }
                                    )
                                }
                            }
                        }
                    }
                    .pointerInput(document.id, panMode, displayMode) {
                        if (directEditingEnabled && !panMode) {
                            var target: DesignerItemRef? = null
                            var group = emptyList<DesignerItemRef>()
                            var resizeVisual = false
                            var panningCanvas = false
                            var baseline: DesignerDocument? = null
                            var totalX = 0.0
                            var totalY = 0.0

                            fun finishDirectDrag() {
                                currentOnDirectDragActiveChange(false)
                                target = null
                                group = emptyList()
                                baseline = null
                                resizeVisual = false
                                panningCanvas = false
                                activeGuides = DesignerAlignmentGuideMatch()
                            }

                            detectDragGestures(
                                onDragStart = { offset ->
                                    if (size.width <= 0 || size.height <= 0) return@detectDragGestures
                                    val point = toCanonical(offset, size.width, size.height)
                                    val selectedVisual = currentSelection.singleOrNull()
                                        ?.takeIf { it.kind == DesignerItemKind.VISUAL }
                                        ?.let { selected -> currentDocument.visualElements.firstOrNull { it.id == selected.id } }
                                    resizeVisual = selectedVisual?.let { DesignerResizeHandleGeometry.hitTest(it, point) } == true
                                    target = if (resizeVisual && selectedVisual != null) {
                                        DesignerItemRef.visual(selectedVisual.id)
                                    } else {
                                        hitTest(point)
                                    }
                                    panningCanvas = target == null && currentZoom > DesignerMobileViewport.FIT_ZOOM.toFloat() + 0.001f
                                    baseline = if (target != null) currentDocument else null
                                    totalX = 0.0
                                    totalY = 0.0
                                    activeGuides = DesignerAlignmentGuideMatch()
                                    target?.let { hit ->
                                        // Dragging one of several selected items moves all of them.
                                        group = when {
                                            hit in currentSelection -> currentSelection
                                            currentMultiSelect -> currentSelection + hit
                                            else -> listOf(hit)
                                        }
                                        currentOnSelectionChange(group)
                                    }
                                    currentOnDirectDragActiveChange(target != null || panningCanvas)
                                },
                                onDragEnd = ::finishDirectDrag,
                                onDragCancel = ::finishDirectDrag
                            ) { change, dragAmount ->
                                if (panningCanvas) {
                                    change.consume()
                                    pan = clampPanFor(currentZoom, pan + dragAmount)
                                    return@detectDragGestures
                                }

                                val selected = target ?: return@detectDragGestures
                                val base = baseline ?: return@detectDragGestures
                                change.consume()
                                val z = currentZoom.coerceAtLeast(0.001f)
                                totalX += dragAmount.x / size.width.toDouble() * base.space.width / z
                                totalY += dragAmount.y / size.height.toDouble() * base.space.height / z
                                val snap = DesignerEditorLayout.canonicalForMillimeters(base, DesignerEditorLayout.DRAG_SNAP_MM)
                                val rawCandidate = when {
                                    resizeVisual -> DesignerVisualTransform.resize(
                                        base,
                                        selected.id,
                                        totalX,
                                        totalY,
                                        snapStep = snap,
                                        minSize = snap * 6.0
                                    )
                                    group.size > 1 -> DesignerItems.translate(
                                        base,
                                        group,
                                        DesignerDocumentEditor.snap(totalX, snap),
                                        DesignerDocumentEditor.snap(totalY, snap)
                                    )
                                    selected.kind == DesignerItemKind.COMPONENT ->
                                        DesignerDocumentEditor.moveComponent(base, selected.id, totalX, totalY, snap)
                                    else -> DesignerDocumentEditor.moveVisualElement(base, selected.id, totalX, totalY, snap)
                                }
                                if (!insideSafe(rawCandidate, group)) return@detectDragGestures
                                if (group.size > 1) {
                                    currentOnDocumentChange(rawCandidate)
                                    return@detectDragGestures
                                }
                                if (resizeVisual) {
                                    activeGuides = DesignerAlignmentGuideMatch()
                                    currentOnDocumentChange(rawCandidate)
                                    return@detectDragGestures
                                }
                                val moving = DesignerItems.bounds(rawCandidate, selected) ?: return@detectDragGestures
                                val guideMatch = DesignerMobilePrecision.resolveAlignmentGuides(
                                    moving = moving,
                                    stationary = stationaryBounds(rawCandidate, selected),
                                    safeArea = DesignerPageGeometry.safeArea(rawCandidate.space),
                                    tolerance = DesignerEditorLayout.canonicalForMillimeters(
                                        base,
                                        DesignerMobilePrecision.ALIGNMENT_GUIDE_MM
                                    )
                                )
                                val aligned = DesignerItems.translate(
                                    rawCandidate, group, guideMatch.deltaX, guideMatch.deltaY
                                )
                                if (insideSafe(aligned, group)) {
                                    activeGuides = guideMatch
                                    currentOnDocumentChange(aligned)
                                } else {
                                    activeGuides = DesignerAlignmentGuideMatch()
                                    currentOnDocumentChange(rawCandidate)
                                }
                            }
                        }
                    }
            ) {
                Box(
                    modifier = Modifier.fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = pan.x
                            translationY = pan.y
                        }
                        .background(Color.White)
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val sx = size.width / document.space.width.toFloat()
                        val sy = size.height / document.space.height.toFloat()
                        if (editorChromeVisible) {
                            val minorStep = DesignerEditorLayout.canonicalForMillimeters(document, DesignerEditorLayout.GRID_MINOR_MM)
                            val majorStep = DesignerEditorLayout.canonicalForMillimeters(document, DesignerEditorLayout.GRID_MAJOR_MM)
                            val minorColor = OptikOverlay.paperGridMinor
                            val majorColor = OptikOverlay.paperGridMajor
                            var gx = minorStep
                            while (gx < document.space.width) {
                                val major = abs((gx / majorStep) - (gx / majorStep).roundToInt()) < 0.02
                                drawLine(
                                    if (major) majorColor else minorColor,
                                    Offset(gx.toFloat() * sx, 0f),
                                    Offset(gx.toFloat() * sx, size.height),
                                    if (major) 1.05f else 0.55f
                                )
                                gx += minorStep
                            }
                            var gy = minorStep
                            while (gy < document.space.height) {
                                val major = abs((gy / majorStep) - (gy / majorStep).roundToInt()) < 0.02
                                drawLine(
                                    if (major) majorColor else minorColor,
                                    Offset(0f, gy.toFloat() * sy),
                                    Offset(size.width, gy.toFloat() * sy),
                                    if (major) 1.05f else 0.55f
                                )
                                gy += minorStep
                            }
                            drawRect(
                                safeFill,
                                Offset(safe.left.toFloat() * sx, safe.top.toFloat() * sy),
                                Size(safe.width.toFloat() * sx, safe.height.toFloat() * sy)
                            )
                            drawRect(
                                safeStroke,
                                Offset(safe.left.toFloat() * sx, safe.top.toFloat() * sy),
                                Size(safe.width.toFloat() * sx, safe.height.toFloat() * sy),
                                style = Stroke(1.1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f)))
                            )
                            DesignerEditSafety.fiducialExclusionAreas(document).forEach { exclusion ->
                                val topLeft = Offset(exclusion.left.toFloat() * sx, exclusion.top.toFloat() * sy)
                                val areaSize = Size(exclusion.width.toFloat() * sx, exclusion.height.toFloat() * sy)
                                drawRect(exclusionFill, topLeft, areaSize)
                                drawRect(
                                    exclusionStroke,
                                    topLeft,
                                    areaSize,
                                    style = Stroke(1.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f)))
                                )
                            }
                        }
                        drawDesignerVisualElements(document.visualElements, images, sx, sy)
                        if (compiled != null) {
                            document.components.filterIsInstance<QuestionGroupComponent>().forEach {
                                drawAnswerGroup(it, rows, document.formSpec.answerAppearance, sx, sy, omrColor)
                            }
                            document.components.filterIsInstance<NumericGridComponent>().forEach { component ->
                                compiled.markGrids.firstOrNull { it.id == component.id }
                                    ?.let { drawNumberGrid(component, it, sx, sy, omrColor) }
                            }
                            document.components.filterIsInstance<SingleChoiceComponent>().forEach { component ->
                                compiled.markGrids.firstOrNull { it.id == component.id }
                                    ?.let { drawSingleChoice(component, it, sx, sy, omrColor) }
                            }
                        }
                        drawComponentDecorations(document, sx, sy)
                        document.fiducials.forEach { marker ->
                            drawRect(
                                Color.Black,
                                Offset(marker.bounds.left.toFloat() * sx, marker.bounds.top.toFloat() * sy),
                                Size(marker.bounds.width.toFloat() * sx, marker.bounds.height.toFloat() * sy)
                            )
                        }
                        if (editorChromeVisible) {
                            conflicts.flatMap { it.areas }.distinct().forEach {
                                val topLeft = Offset(it.left.toFloat() * sx, it.top.toFloat() * sy)
                                val areaSize = Size(it.width.toFloat() * sx, it.height.toFloat() * sy)
                                drawRect(conflictColor.copy(alpha = 0.10f), topLeft, areaSize)
                                drawRect(conflictColor, topLeft, areaSize, style = Stroke(3.5f))
                            }
                            conflicts.mapNotNull { it.overlap }.forEach {
                                drawRect(
                                    conflictColor.copy(alpha = 0.55f),
                                    Offset(it.left.toFloat() * sx, it.top.toFloat() * sy),
                                    Size(it.width.toFloat() * sx, it.height.toFloat() * sy)
                                )
                            }
                            selection.mapNotNull { DesignerItems.bounds(document, it) }.forEach {
                                drawRect(
                                    selectionColor,
                                    Offset(it.left.toFloat() * sx, it.top.toFloat() * sy),
                                    Size(it.width.toFloat() * sx, it.height.toFloat() * sy),
                                    style = Stroke(2.3f)
                                )
                            }
                            selection.singleOrNull()?.takeIf { it.kind == DesignerItemKind.VISUAL }
                                ?.let { selected -> document.visualElements.firstOrNull { it.id == selected.id } }
                                ?.let(DesignerResizeHandleGeometry::handlePoint)
                                ?.let { handle ->
                                    val center = Offset(handle.x.toFloat() * sx, handle.y.toFloat() * sy)
                                    drawCircle(Color.White, 8f, center)
                                    drawCircle(selectionColor, 5.5f, center)
                                }
                            activeGuides.verticalGuideX?.let { x ->
                                drawLine(
                                    guideColor,
                                    Offset(x.toFloat() * sx, safe.top.toFloat() * sy),
                                    Offset(x.toFloat() * sx, safe.bottom.toFloat() * sy),
                                    1.5f
                                )
                            }
                            activeGuides.horizontalGuideY?.let { y ->
                                drawLine(
                                    guideColor,
                                    Offset(safe.left.toFloat() * sx, y.toFloat() * sy),
                                    Offset(safe.right.toFloat() * sx, y.toFloat() * sy),
                                    1.5f
                                )
                            }
                            drawRect(OptikOverlay.paperFrame, style = Stroke(1.1f))
                        }
                    }
                }
            }

            if (editorChromeVisible) conflicts.take(MAX_SHOWN_CONFLICTS).forEach { conflict ->
                Text(
                    "! ${conflict.message}",
                    color = if (conflict.blocking) MaterialTheme.colorScheme.error else OptikTheme.status.warning.content,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Text(
                when {
                    displayMode == StructuredPaperDisplayMode.PREVIEW ->
                        "Önizleme: baskı görünümü. Yakınlaştırıp sayfayı gezdirebilirsiniz."
                    panMode ->
                        "Gezdir: tek parmakla kaydırın, iki parmakla yakınlaştırın."
                    multiSelect ->
                        "Çoklu seçim: öğelere dokunarak seçin veya bırakın; birini sürükleyince seçilenlerin hepsi taşınır."
                    else ->
                        "Düzenle: öğeyi sürükleyin; boş tuvalden sürükleyerek yakın görünümde sayfayı gezdirin."
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun PrecisionGeometryCard(
    document: DesignerDocument,
    selection: DesignerItemRef,
    onDocumentChange: (DesignerDocument) -> Unit
) {
    val component = selection.takeIf { it.kind == DesignerItemKind.COMPONENT }
        ?.let { selected -> document.components.firstOrNull { it.id == selected.id } }
    val visual = selection.takeIf { it.kind == DesignerItemKind.VISUAL }
        ?.let { selected -> document.visualElements.firstOrNull { it.id == selected.id } }
    val frame: DesignerPrecisionFrame = when (selection.kind) {
        DesignerItemKind.COMPONENT -> DesignerMobilePrecision.componentFrameMm(document, selection.id)
        DesignerItemKind.VISUAL -> DesignerMobilePrecision.visualFrameMm(document, selection.id)
    } ?: return
    val locked = visual?.locked == true
    val canResizeWidth = component?.let(DesignerMobilePrecision::componentCanResizeWidth) ?: true
    val canResizeHeight = component?.let(DesignerMobilePrecision::componentCanResizeHeight) ?: true

    var xText by remember(selection.kind, selection.id, frame.xMm) { mutableStateOf(formatPrecisionMillimetres(frame.xMm)) }
    var yText by remember(selection.kind, selection.id, frame.yMm) { mutableStateOf(formatPrecisionMillimetres(frame.yMm)) }
    var widthText by remember(selection.kind, selection.id, frame.widthMm) { mutableStateOf(formatPrecisionMillimetres(frame.widthMm)) }
    var heightText by remember(selection.kind, selection.id, frame.heightMm) { mutableStateOf(formatPrecisionMillimetres(frame.heightMm)) }

    val x = parsePrecisionMillimetres(xText)
    val y = parsePrecisionMillimetres(yText)
    val width = parsePrecisionMillimetres(widthText)
    val height = parsePrecisionMillimetres(heightText)
    val valid = !locked && x != null && y != null && width != null && height != null && x >= 0.0 && y >= 0.0 && width > 0.0 && height > 0.0

    ProductCompactCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Hassas Konum ve Boyut · mm", style = MaterialTheme.typography.labelLarge)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                PrecisionField("X", xText, { xText = it }, !locked, Modifier.weight(1f))
                PrecisionField("Y", yText, { yText = it }, !locked, Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                PrecisionField("Genişlik", widthText, { widthText = it }, !locked && canResizeWidth, Modifier.weight(1f))
                PrecisionField("Yükseklik", heightText, { heightText = it }, !locked && canResizeHeight, Modifier.weight(1f))
            }
            if (component != null && (!canResizeWidth || !canResizeHeight)) {
                Text(
                    "OMR alanında eksen dışı boyut standart baloncuk geometrisinden türetilir.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (locked) {
                Text(
                    "Kilitli görsel öğe hassas düzenlenemez.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            FilledTonalButton(
                modifier = Modifier.fillMaxWidth(),
                enabled = valid,
                onClick = {
                    val updated = when (selection.kind) {
                        DesignerItemKind.COMPONENT -> DesignerMobilePrecision.setComponentFrameMm(
                            document,
                            selection.id,
                            x!!,
                            y!!,
                            width!!,
                            height!!
                        )
                        DesignerItemKind.VISUAL -> DesignerMobilePrecision.setVisualFrameMm(
                            document,
                            selection.id,
                            x!!,
                            y!!,
                            width!!,
                            height!!
                        )
                    }
                    onDocumentChange(updated)
                }
            ) { Text("Uygula") }
        }
    }
}

@Composable
private fun PrecisionField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = { input ->
            if (input.length <= 10 && input.all { it.isDigit() || it == '.' || it == ',' || it == '-' }) {
                onValueChange(input)
            }
        },
        modifier = modifier,
        label = { Text(label) },
        enabled = enabled,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    )
}

private fun parsePrecisionMillimetres(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()

private fun formatPrecisionMillimetres(value: Double): String = String.format(java.util.Locale.US, "%.2f", value)

private fun formatWorkspaceMillimetres(value: Double): String = if (value == value.roundToInt().toDouble()) {
    value.roundToInt().toString()
} else {
    String.format(java.util.Locale.US, "%.1f", value)
}

private const val MAX_SHOWN_CONFLICTS = 3

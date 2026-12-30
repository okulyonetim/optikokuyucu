package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.roundToInt

/** Bir parmakla tutulup sürüklenen şey: kağıdın köşesi veya çizilen çerçeve. */
internal interface SheetHandle {
    /** [reach] parmağın kağıt ölçüsündeki genişliğidir. Tutulacak bir şey yoksa false; o zaman resim kayar. */
    fun grab(point: Offset, reach: Float): Boolean = false
    fun drag(point: Offset) = Unit
    fun drop(cancelled: Boolean) = Unit
    fun tap(point: Offset, reach: Float) = Unit
}

/** Kağıt ölçüsünden ekrana geçiş. */
internal class SheetView(val scale: Float, val origin: Offset) {
    fun at(x: Double, y: Double): Offset = Offset(origin.x + x.toFloat() * scale, origin.y + y.toFloat() * scale)
    fun onSheet(point: Offset): Offset = (point - origin) / scale
}

/**
 * Kağıdın resmi: iki parmakla büyür, tek parmakla kayar. [size] kağıdın kendi ölçüsüdür; [handle] ve
 * [overlay] ekran noktalarıyla değil bu ölçüyle çalışır.
 */
@Composable
internal fun SheetBoard(
    picture: ImageBitmap,
    size: Size,
    description: String,
    handle: SheetHandle,
    modifier: Modifier = Modifier,
    overlay: DrawScope.(SheetView) -> Unit
) {
    var zoom by remember(picture) { mutableFloatStateOf(1f) }
    var pan by remember(picture) { mutableStateOf(Offset.Zero) }
    val current by rememberUpdatedState(handle)

    val margin = with(LocalDensity.current) { MARGIN.toPx() }

    fun scale(area: Size): Float = min((area.width - margin * 2) / size.width, (area.height - margin * 2) / size.height) * zoom

    fun view(area: Size): SheetView {
        val scale = scale(area)
        val free = Offset(area.width - size.width * scale, area.height - size.height * scale)
        return SheetView(scale, Offset(free.x / 2 + pan.x, free.y / 2 + pan.y))
    }

    /** Kağıt ekrandan kaçmaz. */
    fun move(to: Offset, area: Size) {
        val roomX = ((size.width * scale(area) + margin * 2 - area.width) / 2).coerceAtLeast(0f)
        val roomY = ((size.height * scale(area) + margin * 2 - area.height) / 2).coerceAtLeast(0f)
        pan = Offset(to.x.coerceIn(-roomX, roomX), to.y.coerceIn(-roomY, roomY))
    }

    Canvas(
        modifier = modifier
            .clipToBounds()
            .semantics { contentDescription = description }
            .pointerInput(picture) {
                awaitEachGesture {
                    val area = Size(this.size.width.toFloat(), this.size.height.toFloat())
                    val down = awaitFirstDown()
                    val reach = FINGER.toPx() / view(area).scale
                    val held = current.grab(view(area).onSheet(down.position), reach)
                    var moved = false
                    var pinched = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size > 1) {
                            if (held && !pinched) current.drop(cancelled = true)
                            pinched = true
                            val before = view(area).onSheet(event.calculateCentroid(useCurrent = false))
                            zoom = (zoom * event.calculateZoom()).coerceIn(1f, MAX_ZOOM)
                            // Parmakların altındaki nokta yerinde kalır.
                            val now = view(area)
                            move(pan + event.calculateCentroid(useCurrent = false) - now.at(before.x.toDouble(), before.y.toDouble()) + event.calculatePan(), area)
                            event.changes.forEach { it.consume() }
                        } else if (!pinched) {
                            val change = pressed.first()
                            if (!moved && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                            if (moved) {
                                if (held) current.drag(view(area).onSheet(change.position)) else move(pan + change.positionChange(), area)
                                change.consume()
                            }
                        }
                    }
                    if (pinched) return@awaitEachGesture
                    if (held) current.drop(cancelled = !moved)
                    if (!moved) current.tap(view(area).onSheet(down.position), reach)
                }
            }
    ) {
        val view = view(this.size)
        drawImage(
            image = picture,
            dstOffset = IntOffset(view.origin.x.roundToInt(), view.origin.y.roundToInt()),
            dstSize = IntSize((size.width * view.scale).roundToInt(), (size.height * view.scale).roundToInt()),
            filterQuality = FilterQuality.Medium
        )
        overlay(view)
    }
}

private val FINGER = 28.dp
/** Kenardaki köşe halkaları ve kağıdın sınırı da görünsün. */
private val MARGIN = 14.dp
private const val MAX_ZOOM = 8f

package com.okulyonetim.optikokuyucu.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Köşe yuvarlaklığı merdiveni. Köşe, öğenin boyuyla büyür: küçük parça [xs], düğme ve alan [md],
 * içerik yaprağı [lg], pencere ve tahta [xl]. Tam yuvarlak ([pill]) yalnız seçim içindir; optik
 * formdaki baloncuğu hatırlatır.
 */
object OptikShape {
    val xs = RoundedCornerShape(8.dp)
    val sm = RoundedCornerShape(12.dp)
    val md = RoundedCornerShape(14.dp)
    val lg = RoundedCornerShape(20.dp)
    val xl = RoundedCornerShape(28.dp)
    val pill = RoundedCornerShape(percent = 50)

    /**
     * Listedeki satırlar tek bir yaprak gibi görünür: dış köşeler yuvarlak, satır araları dardır.
     * Böylece uzun listeler birbirinden kopuk kartlara bölünmez.
     */
    fun segment(index: Int, count: Int): Shape {
        val top = if (index == 0) 20.dp else 6.dp
        val bottom = if (index == count - 1) 20.dp else 6.dp
        return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    }
}

internal val OptikMaterialShapes = Shapes(
    extraSmall = OptikShape.xs,
    small = OptikShape.sm,
    medium = OptikShape.md,
    large = OptikShape.lg,
    extraLarge = OptikShape.xl
)

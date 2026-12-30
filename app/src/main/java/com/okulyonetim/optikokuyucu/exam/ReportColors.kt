package com.okulyonetim.optikokuyucu.exam

import android.graphics.Color
import android.graphics.Paint

/** Colours of every printed report: dark writing on light fills, so that a page does not drink up the toner. */
internal object ReportColors {
    val INK = Color.rgb(24, 30, 42)
    val NAVY = Color.rgb(34, 51, 84)
    val MUTED = Color.rgb(92, 101, 117)
    val HEADER = Color.rgb(217, 227, 242)
    val SUBHEADER = Color.rgb(236, 241, 249)
    val SOFT = Color.rgb(242, 246, 251)
    val ALTERNATE = Color.rgb(248, 250, 253)
    val HAIRLINE = Color.rgb(212, 219, 230)
    val GROUP_LINE = Color.rgb(150, 164, 189)
}

/** Letter widths are not rounded to whole points, which would tear small text apart or swallow a comma. */
internal const val REPORT_TEXT_FLAGS = Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG

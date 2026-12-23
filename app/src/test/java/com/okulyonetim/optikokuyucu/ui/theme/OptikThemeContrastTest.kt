package com.okulyonetim.optikokuyucu.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * Tema renklerinin okunabilirliğini cihaza gerek kalmadan doğrular (WCAG 2.x kontrast oranı).
 * Metin için en az 4.5:1, çizgi/ikon gibi grafik öğeler için en az 3:1.
 */
class OptikThemeContrastTest {
    private fun channel(value: Float): Double {
        val v = value.toDouble()
        return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(color: Color): Double =
        0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val lighter = maxOf(la, lb)
        val darker = minOf(la, lb)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun assertText(name: String, foreground: Color, background: Color, minimum: Double = 4.5) {
        val ratio = contrast(foreground, background)
        assertTrue("$name kontrastı %.2f, en az $minimum olmalı".format(ratio), ratio >= minimum)
    }

    private fun schemes(): Map<String, ColorScheme> = mapOf(
        "açık" to optikLightColorScheme(),
        "koyu" to optikDarkColorScheme()
    )

    @Test
    fun `material roles keep readable text on their containers`() {
        schemes().forEach { (mode, c) ->
            assertText("$mode onPrimary", c.onPrimary, c.primary)
            assertText("$mode onPrimaryContainer", c.onPrimaryContainer, c.primaryContainer)
            assertText("$mode onSecondary", c.onSecondary, c.secondary)
            assertText("$mode onSecondaryContainer", c.onSecondaryContainer, c.secondaryContainer)
            assertText("$mode onTertiary", c.onTertiary, c.tertiary)
            assertText("$mode onTertiaryContainer", c.onTertiaryContainer, c.tertiaryContainer)
            assertText("$mode onError", c.onError, c.error)
            assertText("$mode onErrorContainer", c.onErrorContainer, c.errorContainer)
            assertText("$mode onBackground", c.onBackground, c.background)
            assertText("$mode inverseOnSurface", c.inverseOnSurface, c.inverseSurface)
        }
    }

    @Test
    fun `body and secondary text are readable on every surface level`() {
        schemes().forEach { (mode, c) ->
            val surfaces = mapOf(
                "background" to c.background,
                "surface" to c.surface,
                "surfaceVariant" to c.surfaceVariant,
                "containerLowest" to c.surfaceContainerLowest,
                "containerLow" to c.surfaceContainerLow,
                "container" to c.surfaceContainer,
                "containerHigh" to c.surfaceContainerHigh,
                "containerHighest" to c.surfaceContainerHighest
            )
            surfaces.forEach { (name, color) ->
                assertText("$mode onSurface/$name", c.onSurface, color)
                assertText("$mode onSurfaceVariant/$name", c.onSurfaceVariant, color)
            }
            assertText("$mode primary/background", c.primary, c.background)
            assertText("$mode primary/surface", c.primary, c.surface)
        }
    }

    @Test
    fun `outlines are visible against surfaces`() {
        schemes().forEach { (mode, c) ->
            assertText("$mode outline/surface", c.outline, c.surface, 3.0)
            assertText("$mode outline/background", c.outline, c.background, 3.0)
        }
    }

    @Test
    fun `status and result colors are readable in both modes`() {
        listOf(
            Triple("açık", OptikLightExtendedColors, optikLightColorScheme()),
            Triple("koyu", OptikDarkExtendedColors, optikDarkColorScheme())
        ).forEach { (mode, e, c) ->
            mapOf(
                "success" to e.status.success,
                "warning" to e.status.warning,
                "danger" to e.status.danger,
                "info" to e.status.info
            ).forEach { (name, status) ->
                assertText("$mode status.$name içerik/dolgu", status.content, status.container)
                assertText("$mode status.$name içerik/yüzey", status.content, c.surface)
            }
            mapOf(
                "correct" to e.result.correct,
                "wrong" to e.result.wrong,
                "warning" to e.result.warning,
                "info" to e.result.info
            ).forEach { (name, color) ->
                assertText("$mode result.$name/surface", color, c.surface)
                assertText("$mode result.$name/background", color, c.background)
                assertText("$mode result.$name onFill", e.result.onFill, color)
            }
        }
    }

    @Test
    fun `highlight button keeps dark text in both modes`() {
        listOf("açık" to OptikLightExtendedColors, "koyu" to OptikDarkExtendedColors).forEach { (mode, e) ->
            assertText("$mode vurgu düğmesi", e.onHighlight, e.highlight)
            assertTrue("$mode vurgu dolgusunda yazı koyu olmalı", luminance(e.onHighlight) < luminance(e.highlight))
        }
    }

    @Test
    fun `text stays readable on quiet fills`() {
        // ProductUi.quietFill: metin renginin saydamı; hem yaprakta hem sayfa zemininde kullanılır.
        listOf(Triple("açık", optikLightColorScheme(), 0.06f), Triple("koyu", optikDarkColorScheme(), 0.10f)).forEach { (mode, c, alpha) ->
            listOf(c.surface, c.background).forEach { base ->
                val fill = c.onSurface.copy(alpha = alpha).compositeOver(base)
                assertText("$mode metin/sessiz dolgu", c.onSurface, fill)
                assertText("$mode ikincil metin/sessiz dolgu", c.onSurfaceVariant, fill)
            }
        }
    }

    @Test
    fun `camera panel text is readable whatever is behind it`() {
        listOf(Color.White, Color.Black).forEach { scene ->
            val panel = OptikOverlay.panel.compositeOver(scene)
            assertText("panel yazısı", OptikOverlay.panelContent, panel)
            assertText("panel ikincil yazısı", OptikOverlay.panelMuted, panel)
            assertText("panel uyarısı", OptikOverlay.trackingAccent, panel)
        }
    }
}

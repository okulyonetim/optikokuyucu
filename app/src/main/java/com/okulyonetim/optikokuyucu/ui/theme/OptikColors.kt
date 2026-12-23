package com.okulyonetim.optikokuyucu.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/*
 * Optik Okuyucu renkleri. Uygulamadaki TÜM renk kararları bu dosyada verilir; ekranlar ham
 * `Color(0x…)` yerine MaterialTheme.colorScheme veya OptikTheme.colors / OptikOverlay kullanır.
 *
 * Palet uygulama simgesinden gelir: çam yeşili, hardal ve mercan. Açık tema optik kağıdın soğuk
 * beyazı, koyu tema kara tahtanın siyahıdır. Yüzeyler çizgiyle değil tonla ayrılır; büyük yüzeyler
 * marka rengiyle boyanmaz, renk yalnız küçük öğelerde (düğme, baloncuk, rozet) görünür.
 *
 * Her renk tek iş görür: çam = etkileşim, hardal = sayfadaki tek ana iş, yeşil/mercan/kehribar =
 * doğru/yanlış/kontrol. Süs için renk kullanılmaz.
 *
 * Her metin/zemin çifti WCAG AA (4.5:1) sağlar; bu, OptikThemeContrastTest ile doğrulanır.
 */

/** Zemin üzerinde okunan içerik rengi + hafif dolgu rengi (rozetler, uyarı şeritleri). */
@Immutable
class StatusColor(val content: Color, val container: Color)

@Immutable
class OptikStatusColors(
    val success: StatusColor,
    val warning: StatusColor,
    val danger: StatusColor,
    val info: StatusColor
)

/** Sınav sonuçlarındaki doğru/yanlış/şüpheli/bilgi rengi (metin, grafik dolgusu, açıklama). */
@Immutable
class OptikResultColors(
    val correct: Color,
    val wrong: Color,
    val warning: Color,
    val info: Color,
    /** Bu renklerle DOLDURULMUŞ bir yüzeyin (seçili şık, bildirim) üzerindeki metin rengi. */
    val onFill: Color
)

/** Material ColorScheme'in karşılamadığı, uygulamaya özgü renkler. */
@Immutable
class OptikExtendedColors(
    val isDark: Boolean,
    val status: OptikStatusColors,
    val result: OptikResultColors,
    /** Sayfadaki tek ana iş (Kağıt Oku). Üzerinde her zaman koyu yazı bulunur, beyaz yazı olmaz. */
    val highlight: Color,
    val onHighlight: Color
)

/** Ham marka paleti. Yalnız bu paket kullanır. */
internal object OptikPalette {
    val Pine = Color(0xFF14513D)
    val PineDeep = Color(0xFF0E3A2C)
    val Mustard = Color(0xFFE5AC3D)
    val MustardInk = Color(0xFF2B1D00)
    val PaperInk = Color(0xFF10231B)
}

internal fun optikLightColorScheme(): ColorScheme = lightColorScheme(
    primary = OptikPalette.Pine,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6EBE0),
    onPrimaryContainer = OptikPalette.PineDeep,
    inversePrimary = Color(0xFF8FD8B5),
    secondary = Color(0xFF45665A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDFE9E4),
    onSecondaryContainer = Color(0xFF173B2E),
    tertiary = Color(0xFF8A5800),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFAE8C2),
    onTertiaryContainer = Color(0xFF4A3000),
    background = Color(0xFFF1F4F2),
    onBackground = OptikPalette.PaperInk,
    surface = Color.White,
    onSurface = OptikPalette.PaperInk,
    surfaceVariant = Color(0xFFE8EDEA),
    onSurfaceVariant = Color(0xFF4F6158),
    surfaceTint = OptikPalette.Pine,
    inverseSurface = Color(0xFF1B2E26),
    inverseOnSurface = Color(0xFFEFF5F1),
    error = Color(0xFFB3301F),
    onError = Color.White,
    errorContainer = Color(0xFFFBE1DC),
    onErrorContainer = Color(0xFF5F150A),
    outline = Color(0xFF75877E),
    outlineVariant = Color(0xFFD9E1DC),
    scrim = Color.Black,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFDCE3DF),
    surfaceContainerLowest = Color.White,
    // Üstte açılan her şey beyaz kağıttır: Material alt sayfayı "low", menüyü "container",
    // pencereyi "high" ile boyar.
    surfaceContainerLow = Color(0xFFFBFCFB),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE1E8E4)
)

internal fun optikDarkColorScheme(): ColorScheme = darkColorScheme(
    primary = Color(0xFF8FD8B5),
    onPrimary = Color(0xFF05281B),
    primaryContainer = Color(0xFF1E4A38),
    onPrimaryContainer = Color(0xFFCBF0DD),
    inversePrimary = OptikPalette.Pine,
    secondary = Color(0xFFADCCBF),
    onSecondary = Color(0xFF16352A),
    secondaryContainer = Color(0xFF2C4238),
    onSecondaryContainer = Color(0xFFD5E9DF),
    tertiary = Color(0xFFEBBB62),
    onTertiary = Color(0xFF3A2600),
    tertiaryContainer = Color(0xFF4B3610),
    onTertiaryContainer = Color(0xFFFBE7BF),
    background = Color(0xFF0C1411),
    onBackground = Color(0xFFE7EFEA),
    surface = Color(0xFF15201B),
    onSurface = Color(0xFFE7EFEA),
    surfaceVariant = Color(0xFF223029),
    onSurfaceVariant = Color(0xFFA5B6AD),
    surfaceTint = Color(0xFF8FD8B5),
    inverseSurface = Color(0xFFE7EFEA),
    inverseOnSurface = Color(0xFF1B2E26),
    error = Color(0xFFFFB1A3),
    onError = Color(0xFF5F150A),
    errorContainer = Color(0xFF5C2015),
    onErrorContainer = Color(0xFFFFDBD3),
    outline = Color(0xFF7B8E84),
    outlineVariant = Color(0xFF2B3A33),
    scrim = Color.Black,
    surfaceBright = Color(0xFF32443B),
    surfaceDim = Color(0xFF0C1411),
    surfaceContainerLowest = Color(0xFF09100D),
    surfaceContainerLow = Color(0xFF111B17),
    surfaceContainer = Color(0xFF1A2721),
    surfaceContainerHigh = Color(0xFF223029),
    surfaceContainerHighest = Color(0xFF2A3A32)
)

internal val OptikLightExtendedColors = OptikExtendedColors(
    isDark = false,
    status = OptikStatusColors(
        success = StatusColor(content = Color(0xFF0F6B41), container = Color(0xFFD9F0E3)),
        warning = StatusColor(content = Color(0xFF7D4F00), container = Color(0xFFFBEBCB)),
        danger = StatusColor(content = Color(0xFFA32C1C), container = Color(0xFFFBE1DC)),
        info = StatusColor(content = Color(0xFF1F5673), container = Color(0xFFDCECF4))
    ),
    result = OptikResultColors(
        correct = Color(0xFF13784A),
        wrong = Color(0xFFBC3A26),
        warning = Color(0xFF8A5800),
        info = Color(0xFF2A6483),
        onFill = Color.White
    ),
    highlight = OptikPalette.Mustard,
    onHighlight = OptikPalette.MustardInk
)

internal val OptikDarkExtendedColors = OptikExtendedColors(
    isDark = true,
    status = OptikStatusColors(
        success = StatusColor(content = Color(0xFF86DDB1), container = Color(0xFF123E2B)),
        warning = StatusColor(content = Color(0xFFF0C36C), container = Color(0xFF453110)),
        danger = StatusColor(content = Color(0xFFFFB1A3), container = Color(0xFF54201A)),
        info = StatusColor(content = Color(0xFF9CCDE6), container = Color(0xFF17394B))
    ),
    result = OptikResultColors(
        correct = Color(0xFF6FD3A0),
        wrong = Color(0xFFFF9A87),
        warning = Color(0xFFEBBB62),
        info = Color(0xFF8CC4E0),
        onFill = Color(0xFF0C1411)
    ),
    highlight = Color(0xFFE9B44C),
    onHighlight = OptikPalette.MustardInk
)

/**
 * Kamera ve kâğıt görüntüsü üzerine çizilen renkler. Zemin her zaman fotoğraf/kâğıt olduğundan
 * açık/koyu temadan bağımsızdırlar.
 */
object OptikOverlay {
    /** Kamera görüntüsü üstündeki yarı saydam panel ve üzerindeki yazılar. */
    val panel = Color(0xD90C1411)
    val panelContent = Color(0xFFF2F8F4)
    val panelMuted = Color(0xFFB4C7BE)

    /** Sayfa kilitlendi / takip ediliyor çerçeveleri (kamera). */
    val locked = Color(0xFF7BE0AC)
    val lockedBorder = Color(0xFF7BE0AC)
    val tracking = Color(0xFFF0BD55)
    val trackingAccent = Color(0xFFF6CF7F)

    /** Okunan kâğıt üzerindeki işaret katmanları. */
    val key = Color(0xFF16A05D)
    val correct = Color(0xFF20A861)
    val wrong = Color(0xFFE2464C)
    val doubleMark = Color(0xFFF4B740)
    val info = Color(0xFF3B82F6)

    /** Form editöründe çizilen yazıcı mürekkebi (kırmızımsı) ve kâğıt ızgarası. */
    val formInk = Color(0xFFB54848)
    val formInkDark = Color(0xFF9E3E3E)
    val paperGridMinor = Color(0xFFEAEFEC)
    val paperGridMajor = Color(0xFFD3DDD8)
    val paperFrame = Color(0xFFBECBC4)
    val paperGuide = Color(0xFFD6DFDA)
    val paperText = Color(0xFF555555)

    /** Form editöründe seçili öğe ve hizalama kılavuzu. */
    val selection = Color(0xFF1668C7)
    val guide = Color(0xFF14835A)
}

/** Açılış ekranı sanat eserinin krem zemini (görselle birebir aynı olmalı). */
object OptikBrand {
    val splashBackground = Color(0xFFFDFCF7)
}

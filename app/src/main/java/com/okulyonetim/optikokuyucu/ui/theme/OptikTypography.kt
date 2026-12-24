package com.okulyonetim.optikokuyucu.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.okulyonetim.optikokuyucu.R

/**
 * Yazı boyutu merdiveni. Ekranlarda `fontSize = 10.sp` gibi sabit sayılar yerine bunlar kullanılır.
 * En küçük boyut [nav] (11sp) yalnız alt gezinmede kullanılır; içerikte en küçük boyut [micro]'dur.
 */
object OptikTextSize {
    val nav = 11.sp
    val micro = 12.sp
    val small = 13.sp
    val body = 14.sp
    val bodyLarge = 15.sp
    val title = 17.sp
    val titleLarge = 20.sp
    val heading = 22.sp
    val display = 28.sp
    val hero = 44.sp
}

/** Yüklenen iki kesim: metin ve daha geniş çizilen başlık/rakam. */
internal class OptikFontFamilies(val text: FontFamily, val display: FontFamily)

/**
 * Mona Sans'tan (SIL OFL) üretilen iki kesim: metinler normal, başlıklar ve puanlar geniş çizilir.
 * Her ağırlık ayrı dosyadır. Tek değişken dosyadan ağırlık istemek Android 16'da çalışmıyordu ve bütün
 * yazılar en ince ağırlıkta görünüyordu. Dosyalar yüklenemezse sistem yazı tipine düşer. Basılan
 * formlar Noto Sans kullanır.
 */
@Composable
internal fun rememberOptikFontFamilies(): OptikFontFamilies {
    val context = LocalContext.current
    return remember(context) {
        val available = runCatching { ResourcesCompat.getFont(context, R.font.optik_sans_text_regular) != null }.getOrDefault(false)
        if (!available) return@remember OptikFontFamilies(FontFamily.Default, FontFamily.Default)
        OptikFontFamilies(
            text = FontFamily(
                Font(R.font.optik_sans_text_regular, FontWeight.Normal),
                Font(R.font.optik_sans_text_medium, FontWeight.Medium),
                Font(R.font.optik_sans_text_semibold, FontWeight.SemiBold),
                Font(R.font.optik_sans_text_bold, FontWeight.Bold)
            ),
            display = FontFamily(
                Font(R.font.optik_sans_display_medium, FontWeight.Medium),
                Font(R.font.optik_sans_display_semibold, FontWeight.SemiBold),
                Font(R.font.optik_sans_display_bold, FontWeight.Bold)
            )
        )
    }
}

/**
 * Satır yüksekliği `em` ile verilir: ekranlar çoğu yerde yalnız `fontSize` değiştirir ve sabit bir
 * satır yüksekliği küçük yazıların arasını açıyordu.
 */
internal fun optikTypography(families: OptikFontFamilies): Typography {
    val trimmed = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    // Bitişik "fi", "ti" harfleri Türkçede i ile ı'nın karışmasına yol açar.
    val noLigatures = "-liga"
    fun text(size: TextUnit, weight: FontWeight = FontWeight.Normal) = TextStyle(
        fontFamily = families.text, fontSize = size, fontWeight = weight, lineHeight = 1.38.em, letterSpacing = 0.sp,
        lineHeightStyle = trimmed, fontFeatureSettings = noLigatures
    )
    fun display(size: TextUnit, weight: FontWeight = FontWeight.SemiBold) = TextStyle(
        fontFamily = families.display, fontSize = size, fontWeight = weight, lineHeight = 1.14.em, letterSpacing = (-0.01).em,
        lineHeightStyle = trimmed, fontFeatureSettings = noLigatures
    )
    return Typography(
        displayLarge = display(OptikTextSize.hero),
        displayMedium = display(36.sp),
        displaySmall = display(OptikTextSize.display),
        headlineLarge = display(OptikTextSize.display),
        headlineMedium = display(24.sp),
        headlineSmall = display(OptikTextSize.heading),
        titleLarge = display(OptikTextSize.titleLarge),
        titleMedium = text(OptikTextSize.title, FontWeight.SemiBold),
        titleSmall = text(OptikTextSize.bodyLarge, FontWeight.SemiBold),
        bodyLarge = text(OptikTextSize.bodyLarge),
        bodyMedium = text(OptikTextSize.body),
        bodySmall = text(OptikTextSize.small),
        labelLarge = text(OptikTextSize.body, FontWeight.SemiBold),
        labelMedium = text(OptikTextSize.small, FontWeight.Medium),
        labelSmall = text(OptikTextSize.micro, FontWeight.Medium)
    )
}

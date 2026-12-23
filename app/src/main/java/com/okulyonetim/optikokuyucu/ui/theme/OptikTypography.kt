package com.okulyonetim.optikokuyucu.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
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
 * Mona Sans (SIL OFL). Tek değişken dosyadan iki kesim alınır: metinler normal, başlıklar ve puanlar
 * geniş çizilir. Ağırlık değişken yazı tipinde ayrıca istenmelidir; istenmezse kalın yazı da normal
 * görünür. Yazı tipi yüklenemezse sistem yazı tipine düşer. Basılan formlar Noto Sans kullanır.
 */
@OptIn(ExperimentalTextApi::class)
@Composable
internal fun rememberOptikFontFamilies(): OptikFontFamilies {
    val context = LocalContext.current
    return remember(context) {
        val available = runCatching { ResourcesCompat.getFont(context, R.font.mona_sans) != null }.getOrDefault(false)
        if (!available) return@remember OptikFontFamilies(FontFamily.Default, FontFamily.Default)
        fun cut(width: Float) = FontFamily(
            listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
                Font(
                    resId = R.font.mona_sans,
                    weight = weight,
                    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight), FontVariation.width(width))
                )
            }
        )
        OptikFontFamilies(text = cut(100f), display = cut(112f))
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

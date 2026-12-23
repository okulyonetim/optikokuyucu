package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.settings.AppSettingsRepository
import com.okulyonetim.optikokuyucu.settings.AppThemeMode
import com.okulyonetim.optikokuyucu.ui.theme.OptikBorder
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import com.okulyonetim.optikokuyucu.ui.theme.OptikTheme

// Ürün arayüzünün ortak yüzeyleri: yaprak, liste satırı, rozet, sayı şeridi, boş durum. Çubuklar ve
// sekmeler ProductBars.kt, düğme ve alanlar ProductControls.kt, baloncuk şeridi BubbleStrip.kt
// dosyasındadır. Renk, yazı tipi, şekil ve boşluk kararları ui/theme paketindedir.

class ProductThemeController internal constructor(
    val mode: AppThemeMode,
    val isDark: Boolean,
    private val changeMode: (AppThemeMode) -> Unit
) {
    fun setMode(mode: AppThemeMode) = changeMode(mode)

    fun toggleLightDark() {
        setMode(if (isDark) AppThemeMode.LIGHT else AppThemeMode.DARK)
    }
}

val LocalProductThemeController = staticCompositionLocalOf<ProductThemeController?> { null }

@Composable
fun OptikProductTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val repository = remember(context) { AppSettingsRepository(context.applicationContext) }
    var themeMode by remember { mutableStateOf(repository.load().themeMode) }
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }
    val controller = remember(themeMode, dark, repository) {
        ProductThemeController(themeMode, dark) { next ->
            if (next != themeMode) {
                runCatching { repository.saveThemeMode(next) }
                    .onSuccess { themeMode = next }
            }
        }
    }

    CompositionLocalProvider(LocalProductThemeController provides controller) {
        OptikTheme(darkTheme = dark) {
            AppFeedbackProvider {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground
                ) {
                    content()
                }
            }
        }
    }
}

/**
 * Hem yaprak hem sayfa zemini üzerinde duran sessiz dolgu (düğme, simge kutusu, pasif seçenek).
 * Metin renginin saydamıdır; hangi zemine konursa konsun ayrışır.
 */
@Composable
@ReadOnlyComposable
internal fun quietFill(): Color =
    MaterialTheme.colorScheme.onSurface.copy(alpha = if (OptikTheme.isDark) 0.10f else 0.06f)

/** Puan, net, sıra gibi rakamlar: başlık kesimi, sıkı satır. */
@Composable
@ReadOnlyComposable
internal fun numeralStyle(size: TextUnit, weight: FontWeight = FontWeight.SemiBold): TextStyle =
    MaterialTheme.typography.headlineSmall.copy(fontSize = size, fontWeight = weight)

/** İçerik zaten bir yaprağın üzerinde mi? İç içe yapraklar ve seçenekler buna göre ton değiştirir. */
internal val LocalOnPanel = staticCompositionLocalOf { false }

/** Seçilmemiş seçeneklerin ve iç içe yaprakların dolgusu: sayfada kağıt rengi, yaprakta sessiz ton. */
@Composable
@ReadOnlyComposable
internal fun restingFill(): Color = if (LocalOnPanel.current) quietFill() else MaterialTheme.colorScheme.surface

/**
 * İçeriğin durduğu yaprak. Çizgisi ve gölgesi yoktur; sayfa zemininden tonla ayrılır. Çizgi yalnız
 * [selected] durumunda görünür, böylece seçili olan bir bakışta bulunur.
 */
@Composable
fun ProductPanel(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    selected: Boolean = false,
    shape: Shape = OptikShape.lg,
    color: Color = restingFill(),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable ColumnScope.() -> Unit
) {
    val body: @Composable () -> Unit = {
        CompositionLocalProvider(LocalOnPanel provides true) { Column(content = content) }
    }
    val border = if (selected) BorderStroke(OptikBorder.strong, MaterialTheme.colorScheme.primary) else null
    if (onClick == null) {
        Surface(modifier = modifier, shape = shape, color = color, contentColor = contentColor, border = border, content = body)
    } else {
        Surface(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            shape = shape,
            color = color,
            contentColor = contentColor,
            border = border,
            content = body
        )
    }
}

/** Sayfanın başındaki özet: sınavın veya öğrencinin durumu ve varsa asıl iş. Sayfada bir tane olur. */
@Composable
fun ProductSummaryPanel(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    ProductPanel(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.lg),
            content = content
        )
    }
}

/**
 * Liste satırı. Ardışık satırlar [OptikShape.segment] ile tek yaprak gibi durur; satır araları
 * [OptikSpacing.segment] kadardır.
 */
@Composable
fun ProductListRow(
    title: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    shape: Shape = OptikShape.lg,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    selected: Boolean = false,
    titleMaxLines: Int = 1,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    ProductPanel(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        enabled = enabled,
        selected = selected,
        shape = shape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 64.dp)
                .padding(horizontal = OptikSpacing.lg, vertical = OptikSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            leading?.invoke()
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = titleMaxLines,
                    overflow = TextOverflow.Ellipsis
                )
                if (!supporting.isNullOrBlank()) {
                    Text(
                        supporting,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            trailing?.invoke(this)
        }
    }
}

/** Sayfa içindeki bölüm başlığı; isteğe bağlı açıklama ve sağda tek işlem. */
@Composable
fun ProductSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = OptikSpacing.xs, top = OptikSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (!supporting.isNullOrBlank()) {
                Text(
                    supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        trailing?.invoke(this)
    }
}

/** Başlığı ve açıklaması olan ayar bölümü. */
@Composable
fun ProductSettingsSection(
    title: String,
    description: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    ProductPanel(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(OptikSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (!description.isNullOrBlank()) {
                    Text(
                        description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            content()
        }
    }
}

/** Yan yana en çok dört sayı. Sayılar aynı renktedir; anlam rengi yalnız doğru/yanlış için kullanılır. */
@Composable
fun ProductMetricStrip(
    metrics: List<Pair<String, String>>,
    modifier: Modifier = Modifier
) {
    ProductPanel(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = OptikSpacing.lg, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md)
        ) {
            metrics.take(4).forEach { (label, value) -> ProductMetric(label, value, Modifier.weight(1f)) }
        }
    }
}

@Composable
fun ProductMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    size: TextUnit = OptikTextSize.heading
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)) {
        Text(value, style = numeralStyle(size), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            fontSize = OptikTextSize.micro,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Boş durum: ne olduğunu ve sırada ne yapılacağını söyler, varsa işi başlatan düğmeyi taşır. */
@Composable
fun ProductEmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = OptikSpacing.xl, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            repeat(5) {
                Box(
                    Modifier
                        .size(14.dp)
                        .background(quietFill(), CircleShape)
                )
            }
        }
        Spacer(Modifier.height(OptikSpacing.xs))
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        if (action != null) {
            Spacer(Modifier.height(OptikSpacing.xs))
            action()
        }
    }
}

/** Öğrencinin baş harfleri, sıra numarası veya kitapçık harfi. */
@Composable
fun ProductInitialBadge(
    text: String,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .background(if (emphasized) MaterialTheme.colorScheme.primary else quietFill(), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = numeralStyle(OptikTextSize.body),
            color = if (emphasized) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

/** Liste satırının başındaki simge kutusu. */
@Composable
fun ProductIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.size(40.dp).background(quietFill(), OptikShape.sm),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
    }
}

enum class ProductBadgeTone { GREEN, ORANGE, RED, NEUTRAL }

/** Durum rozeti. Anlam yalnız renkle verilmez (renk körlüğü, parlak ekran): simge de değişir. */
@Composable
fun ProductStatusBadge(text: String, tone: ProductBadgeTone) {
    val status = OptikTheme.status
    val semantic = when (tone) {
        ProductBadgeTone.GREEN -> status.success
        ProductBadgeTone.ORANGE -> status.warning
        ProductBadgeTone.RED -> status.danger
        ProductBadgeTone.NEUTRAL -> null
    }
    val icon = when (tone) {
        ProductBadgeTone.GREEN -> Icons.Rounded.Check
        ProductBadgeTone.ORANGE -> Icons.Rounded.PriorityHigh
        ProductBadgeTone.RED -> Icons.Rounded.Close
        ProductBadgeTone.NEUTRAL -> null
    }
    Surface(
        color = semantic?.container ?: MaterialTheme.colorScheme.surfaceVariant,
        contentColor = semantic?.content ?: MaterialTheme.colorScheme.onSurfaceVariant,
        shape = OptikShape.pill
    ) {
        Row(
            modifier = Modifier.padding(start = if (icon == null) 10.dp else 7.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(OptikSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(text, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

/** Sayfa içindeki kısa bilgi: ne olduğu veya ne yapılması gerektiği. */
@Composable
fun ProductNotice(
    text: String,
    modifier: Modifier = Modifier,
    tone: ProductBadgeTone = ProductBadgeTone.NEUTRAL,
    action: (@Composable () -> Unit)? = null
) {
    val status = OptikTheme.status
    val semantic = when (tone) {
        ProductBadgeTone.GREEN -> status.success
        ProductBadgeTone.ORANGE -> status.warning
        ProductBadgeTone.RED -> status.danger
        ProductBadgeTone.NEUTRAL -> null
    }
    ProductPanel(
        modifier = modifier.fillMaxWidth(),
        shape = OptikShape.md,
        color = semantic?.container ?: MaterialTheme.colorScheme.surfaceVariant,
        contentColor = semantic?.content ?: MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = OptikSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                when (tone) {
                    ProductBadgeTone.GREEN -> Icons.Rounded.CheckCircle
                    ProductBadgeTone.ORANGE, ProductBadgeTone.RED -> Icons.Rounded.ErrorOutline
                    ProductBadgeTone.NEUTRAL -> Icons.Rounded.Info
                },
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Text(text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            action?.invoke()
        }
    }
}

/** Sayfa hazırlanırken gösterilir. */
@Composable
fun ProductLoadingState(text: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(OptikSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.lg, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

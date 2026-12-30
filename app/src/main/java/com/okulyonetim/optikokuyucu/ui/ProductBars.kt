package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.ui.theme.OptikBorder
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import com.okulyonetim.optikokuyucu.ui.theme.OptikTheme

/**
 * Sayfa başlığı: sola yaslı, sayfa zeminiyle aynı renkte. Alt gezinmedeki sayfalarda ([onBack]
 * yokken) başlık büyüktür; içeri girilen sayfalarda geri okunun yanında durur.
 *
 * Durum çubuğu boşluğu burada verilir; üstte zaten boşluk bırakmış sayfalarda Compose ikinci kez
 * eklemez.
 */
@Composable
fun ProductTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    closes: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .defaultMinSize(minHeight = if (onBack == null) 68.dp else 60.dp)
            .padding(start = if (onBack == null) 20.dp else OptikSpacing.xs, end = OptikSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(OptikSpacing.xxs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            ProductBarAction(
                icon = if (closes) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                description = if (closes) "Kapat" else "Geri",
                onClick = onBack
            )
        }
        Column(modifier = Modifier.weight(1f).padding(vertical = OptikSpacing.xs)) {
            Text(
                title,
                modifier = Modifier.semantics { heading() },
                style = if (onBack == null) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleLarge,
                maxLines = if (subtitle == null) 1 else 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        actions()
    }
}

@Composable
fun ProductBarAction(icon: ImageVector, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(24.dp))
    }
}

/** Başlıktaki asıl iş (Kaydet, Oluştur). */
@Composable
fun ProductBarButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        modifier = Modifier.height(40.dp).padding(end = OptikSpacing.xs),
        onClick = onClick,
        enabled = enabled,
        shape = OptikShape.sm,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun ProductThemeToggle() {
    val controller = LocalProductThemeController.current ?: return
    ProductBarAction(
        icon = if (controller.isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
        description = if (controller.isDark) "Açık temaya geç" else "Koyu temaya geç",
        onClick = controller::toggleLightDark
    )
}

/** Bir sayfanın bölümü. [attention] o bölümde bekleyen işi gösterir: sayı veya "!". */
class ProductTabItem<T>(val value: T, val label: String, val attention: String? = null)

@Composable
fun <T> ProductTabs(
    items: List<ProductTabItem<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxWidth()) {
        HorizontalDivider(
            modifier = Modifier.align(Alignment.BottomCenter),
            thickness = OptikBorder.hairline,
            color = MaterialTheme.colorScheme.outlineVariant
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = OptikSpacing.sm)
        ) {
            items.forEach { item ->
                val active = item.value == selected
                val intoView = remember { BringIntoViewRequester() }
                LaunchedEffect(active) { if (active) intoView.bringIntoView() }
                Column(
                    modifier = Modifier
                        .bringIntoViewRequester(intoView)
                        .width(IntrinsicSize.Max)
                        .clip(OptikShape.xs)
                        .selectable(selected = active, role = Role.Tab, onClick = { onSelect(item.value) })
                        .padding(horizontal = 11.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.height(45.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            item.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (active) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (item.attention != null) {
                            Text(
                                item.attention,
                                modifier = Modifier
                                    .background(OptikTheme.colors.highlight, OptikShape.pill)
                                    .defaultMinSize(minWidth = 20.dp)
                                    .padding(horizontal = 6.dp, vertical = 1.dp),
                                style = numeralStyle(OptikTextSize.micro),
                                color = OptikTheme.colors.onHighlight,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(
                                if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                                RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
                            )
                    )
                }
            }
        }
    }
}

/** Açılır menüdeki işlem. */
@Composable
fun ProductMenuItem(
    label: String,
    icon: ImageVector,
    enabled: Boolean = true,
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp)) },
        enabled = enabled,
        onClick = onClick,
        colors = MenuDefaults.itemColors(textColor = color, leadingIconColor = color)
    )
}

/** Alttan açılan işlem listesi. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductActionSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = OptikSpacing.lg)) {
            Text(
                title,
                modifier = Modifier.padding(horizontal = OptikSpacing.xl).padding(bottom = OptikSpacing.sm),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            // The sheet is as light as a panel, so resting controls need the darker fill here too.
            CompositionLocalProvider(LocalOnPanel provides true) { content() }
        }
    }
}

@Composable
fun ProductSheetAction(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    enabled: Boolean = true,
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val color = when {
        !enabled -> scheme.onSurface.copy(alpha = 0.45f)
        destructive -> scheme.error
        else -> scheme.onSurface
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = OptikSpacing.xl, vertical = OptikSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(OptikSpacing.lg),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = color)
            if (!supporting.isNullOrBlank()) {
                Text(
                    supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (enabled) scheme.onSurfaceVariant else scheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
        }
    }
}

enum class ProductTab {
    HOME,
    EXAMS,
    STUDENTS,
    FORMS,
    SETTINGS
}

private class BottomItem(val tab: ProductTab, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val BottomItems = listOf(
    BottomItem(ProductTab.HOME, "Anasayfa", Icons.Outlined.Home, Icons.Rounded.Home),
    BottomItem(ProductTab.EXAMS, "Sınavlar", Icons.AutoMirrored.Outlined.Assignment, Icons.AutoMirrored.Rounded.Assignment),
    BottomItem(ProductTab.STUDENTS, "Öğrenciler", Icons.Outlined.Group, Icons.Rounded.Group),
    BottomItem(ProductTab.FORMS, "Formlar", Icons.Outlined.RadioButtonChecked, Icons.Rounded.RadioButtonChecked),
    BottomItem(ProductTab.SETTINGS, "Ayarlar", Icons.Outlined.Settings, Icons.Rounded.Settings)
)

@Composable
fun ProductBottomBar(
    selected: ProductTab,
    onSelect: (ProductTab) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Row(
            modifier = Modifier
                .navigationBarsPadding()
                .fillMaxWidth()
                .height(68.dp)
                .padding(horizontal = OptikSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomItems.forEach { item ->
                val active = item.tab == selected
                val interaction = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .selectable(
                            selected = active,
                            interactionSource = interaction,
                            indication = ripple(bounded = false, radius = 36.dp),
                            role = Role.Tab,
                            onClick = { onSelect(item.tab) }
                        )
                        .padding(vertical = OptikSpacing.sm),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(OptikSpacing.xs)
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 56.dp, height = 30.dp)
                            .background(
                                if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                OptikShape.pill
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (active) item.selectedIcon else item.icon,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        item.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = OptikTextSize.nav,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

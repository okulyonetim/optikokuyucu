package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTextAlignment
import com.okulyonetim.optikokuyucu.text.TurkishText
import com.okulyonetim.optikokuyucu.ui.theme.OptikBorder
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import kotlin.math.roundToInt

// Form editöründe tek bir alanı (numara, cevap, kitapçık, yazı, resim) düzenleyen sayfaların ortak parçaları.

@Composable
internal fun AreaEditorScaffold(
    title: String,
    completeEnabled: Boolean,
    onCancel: () -> Unit,
    onComplete: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
    ) {
        ProductTopBar(
            title = title,
            onBack = onCancel,
            closes = true,
            actions = { ProductBarButton("Tamam", enabled = completeEnabled, onClick = onComplete) }
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = OptikSpacing.page, end = OptikSpacing.page, bottom = OptikSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.md),
            content = content
        )
    }
}

@Composable
internal fun AreaSwitch(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange),
        horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
internal fun <T> AreaChoice(label: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ProductSegmentedChoice(options, selected, onSelect)
    }
}

internal val TextAlignmentChoices: List<Pair<DesignerTextAlignment, String>> = listOf(
    DesignerTextAlignment.START to "Sol",
    DesignerTextAlignment.CENTER to "Orta",
    DesignerTextAlignment.END to "Sağ"
)

/** Sayıyı düğmeyle veya yazarak değiştirir; sınır dışı değer yazılırken uygulanmaz. */
@Composable
internal fun AreaStepper(label: String, value: Double, min: Double, max: Double, step: Double = 1.0, onChange: (Double) -> Unit) {
    var text by remember(value) { mutableStateOf(formatAreaNumber(value)) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(OptikSpacing.xxs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        ProductBarAction(Icons.Rounded.Remove, "$label azalt", enabled = value > min) { onChange((value - step).coerceAtLeast(min)) }
        BasicTextField(
            value = text,
            onValueChange = { input ->
                text = input.take(6)
                input.replace(',', '.').toDoubleOrNull()?.let { if (it in min..max) onChange(it) }
            },
            modifier = Modifier.semantics { contentDescription = label },
            singleLine = true,
            textStyle = numeralStyle(OptikTextSize.bodyLarge).copy(
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            decorationBox = { inner ->
                Box(
                    modifier = Modifier.size(width = 60.dp, height = 40.dp).background(quietFill(), OptikShape.xs),
                    contentAlignment = Alignment.Center
                ) { inner() }
            }
        )
        ProductBarAction(Icons.Rounded.Add, "$label artır", enabled = value < max) { onChange((value + step).coerceAtMost(max)) }
    }
}

@Composable
internal fun AreaStepper(label: String, value: Int, min: Int, max: Int, onChange: (Int) -> Unit) =
    AreaStepper(label, value.toDouble(), min.toDouble(), max.toDouble()) { onChange(it.roundToInt()) }

/** Alanı sayfada adım adım taşır. */
@Composable
internal fun AreaMovePad(step: Double, onMove: (Double, Double) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
        MoveButton(Icons.AutoMirrored.Rounded.ArrowBack, "Sola taşı", Modifier.weight(1f)) { onMove(-step, 0.0) }
        MoveButton(Icons.Rounded.ArrowUpward, "Yukarı taşı", Modifier.weight(1f)) { onMove(0.0, -step) }
        MoveButton(Icons.Rounded.ArrowDownward, "Aşağı taşı", Modifier.weight(1f)) { onMove(0.0, step) }
        MoveButton(Icons.AutoMirrored.Rounded.ArrowForward, "Sağa taşı", Modifier.weight(1f)) { onMove(step, 0.0) }
    }
}

@Composable
private fun MoveButton(icon: ImageVector, description: String, modifier: Modifier, onClick: () -> Unit) {
    ProductSecondaryButton(modifier = modifier, onClick = onClick) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(20.dp))
    }
}

/** Alanın basılacağı hâli; kağıt her iki temada da beyazdır. */
@Composable
internal fun AreaPreview(document: DesignerDocument, draw: DrawScope.() -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(document.space.aspectRatio.toFloat())
            .clip(OptikShape.xs)
            .background(Color.White)
            .border(OptikBorder.hairline, MaterialTheme.colorScheme.outlineVariant, OptikShape.xs)
    ) {
        Canvas(Modifier.fillMaxSize(), onDraw = draw)
    }
}

private fun formatAreaNumber(value: Double): String =
    if (value == value.roundToInt().toDouble()) value.roundToInt().toString()
    else String.format(TurkishText.LOCALE, "%.1f", value)

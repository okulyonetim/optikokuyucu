package com.okulyonetim.optikokuyucu.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.ui.theme.OptikBorder
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import com.okulyonetim.optikokuyucu.ui.theme.OptikTheme

/** Sayfanın veya bölümün asıl düğmesi. */
@Composable
fun ProductPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) = LargeButton(text, onClick, modifier, icon, enabled, ButtonDefaults.buttonColors())

/** Kağıt okumaya götüren düğme. Hardal dolgu yalnız burada kullanılır; yazısı her zaman koyudur. */
@Composable
fun ProductHighlightButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) = LargeButton(
    text, onClick, modifier, icon, enabled,
    ButtonDefaults.buttonColors(
        containerColor = OptikTheme.colors.highlight,
        contentColor = OptikTheme.colors.onHighlight
    )
)

@Composable
private fun LargeButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    icon: ImageVector?,
    enabled: Boolean,
    colors: ButtonColors
) {
    Button(
        modifier = modifier.heightIn(min = 52.dp),
        onClick = onClick,
        enabled = enabled,
        shape = OptikShape.md,
        colors = colors,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = OptikSpacing.sm)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 10.dp).size(22.dp))
        }
        Text(text, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** İkinci derece düğme: çizgisiz, bulunduğu zeminden hafifçe ayrılan dolgu. */
@Composable
fun ProductSecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = OptikShape.sm,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = OptikSpacing.sm),
    content: @Composable RowScope.() -> Unit
) {
    Button(
        modifier = modifier.heightIn(min = 44.dp),
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        colors = ButtonDefaults.buttonColors(
            containerColor = quietFill(),
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContainerColor = quietFill()
        ),
        contentPadding = contentPadding,
        content = content
    )
}

/** Küçük seçenek (sınıf, durum, ders). Birden çok seçilebiliyorsa [multiple] seçili olana onay simgesi koyar. */
@Composable
fun ProductFilterPill(
    label: String,
    count: Int? = null,
    selected: Boolean,
    multiple: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .clip(OptikShape.pill)
            .background(if (selected) scheme.primary else restingFill())
            .selectable(
                selected = selected,
                enabled = enabled,
                role = if (multiple) Role.Checkbox else Role.RadioButton,
                onClick = onClick
            )
            .alpha(if (enabled) 1f else 0.45f)
            .height(40.dp)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (multiple && selected) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(16.dp))
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) scheme.onPrimary else scheme.onSurface,
            maxLines = 1
        )
        if (count != null) {
            Text(
                count.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

/** İki-dört seçenekten biri; hepsi aynı kutuda durur (tema, sıralama, kağıt yönü). */
@Composable
fun <T> ProductSegmentedChoice(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Row(
        modifier = modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.55f).background(quietFill(), OptikShape.md).padding(OptikSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(OptikSpacing.xs)
    ) {
        options.forEach { (value, label) ->
            val active = value == selected
            Surface(
                modifier = Modifier.weight(1f),
                shape = OptikShape.sm,
                color = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                contentColor = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            ) {
                Box(
                    modifier = Modifier
                        .selectable(selected = active, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(value) })
                        .height(40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** Uygulamadaki tek yazı alanı görünümü. Odaklanınca çizgisi kalınlaşıp marka rengini alır. */
@Composable
fun ProductTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    shape: Shape = OptikShape.md
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scheme = MaterialTheme.colorScheme
    val line by animateColorAsState(
        when {
            isError -> scheme.error
            focused -> scheme.primary
            else -> scheme.outlineVariant
        },
        label = "alan çizgisi"
    )
    val colors = TextFieldDefaults.colors(
        focusedLabelColor = scheme.primary,
        unfocusedLabelColor = scheme.onSurfaceVariant,
        unfocusedPlaceholderColor = scheme.onSurfaceVariant,
        focusedPlaceholderColor = scheme.onSurfaceVariant,
        unfocusedLeadingIconColor = scheme.onSurfaceVariant,
        focusedLeadingIconColor = scheme.primary
    )
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.defaultMinSize(minWidth = 96.dp, minHeight = 58.dp),
        enabled = enabled,
        readOnly = readOnly,
        textStyle = textStyle.copy(color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant),
        cursorBrush = SolidColor(if (isError) scheme.error else scheme.primary),
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        interactionSource = interaction,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        decorationBox = { inner ->
            TextFieldDefaults.DecorationBox(
                value = value,
                innerTextField = inner,
                enabled = enabled,
                singleLine = singleLine,
                visualTransformation = visualTransformation,
                interactionSource = interaction,
                isError = isError,
                label = label,
                placeholder = placeholder,
                leadingIcon = leadingIcon,
                trailingIcon = trailingIcon,
                prefix = prefix,
                suffix = suffix,
                supportingText = supportingText,
                shape = shape,
                colors = colors,
                container = {
                    Box(
                        Modifier
                            .background(fieldFill(), shape)
                            .border(if (focused || isError) OptikBorder.strong else OptikBorder.hairline, line, shape)
                    )
                }
            )
        }
    )
}

/** Yazı ve seçim alanlarının içi. */
@Composable
@ReadOnlyComposable
private fun fieldFill(): Color =
    if (OptikTheme.isDark) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow

/** Dokununca seçenekleri açan alan. Yazı alanıyla aynı boy ve çizgidedir; [enabled] değilse kilitli görünür. */
@Composable
fun ProductSelectField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector = Icons.Rounded.ExpandMore,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        shape = OptikShape.md,
        color = fieldFill(),
        contentColor = scheme.onSurface,
        border = BorderStroke(OptikBorder.hairline, scheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.heightIn(min = 58.dp).padding(start = OptikSpacing.lg, end = OptikSpacing.md).padding(vertical = OptikSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                Text(
                    value,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                if (enabled) icon else Icons.Rounded.Lock,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(if (enabled) 24.dp else 20.dp)
            )
        }
    }
}

@Composable
fun ProductSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        modifier = modifier.fillMaxWidth(),
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        placeholder = { Text(placeholder, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(22.dp)) },
        trailingIcon = if (value.isEmpty()) null else ({
            IconButton(onClick = { onValueChange("") }) {
                Icon(
                    Icons.Rounded.Cancel,
                    contentDescription = "Aramayı temizle",
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }),
        textStyle = MaterialTheme.typography.bodyMedium,
        shape = OptikShape.pill,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedBorderColor = Color.Transparent,
            unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
            focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            focusedLeadingIconColor = MaterialTheme.colorScheme.primary
        )
    )
}

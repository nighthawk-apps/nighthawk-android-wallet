package com.nighthawkapps.lib.android.ui.design.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.sketchBox
import com.nighthawkapps.lib.android.ui.design.sketch.under
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.FilterChip as MaterialFilterChip
import androidx.compose.material3.OutlinedButton as MaterialOutlinedButton

private val DrawnShape = RoundedCornerShape(8.dp)

/**
 * Material's button, except in the two drawn themes. Those rub a loud color in and
 * leave its edge torn, and give a quiet one an outline. Same name and parameters as
 * Material's, so a screen only changes its import.
 */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation? = ButtonDefaults.buttonElevation(),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val sketch = LocalSketch.current
    if (sketch == null) {
        MaterialButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            shape = shape,
            colors = colors,
            elevation = elevation,
            contentPadding = contentPadding,
            content = content,
        )
        return
    }
    val container = if (enabled) colors.containerColor else colors.disabledContainerColor
    val loud = enabled && isLoud(container)
    DrawnButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        lookModifier =
            if (loud) {
                Modifier.sketchBox(sketch, under = sketch.under(container), fill = container)
            } else {
                Modifier.sketchBox(sketch, line = quietEdge(enabled), under = container)
            },
        contentColor = if (enabled) colors.contentColor else colors.disabledContentColor,
        contentPadding = contentPadding,
        content = content,
    )
}

/** Material's outlined button, except in the two drawn themes, which draw the outline by hand. */
@Composable
fun OutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.outlinedShape,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    border: BorderStroke? = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val sketch = LocalSketch.current
    if (sketch == null) {
        MaterialOutlinedButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            shape = shape,
            colors = colors,
            border = border,
            contentPadding = contentPadding,
            content = content,
        )
        return
    }
    val line = if (enabled) border.solidColor() ?: MaterialTheme.colorScheme.outline else quietEdge(enabled = false)
    DrawnButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        lookModifier = Modifier.sketchBox(sketch, line = line),
        contentColor = if (enabled) colors.contentColor else colors.disabledContentColor,
        contentPadding = contentPadding,
        content = content,
    )
}

/**
 * Material's filter chip, except in the two drawn themes: a picked chip is rubbed in
 * with an outline of its bright color, the others are an outline only.
 */
@Composable
fun FilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
) {
    val sketch = LocalSketch.current
    if (sketch == null) {
        MaterialFilterChip(
            selected = selected,
            onClick = onClick,
            label = label,
            modifier = modifier,
            enabled = enabled,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
        )
        return
    }
    val colors = MaterialTheme.colorScheme
    val look =
        if (selected && enabled) {
            Modifier.sketchBox(
                sketch,
                line = chatLine(),
                under = sketch.under(colors.secondaryContainer),
                fill = colors.secondaryContainer,
            )
        } else {
            Modifier.sketchBox(sketch, line = quietEdge(enabled))
        }
    val contentColor =
        when {
            !enabled -> colors.onSurfaceVariant.copy(alpha = DISABLED)
            selected -> colors.onSecondaryContainer
            else -> colors.onSurfaceVariant
        }
    Row(
        modifier =
            modifier
                .minimumInteractiveComponentSize()
                .then(look)
                .clip(DrawnShape)
                .clickable(enabled = enabled, onClick = onClick)
                .semantics {
                    role = Role.Checkbox
                    this.selected = selected
                }.defaultMinSize(minHeight = FilterChipDefaults.Height)
                .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides contentColor,
            LocalTextStyle provides MaterialTheme.typography.labelLarge,
        ) {
            leadingIcon?.invoke()
            label()
            trailingIcon?.invoke()
        }
    }
}

@Composable
private fun DrawnButton(
    onClick: () -> Unit,
    enabled: Boolean,
    contentColor: Color,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    lookModifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    CompositionLocalProvider(
        LocalContentColor provides contentColor,
        LocalTextStyle provides MaterialTheme.typography.labelLarge,
    ) {
        Row(
            modifier =
                modifier
                    .minimumInteractiveComponentSize()
                    .then(lookModifier)
                    .clip(DrawnShape)
                    .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                    .defaultMinSize(minWidth = ButtonDefaults.MinWidth, minHeight = ButtonDefaults.MinHeight)
                    .padding(contentPadding),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** The loud colors ask for an answer: the main button, and a dangerous one. */
@Composable
private fun isLoud(color: Color): Boolean = with(MaterialTheme.colorScheme) { color == primary || color == error }

@Composable
internal fun quietEdge(enabled: Boolean): Color =
    if (enabled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant

/** The outline of what is picked in Chat. */
@Composable
private fun chatLine(): Color = com.nighthawkapps.lib.android.ui.design.theme.WalletTheme.colors.reference

internal fun BorderStroke?.solidColor(): Color? = (this?.brush as? SolidColor)?.value

private const val DISABLED = 0.38f

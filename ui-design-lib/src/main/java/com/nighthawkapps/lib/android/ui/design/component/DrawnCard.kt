package com.nighthawkapps.lib.android.ui.design.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardElevation
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.SketchLineWidth
import com.nighthawkapps.lib.android.ui.design.sketch.sketchBox
import androidx.compose.material3.AlertDialog as MaterialAlertDialog
import androidx.compose.material3.Card as MaterialCard

/**
 * A card with an outline: Material's surface, or in the two drawn themes a flat
 * ground with an uneven line around it, so that the text on it stays clean.
 */
@Composable
fun NighthawkCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    corner: Dp = 8.dp,
    color: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = contentColorFor(color),
    border: Color = MaterialTheme.colorScheme.outline,
    borderWidth: Dp = 1.dp,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    val sketch = LocalSketch.current
    val shape = RoundedCornerShape(corner)
    if (sketch == null) {
        val stroke = BorderStroke(borderWidth, border)
        if (onClick == null) {
            Surface(
                modifier = modifier,
                shape = shape,
                color = color,
                contentColor = contentColor,
                tonalElevation = tonalElevation,
                shadowElevation = shadowElevation,
                border = stroke,
                content = content,
            )
        } else {
            Surface(
                onClick = onClick,
                modifier = modifier,
                shape = shape,
                color = color,
                contentColor = contentColor,
                tonalElevation = tonalElevation,
                shadowElevation = shadowElevation,
                border = stroke,
                content = content,
            )
        }
        return
    }
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Box(
            modifier =
                modifier
                    .sketchBox(
                        sketch = sketch,
                        line = border,
                        under = color,
                        corner = corner,
                        width = SketchLineWidth * borderWidth.value,
                    ).clip(shape)
                    .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
            propagateMinConstraints = true,
        ) {
            content()
        }
    }
}

/** Material's card, or in the two drawn themes the same ground with an uneven line around it. */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    shape: Shape = CardDefaults.shape,
    colors: CardColors = CardDefaults.cardColors(),
    elevation: CardElevation = CardDefaults.cardElevation(),
    content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalSketch.current == null) {
        MaterialCard(modifier = modifier, shape = shape, colors = colors, elevation = elevation, content = content)
    } else {
        NighthawkCard(
            modifier = modifier,
            corner = 12.dp,
            color = colors.containerColor,
            contentColor = colors.contentColor,
        ) {
            Column(content = content)
        }
    }
}

/** Material's dialog, with a drawn outline in the two drawn themes. */
@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    val sketch = LocalSketch.current
    val ground = AlertDialogDefaults.containerColor
    MaterialAlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier =
            if (sketch == null) {
                modifier
            } else {
                modifier.sketchBox(sketch, line = MaterialTheme.colorScheme.outline, under = ground, corner = 14.dp)
            },
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        containerColor = if (sketch == null) ground else Color.Transparent,
        properties = properties,
    )
}

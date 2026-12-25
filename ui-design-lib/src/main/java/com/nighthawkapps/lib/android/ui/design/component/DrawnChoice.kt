package com.nighthawkapps.lib.android.ui.design.component

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.dotShape
import com.nighthawkapps.lib.android.ui.design.sketch.drawSketchFill
import com.nighthawkapps.lib.android.ui.design.sketch.drawSketchLine
import com.nighthawkapps.lib.android.ui.design.sketch.ringLine
import com.nighthawkapps.lib.android.ui.design.sketch.sketchBox
import com.nighthawkapps.lib.android.ui.design.sketch.straightLine
import com.nighthawkapps.lib.android.ui.design.sketch.under
import androidx.compose.material3.Checkbox as MaterialCheckbox
import androidx.compose.material3.RadioButton as MaterialRadioButton
import androidx.compose.material3.Switch as MaterialSwitch

private const val PICK_MILLIS = 160

/** Material's radio button, or in the two drawn themes a ring with a filled dot. */
@Composable
fun RadioButton(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val sketch = LocalSketch.current
    if (sketch == null) {
        MaterialRadioButton(selected = selected, onClick = onClick, modifier = modifier, enabled = enabled)
        return
    }
    val color =
        when {
            !enabled -> MaterialTheme.colorScheme.outlineVariant
            selected -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    val dot by animateFloatAsState(if (selected) 1f else 0f, tween(PICK_MILLIS), label = "picked")
    val press =
        if (onClick != null) {
            Modifier
                .minimumInteractiveComponentSize()
                .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
        } else {
            Modifier
        }
    Canvas(
        modifier =
            modifier
                .then(press)
                .wrapContentSize(Alignment.Center)
                .padding(2.dp)
                .requiredSize(20.dp),
    ) {
        val unit = density
        drawSketchLine(sketch, sketch.ringLine(center, 9 * unit, unit), color, 2 * unit)
        if (dot > 0f) drawSketchFill(sketch, sketch.dotShape(center, 5 * unit * dot), color, under = color)
    }
}

/** Material's checkbox, or in the two drawn themes a box with a tick. */
@Composable
fun Checkbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    uncheckedColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val sketch = LocalSketch.current
    if (sketch == null) {
        MaterialCheckbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
            colors = CheckboxDefaults.colors(uncheckedColor = uncheckedColor),
        )
        return
    }
    val scheme = MaterialTheme.colorScheme
    val color =
        when {
            !enabled -> scheme.outlineVariant
            checked -> scheme.primary
            else -> uncheckedColor
        }
    val press =
        if (onCheckedChange != null) {
            Modifier
                .minimumInteractiveComponentSize()
                .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
        } else {
            Modifier
        }
    Box(
        modifier =
            modifier
                .then(press)
                .wrapContentSize(Alignment.Center)
                .padding(2.dp)
                .requiredSize(20.dp)
                .sketchBox(sketch, line = color, corner = 3.dp)
                .drawWithCache {
                    val down = sketch.straightLine(at(0.22f, 0.52f), at(0.44f, 0.74f), density / 2, salt = 1)
                    val up = sketch.straightLine(at(0.42f, 0.76f), at(0.88f, 0.1f), density / 2, salt = 2)
                    onDrawBehind {
                        if (checked) {
                            drawSketchLine(sketch, down, color, 2.4.dp.toPx())
                            drawSketchLine(sketch, up, color, 2.4.dp.toPx())
                        }
                    }
                },
    )
}

private fun CacheDrawScope.at(
    x: Float,
    y: Float,
) = Offset(size.width * x, size.height * y)

/** Material's switch, or in the two drawn themes a drawn track with a dot that fills when it is on. */
@Composable
fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val sketch = LocalSketch.current
    if (sketch == null) {
        MaterialSwitch(checked = checked, onCheckedChange = onCheckedChange, modifier = modifier, enabled = enabled)
        return
    }
    val scheme = MaterialTheme.colorScheme
    val on = checked && enabled
    val thumb by animateDpAsState(if (checked) 36.dp else 16.dp, tween(PICK_MILLIS), label = "switch")
    val thumbColor =
        when {
            !enabled -> scheme.outline
            checked -> scheme.onPrimary
            else -> scheme.onSurfaceVariant
        }
    val press =
        if (onCheckedChange != null) {
            Modifier
                .minimumInteractiveComponentSize()
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
        } else {
            Modifier
        }
    val track =
        if (on) {
            Modifier.sketchBox(sketch, under = sketch.under(scheme.primary), fill = scheme.primary, corner = 16.dp)
        } else {
            Modifier.sketchBox(
                sketch = sketch,
                line = if (enabled) scheme.onSurfaceVariant else scheme.outlineVariant,
                corner = 16.dp,
            )
        }
    Canvas(
        modifier =
            modifier
                .then(press)
                .wrapContentSize(Alignment.Center)
                .requiredSize(width = 52.dp, height = 32.dp)
                .then(track),
    ) {
        val radius = (if (checked) 11.dp else 8.dp).toPx()
        val x = if (layoutDirection == LayoutDirection.Rtl) size.width - thumb.toPx() else thumb.toPx()
        drawSketchFill(sketch, sketch.dotShape(Offset(x, center.y), radius), thumbColor, under = thumbColor)
    }
}

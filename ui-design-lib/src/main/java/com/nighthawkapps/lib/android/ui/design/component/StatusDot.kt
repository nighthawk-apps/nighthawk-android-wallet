package com.nighthawkapps.lib.android.ui.design.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.dotShape
import com.nighthawkapps.lib.android.ui.design.sketch.drawSketchFill
import com.nighthawkapps.lib.android.ui.design.sketch.drawSketchLine
import com.nighthawkapps.lib.android.ui.design.sketch.ringLine

/** A drawn dot has room for a ring around it from this size. */
private val RingFrom = 12.dp

/** The dot that says how a connection is. The two drawn themes put a ring around a large one. */
@Composable
fun StatusDot(
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val sketch = LocalSketch.current
    if (sketch == null) {
        Surface(modifier = modifier.size(size), shape = CircleShape, color = color) { Box {} }
        return
    }
    Canvas(modifier.size(size)) {
        val radius = this.size.minDimension / 2
        if (size < RingFrom) {
            drawSketchFill(sketch, sketch.dotShape(center, radius), color, under = color)
        } else {
            drawSketchFill(sketch, sketch.dotShape(center, radius * 0.72f), color, under = color)
            drawSketchLine(sketch, sketch.ringLine(center, radius * 1.22f, density), color, 1.4.dp.toPx())
        }
    }
}

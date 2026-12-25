@file:Suppress("MagicNumber", "LongParameterList")

package com.nighthawkapps.lib.android.ui.screen.dao.view

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoTally
import com.nighthawkapps.lib.android.ui.design.sketch.Sketch
import com.nighthawkapps.lib.android.ui.design.sketch.dotShape
import com.nighthawkapps.lib.android.ui.design.sketch.drawSketchFill
import com.nighthawkapps.lib.android.ui.design.sketch.drawSketchLine
import com.nighthawkapps.lib.android.ui.design.sketch.ringLine
import com.nighthawkapps.lib.android.ui.design.sketch.straightLine
import com.nighthawkapps.lib.android.ui.screen.dao.model.hasVotes

/** The same line with two strokes: yes is thick, no is thin, so they differ without color too. */
@Composable
internal fun DrawnVoteBar(
    sketch: Sketch,
    tally: DarkfiDaoTally,
    track: Color,
    yes: Color,
    no: Color,
    mark: Color,
) {
    Canvas(modifier = Modifier.fillMaxWidth().height(16.dp)) {
        scale(scaleX = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, scaleY = 1f) {
            val thick = 8.dp.toPx()
            val from = thick / 2
            val to = size.width - thick / 2

            fun line(
                a: Float,
                b: Float,
            ) = sketch.straightLine(Offset(a, center.y), Offset(b, center.y), density)
            drawSketchLine(sketch, line(from, to), track, 3.dp.toPx())
            if (tally.hasVotes) {
                val split = from + (to - from) * tally.yesPercent.toFloat() / 100f
                if (split < to) drawSketchLine(sketch, line(split, to), no, 4.dp.toPx())
                if (split > from) drawSketchLine(sketch, line(from, split), yes, thick)
            }
            val needed = size.width * tally.neededPercent.toFloat() / 100f
            val notch = sketch.straightLine(Offset(needed, 0f), Offset(needed, size.height), density)
            drawSketchLine(sketch, notch, mark, 3.dp.toPx())
        }
    }
}

internal fun DrawScope.drawPathLine(
    sketch: Sketch,
    from: Offset,
    to: Offset,
    color: Color,
) = drawSketchLine(sketch, sketch.straightLine(from, to, density), color, 2.dp.toPx())

/** A tick for a step that is over, a ring with a dot for the current one, a ring for one to come. */
internal fun DrawScope.drawPathStep(
    sketch: Sketch,
    done: Boolean,
    now: Boolean,
    ink: Color,
    ground: Color,
) {
    val unit = density
    drawCircle(ground, radius = 9 * unit)
    if (done) {
        val tick = Offset(center.x - 1.5f * unit, center.y + 5 * unit)
        drawSketchLine(sketch, sketch.straightLine(Offset(center.x - 6 * unit, center.y), tick, unit), ink, 2.4f * unit)
        drawSketchLine(sketch, sketch.straightLine(tick, center + Offset(6 * unit, -5 * unit), unit), ink, 2.4f * unit)
        return
    }
    drawSketchLine(sketch, sketch.ringLine(center, 7 * unit, unit), ink, 1.8f * unit)
    if (now) drawSketchFill(sketch, sketch.dotShape(center, 3.6f * unit), ink, under = ink)
}

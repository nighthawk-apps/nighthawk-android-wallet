@file:Suppress("MagicNumber")

package com.nighthawkapps.lib.android.ui.design.sketch

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The usual width of a drawn outline. */
val SketchLineWidth = 1.6.dp

/**
 * Draws a box behind the content. Paths are made once per size and kept, so
 * scrolling draws them again without building them again.
 *
 * @param line outline color, or unspecified for none
 * @param under flat ground of the box, always covers
 * @param fill color rubbed over [under]
 */
fun Modifier.sketchBox(
    sketch: Sketch,
    line: Color = Color.Unspecified,
    under: Color = Color.Unspecified,
    fill: Color = Color.Unspecified,
    texture: SketchFill = SketchFill.DENSE,
    corner: Dp = 8.dp,
    width: Dp = SketchLineWidth,
    salt: Int = 0,
): Modifier =
    drawWithCache {
        val unit = density
        val inset = width.toPx() / 2
        val shape =
            if (under != Color.Unspecified || fill != Color.Unspecified) {
                sketch.boxShape(size, corner.toPx(), unit, if (line == Color.Unspecified) 0f else inset, salt)
            } else {
                null
            }
        val outline =
            if (line != Color.Unspecified) sketch.boxLine(size, corner.toPx(), unit, inset, salt) else null
        onDrawBehind {
            shape?.let { drawSketchFill(sketch, it, fill, under, texture) }
            outline?.let { drawSketchLine(sketch, it, line, width.toPx()) }
        }
    }

/** Where a drawn line sits in its box. */
enum class SketchEdge { TOP, CENTER, BOTTOM, START }

/** Draws one line along an edge of the content, like a divider or the top of a tab bar. */
fun Modifier.sketchRule(
    sketch: Sketch,
    color: Color,
    edge: SketchEdge = SketchEdge.CENTER,
    width: Dp = 1.4.dp,
    salt: Int = 0,
): Modifier =
    drawWithCache {
        val y =
            when (edge) {
                SketchEdge.TOP -> 0f
                SketchEdge.BOTTOM -> size.height
                else -> size.height / 2
            }
        val line =
            if (edge == SketchEdge.START) {
                sketch.straightLine(Offset(0f, 0f), Offset(0f, size.height), density, salt)
            } else {
                sketch.straightLine(Offset(0f, y), Offset(size.width, y), density, salt)
            }
        onDrawBehind { drawSketchLine(sketch, line, color, width.toPx()) }
    }

/** The short, thick stroke that marks the open tab, along the top of a bar or the side of a rail. */
fun Modifier.sketchMark(
    sketch: Sketch,
    color: Color,
    edge: SketchEdge,
    fraction: Float = 0.6f,
    width: Dp = 4.dp,
): Modifier =
    drawWithCache {
        val line =
            if (edge == SketchEdge.START) {
                val margin = size.height * (1 - fraction) / 2
                val x = width.toPx() / 2
                sketch.straightLine(Offset(x, margin), Offset(x, size.height - margin), density)
            } else {
                val margin = size.width * (1 - fraction) / 2
                sketch.straightLine(Offset(margin, 0f), Offset(size.width - margin, 0f), density)
            }
        onDrawBehind { drawSketchLine(sketch, line, color, width.toPx()) }
    }

/** A ring around the content, like the one around a person's initial. */
fun Modifier.sketchRing(
    sketch: Sketch,
    color: Color,
    width: Dp = SketchLineWidth,
): Modifier =
    drawWithCache {
        val ring = sketch.ringLine(size.center, (size.minDimension - width.toPx()) / 2, density)
        onDrawBehind { drawSketchLine(sketch, ring, color, width.toPx()) }
    }

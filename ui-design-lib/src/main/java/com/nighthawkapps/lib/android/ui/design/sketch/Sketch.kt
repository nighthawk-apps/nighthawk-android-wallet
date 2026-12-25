@file:Suppress("MagicNumber", "TooManyFunctions", "LongParameterList")

package com.nighthawkapps.lib.android.ui.design.sketch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.imageResource
import com.nighthawkapps.lib.android.ui.design.R
import com.nighthawkapps.lib.android.ui.design.theme.AppThemeVariant
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * The drawn look of two themes: Cyberpunk is neon chalk on a blackboard, Paper is
 * colored pencil on paper. Null in every other theme, which then draws its plain
 * Material shapes.
 *
 * There is one drawing rule. A path gets a small, seeded wobble and is stroked
 * twice, through one tile of grain. A fill is the same tile over a flat, slightly
 * deeper shade, so that words never sit on a hole.
 */
@Immutable
class Sketch internal constructor(
    val chalk: Boolean,
    /** Null when the phone asks for more contrast: lines are then straight and solid. */
    internal val tiles: Tiles?,
) {
    /** True when the phone asks for more contrast. Drawings and grain stay away. */
    val plain: Boolean get() = tiles == null

    @Immutable
    internal class Tiles(
        grain: ImageBitmap,
        fill: ImageBitmap,
        hatch: ImageBitmap,
    ) {
        val grain = tileBrush(grain)
        val fill = tileBrush(fill)
        val hatch = tileBrush(hatch)
    }
}

/** The flat shade under a rubbed-in [color]: a little deeper for chalk, a little lighter for pencil. */
fun Sketch.under(color: Color): Color =
    when {
        chalk -> lerp(color, Color.Black, 0.14f)
        color.luminance() > 0.4f -> lerp(color, Color.White, 0.28f)
        else -> lerp(color, Color.White, 0.06f)
    }

/** How a filled shape is rubbed in: dense like a solid button, or hatched with the ground showing. */
enum class SketchFill { DENSE, HATCH }

@Suppress("CompositionLocalAllowlist")
val LocalSketch = staticCompositionLocalOf<Sketch?> { null }

@Composable
internal fun rememberSketch(
    variant: AppThemeVariant,
    moreContrast: Boolean,
): Sketch? {
    val chalk = variant == AppThemeVariant.CYBERPUNK
    if (!chalk && variant != AppThemeVariant.PAPER) return null
    if (moreContrast) return remember(chalk) { Sketch(chalk, tiles = null) }
    val grain = ImageBitmap.imageResource(if (chalk) R.drawable.sketch_chalk_grain else R.drawable.sketch_pencil_grain)
    val fill = ImageBitmap.imageResource(if (chalk) R.drawable.sketch_chalk_fill else R.drawable.sketch_pencil_fill)
    val hatch = ImageBitmap.imageResource(if (chalk) R.drawable.sketch_chalk_hatch else R.drawable.sketch_pencil_hatch)
    return remember(chalk, grain, fill, hatch) { Sketch(chalk, Sketch.Tiles(grain, fill, hatch)) }
}

internal fun tileBrush(tile: ImageBitmap) = ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))

/** One drawn line: the path and the second, thinner pass over it. */
@Immutable
class SketchLine internal constructor(
    internal val first: Path,
    internal val second: Path?,
)

/** A seed that stays the same for a shape of one size, so a line doesn't move when the screen redraws. */
internal fun seedOf(
    size: Size,
    salt: Int,
): Random = Random(size.width.roundToInt() * 31 + size.height.roundToInt() * 17 + salt)

/** The outline of a box, [inset] px inside [size]. [unit] is one dp in px. */
fun Sketch.boxLine(
    size: Size,
    corner: Float,
    unit: Float,
    inset: Float = 0f,
    salt: Int = 0,
): SketchLine {
    val box = Size(max(size.width - inset * 2, 1f), max(size.height - inset * 2, 1f))
    val origin = Offset(inset, inset)
    val radius = min(corner, min(box.width, box.height) / 2)
    if (plain) return SketchLine(plainBox(box, radius, origin), null)
    val random = seedOf(size, salt)
    return SketchLine(
        boxPoints(box, radius, 14 * unit).wobble(random, 0.55f * unit, 9 * unit).toPath(origin),
        boxPoints(box, radius, 9 * unit).wobble(random, 0.7f * unit, 9 * unit).toPath(origin),
    )
}

/** The closed shape that a fill covers. */
fun Sketch.boxShape(
    size: Size,
    corner: Float,
    unit: Float,
    inset: Float = 0f,
    salt: Int = 0,
): Path {
    val box = Size(max(size.width - inset * 2, 1f), max(size.height - inset * 2, 1f))
    val radius = min(corner, min(box.width, box.height) / 2)
    val origin = Offset(inset, inset)
    if (plain) return plainBox(box, radius, origin)
    val points = boxPoints(box, radius, 0f).wobble(seedOf(size, salt + 1), 0.6f * unit, 9 * unit)
    return points.toPath(origin).apply { close() }
}

/** A line from [from] to [to], like a divider. */
fun Sketch.straightLine(
    from: Offset,
    to: Offset,
    unit: Float,
    salt: Int = 0,
): SketchLine {
    if (plain) return SketchLine(listOf(from, to).toPath(), null)
    val random = seedOf(Size(to.x - from.x, to.y - from.y), salt)
    val long = Offset(to.x - from.x, to.y - from.y)
    val length = max(hypot(long.x, long.y), 1f)
    val along = Offset(long.x / length, long.y / length)
    val loose = Offset(along.x * 4 * unit, along.y * 4 * unit)
    return SketchLine(
        listOf(from + loose * random.nextFloat(), to - loose * random.nextFloat())
            .wobble(random, 0.45f * unit, 14 * unit)
            .toPath(),
        listOf(from + loose * random.nextFloat() * 2f, to - loose * random.nextFloat() * 2f)
            .wobble(random, 0.6f * unit, 14 * unit)
            .toPath(),
    )
}

/** A line through all [points], like a tick or a scribble. */
fun Sketch.looseLine(
    points: List<Offset>,
    unit: Float,
    salt: Int = 0,
): SketchLine {
    if (plain) return SketchLine(points.toPath(), null)
    val random = Random(salt * 6151 + points.size)
    return SketchLine(
        points.wobble(random, 0.5f * unit, 9 * unit).toPath(),
        points.wobble(random, 0.8f * unit, 9 * unit).toPath(),
    )
}

/** A ring that runs a little past its own start, the way a hand closes a circle. */
fun Sketch.ringLine(
    center: Offset,
    radius: Float,
    unit: Float,
    salt: Int = 0,
): SketchLine {
    val random = Random(salt * 7919 + radius.roundToInt())
    val start = if (plain) 0f else random.nextFloat() * 360f
    val sweep = if (plain) 360f else 384f
    val points =
        List(RING_POINTS + 1) { i ->
            val angle = (start + i * sweep / RING_POINTS) * PI.toFloat() / 180
            val loose = if (plain) 0f else (random.nextFloat() - 0.5f) * 0.6f * unit
            Offset(center.x + (radius + loose) * cos(angle), center.y + (radius + loose) * sin(angle))
        }
    return SketchLine(points.toPath(), null)
}

/** The filled dot of a picked choice, not quite round. */
fun Sketch.dotShape(
    center: Offset,
    radius: Float,
    salt: Int = 0,
): Path {
    val random = Random(salt * 104_729 + radius.roundToInt())
    val points =
        List(DOT_POINTS) { i ->
            val angle = i * 2 * PI.toFloat() / DOT_POINTS
            val r = radius * if (plain) 1f else 1 + (random.nextFloat() - 0.5f) * 0.1f
            Offset(center.x + r * cos(angle), center.y + r * sin(angle))
        }
    val path = Path()
    path.moveTo(points[0].x, points[0].y)
    for (i in points.indices) {
        val a = points[(i + DOT_POINTS - 1) % DOT_POINTS]
        val b = points[i]
        val c = points[(i + 1) % DOT_POINTS]
        val d = points[(i + 2) % DOT_POINTS]
        path.curve(a, b, c, d)
    }
    path.close()
    return path
}

/** Strokes a [line] through the grain. The second pass is thinner and a little lighter. */
fun DrawScope.drawSketchLine(
    sketch: Sketch,
    line: SketchLine,
    color: Color,
    width: Float,
) {
    val grain = sketch.tiles?.grain
    val tint = ColorFilter.tint(color)
    if (grain == null) {
        drawPath(line.first, color, style = roundStroke(width))
        return
    }
    drawPath(line.first, grain, style = roundStroke(width), colorFilter = tint)
    line.second?.let {
        val thinner = roundStroke(width * SECOND_PASS_WIDTH)
        drawPath(it, grain, alpha = SECOND_PASS_ALPHA, style = thinner, colorFilter = tint)
    }
}

/** One short dab, a little tilted, like the marks of the sync timeline. */
fun DrawScope.drawSketchDab(
    sketch: Sketch,
    center: Offset,
    length: Float,
    width: Float,
    color: Color,
    alpha: Float = 1f,
) {
    val reach = Offset(length / 2, -width * 0.14f)
    val grain = sketch.tiles?.grain
    if (grain == null) {
        drawLine(color, center - reach, center + reach, width, StrokeCap.Round, alpha = alpha)
    } else {
        drawLine(
            brush = grain,
            start = center - reach,
            end = center + reach,
            strokeWidth = width,
            cap = StrokeCap.Round,
            alpha = alpha,
            colorFilter = ColorFilter.tint(color),
        )
    }
}

/** Part of a ring through the grain, [from] and [sweep] in degrees, like the marks of a dial. */
fun DrawScope.drawSketchArc(
    sketch: Sketch,
    color: Color,
    center: Offset,
    radius: Float,
    width: Float,
    from: Float,
    sweep: Float,
) {
    val corner = center - Offset(radius, radius)
    val box = Size(2 * radius, 2 * radius)
    // A flat, lighter arc under the grain keeps a share readable where the grain is thin.
    drawArc(color, from, sweep, false, corner, box, alpha = if (sketch.plain) 1f else 0.5f, style = Stroke(width))
    val grain = sketch.tiles?.grain ?: return
    drawArc(grain, from, sweep, false, corner, box, style = Stroke(width), colorFilter = ColorFilter.tint(color))
}

/** Fills a shape: [under] is flat and always covers, [color] is rubbed over it. */
fun DrawScope.drawSketchFill(
    sketch: Sketch,
    shape: Path,
    color: Color,
    under: Color = Color.Unspecified,
    fill: SketchFill = SketchFill.DENSE,
) {
    if (under != Color.Unspecified) drawPath(shape, under)
    if (color == Color.Unspecified) return
    val tiles = sketch.tiles
    if (tiles == null) {
        // Without grain a hatched shape would be a full one, so its ground stays.
        if (fill == SketchFill.DENSE) drawPath(shape, color)
        return
    }
    val brush = if (fill == SketchFill.DENSE) tiles.fill else tiles.hatch
    drawPath(shape, brush, colorFilter = ColorFilter.tint(color))
}

private fun roundStroke(width: Float) = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun plainBox(
    size: Size,
    radius: Float,
    origin: Offset,
) = Path().apply { addRoundRect(RoundRect(Rect(origin, size), CornerRadius(radius))) }

/** The corners of a rounded box, from a third of the top side around to a little past the start. */
private fun boxPoints(
    size: Size,
    radius: Float,
    over: Float,
): List<Offset> =
    buildList {
        fun corner(
            x: Float,
            y: Float,
            from: Float,
        ) {
            for (i in 0..4) {
                val angle = (from + i * 22.5f) * PI.toFloat() / 180
                add(Offset(x + radius * cos(angle), y + radius * sin(angle)))
            }
        }
        val start = size.width * 0.3f
        add(Offset(start, 0f))
        corner(size.width - radius, radius, -90f)
        corner(size.width - radius, size.height - radius, 0f)
        corner(radius, size.height - radius, 90f)
        corner(radius, radius, 180f)
        add(Offset(start + over, 0f))
    }

/** Adds a slow drift of at most a pixel or two: each step keeps most of the last one. */
private fun List<Offset>.wobble(
    random: Random,
    amount: Float,
    step: Float,
): List<Offset> {
    val dense =
        buildList {
            for (i in 0 until this@wobble.lastIndex) {
                val a = this@wobble[i]
                val b = this@wobble[i + 1]
                val parts = max(1, (hypot(b.x - a.x, b.y - a.y) / step).roundToInt())
                for (k in 0 until parts) {
                    add(Offset(a.x + (b.x - a.x) * k / parts, a.y + (b.y - a.y) * k / parts))
                }
            }
            add(this@wobble.last())
        }
    var x = 0f
    var y = 0f
    return dense.map {
        x = x * 0.72f + (random.nextFloat() - 0.5f) * amount * 1.5f
        y = y * 0.72f + (random.nextFloat() - 0.5f) * amount * 1.5f
        Offset(it.x + x, it.y + y)
    }
}

/** A smooth curve through all points. */
private fun List<Offset>.toPath(origin: Offset = Offset.Zero): Path {
    val path = Path()
    if (isEmpty()) return path
    path.moveTo(origin.x + first().x, origin.y + first().y)
    for (i in 0 until lastIndex) {
        path.curve(
            origin + this[max(i - 1, 0)],
            origin + this[i],
            origin + this[i + 1],
            origin + this[min(i + 2, lastIndex)],
        )
    }
    return path
}

private fun Path.curve(
    a: Offset,
    b: Offset,
    c: Offset,
    d: Offset,
) = cubicTo(
    b.x + (c.x - a.x) / 6,
    b.y + (c.y - a.y) / 6,
    c.x - (d.x - b.x) / 6,
    c.y - (d.y - b.y) / 6,
    c.x,
    c.y,
)

private const val RING_POINTS = 20
private const val DOT_POINTS = 9
private const val SECOND_PASS_WIDTH = 0.6f
private const val SECOND_PASS_ALPHA = 0.7f

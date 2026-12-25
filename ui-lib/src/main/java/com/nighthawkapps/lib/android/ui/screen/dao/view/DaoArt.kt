package com.nighthawkapps.lib.android.ui.screen.dao.view

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoTally
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.Sketch
import com.nighthawkapps.lib.android.ui.design.sketch.drawSketchArc
import com.nighthawkapps.lib.android.ui.design.sketch.drawSketchLine
import com.nighthawkapps.lib.android.ui.design.sketch.ringLine
import com.nighthawkapps.lib.android.ui.design.sketch.straightLine
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoClockMarks
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoProposalPhase
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoStanding
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoStarSign
import com.nighthawkapps.lib.android.ui.screen.dao.model.LAST_PATH_STEP
import com.nighthawkapps.lib.android.ui.screen.dao.model.hasVotes
import com.nighthawkapps.lib.android.ui.screen.dao.model.pathStep
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The constellation computed from a DAO's id. */
@Composable
internal fun StarSignArt(
    bullaB58: String,
    size: Dp = 52.dp,
) {
    val sketch = LocalSketch.current
    val sign = remember(bullaB58) { DaoStarSign.of(bullaB58) }
    val sky = MaterialTheme.colorScheme.background
    val rim = WalletTheme.colors.divider
    val line = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
    val star = MaterialTheme.colorScheme.primary
    val bright = WalletTheme.colors.onBackgroundHeader
    Canvas(modifier = Modifier.size(size)) {
        val unit = this.size.minDimension
        val at = sign.stars.map { Offset((it.x * unit).toFloat(), (it.y * unit).toFloat()) }
        if (sketch == null) {
            drawCircle(sky)
            drawCircle(rim, radius = (unit - 1.dp.toPx()) / 2, style = Stroke(1.dp.toPx()))
            sign.lines.forEach { (from, to) -> drawLine(line, at[from], at[to], strokeWidth = unit * 0.015f) }
        } else {
            drawCircle(sky, radius = unit / 2 - 1.dp.toPx())
            drawSketchLine(sketch, sketch.ringLine(center, unit / 2 - 1.dp.toPx(), density), rim, 1.4.dp.toPx())
            sign.lines.forEachIndexed { index, (from, to) ->
                drawSketchLine(sketch, sketch.straightLine(at[from], at[to], density, index), line, 1.2.dp.toPx())
            }
        }
        at.forEachIndexed { index, center ->
            if (index == sign.bright) {
                drawCircle(star.copy(alpha = 0.35f), radius = unit * 0.1f, center = center)
                drawCircle(bright, radius = unit * 0.055f, center = center)
            } else {
                drawCircle(star, radius = unit * 0.035f, center = center)
            }
        }
    }
}

/** The vote as one line: yes from the start, no from the end, and the pass mark. */
@Composable
internal fun VoteBar(tally: DarkfiDaoTally) {
    val track = WalletTheme.colors.divider
    val alpha = if (tally.turnoutPercent < FULL) DIM else 1f
    val yes = MaterialTheme.colorScheme.primary.copy(alpha = alpha)
    val no = WalletTheme.colors.secondaryTitleText.copy(alpha = alpha * 0.55f)
    val mark = WalletTheme.colors.onBackgroundHeader
    val sketch = LocalSketch.current
    if (sketch != null) {
        DrawnVoteBar(sketch, tally, track, yes, no, mark)
        return
    }
    Canvas(modifier = Modifier.fillMaxWidth().height(16.dp)) {
        scale(scaleX = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, scaleY = 1f) {
            val thick = 8.dp.toPx()
            val top = (size.height - thick) / 2
            val round = CornerRadius(thick / 2)
            drawRoundRect(track, Offset(0f, top), Size(size.width, thick), round)
            if (tally.hasVotes) {
                val split = size.width * tally.yesPercent.toFloat() / FULL
                drawRoundRect(no, Offset(split, top), Size(size.width - split, thick), round)
                drawRoundRect(yes, Offset(0f, top), Size(split, thick), round)
            }
            val needed = size.width * tally.neededPercent.toFloat() / FULL
            drawLine(mark, Offset(needed, 0f), Offset(needed, size.height), strokeWidth = 2.dp.toPx())
        }
    }
}

/**
 * The vote dial. Outer marks: voting time left, one for each 4-hour window.
 * Inner ring: the yes share, with a notch where the proposal passes. It stays
 * dim until the quorum is reached, because until then the share decides nothing.
 */
@Composable
internal fun VoteDial(
    phase: DaoProposalPhase,
    tally: DarkfiDaoTally?,
    durationWindows: Long,
) {
    val clock = DaoClockMarks.of(durationWindows, phase)
    val colors =
        DialColors(
            track = WalletTheme.colors.divider,
            time = WalletTheme.colors.flowOmr,
            share = MaterialTheme.colorScheme.primary,
            notch = WalletTheme.colors.onBackgroundHeader,
            sketch = LocalSketch.current,
        )
    val share = tally?.takeIf { it.hasVotes }?.let { percentText(it.yesPercent) }
    val label = dialLabel(phase, tally)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(184.dp).clearAndSetSemantics { contentDescription = label },
    ) {
        Canvas(modifier = Modifier.size(184.dp)) {
            drawClock(clock, colors)
            drawShare(tally, colors)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = share?.let { "$it%" } ?: "–",
                style = MaterialTheme.typography.headlineMedium,
                color = WalletTheme.colors.onBackgroundHeader,
            )
            tally?.let {
                Text(
                    text = "/ ${percentText(it.neededPercent)}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = WalletTheme.colors.secondaryTitleText,
                )
            }
        }
    }
}

@Composable
private fun dialLabel(
    phase: DaoProposalPhase,
    tally: DarkfiDaoTally?,
): String {
    val standing = standingText(DaoStanding.of(phase, tally), tally)
    if (tally == null || !tally.hasVotes) return standing
    val share =
        stringResource(R.string.ns_dao_vote_share, percentText(tally.yesPercent), percentText(tally.neededPercent))
    return "$share. $standing"
}

private data class DialColors(
    val track: Color,
    val time: Color,
    val share: Color,
    val notch: Color,
    val sketch: Sketch?,
)

private fun DrawScope.drawClock(
    clock: DaoClockMarks,
    colors: DialColors,
) {
    val step = CIRCLE / clock.marks
    val gap = if (clock.marks == 1) 0f else minOf(MAX_GAP, step / GAP_SHARE)
    repeat(clock.marks) { index ->
        // Time runs out clockwise: the marks that are left end at the top.
        val lit = index >= clock.marks - clock.left
        val color = if (lit) colors.time else colors.track
        ring(color, clockBand, index * step + gap / 2, step - gap, colors.sketch)
    }
}

private fun DrawScope.drawShare(
    tally: DarkfiDaoTally?,
    colors: DialColors,
) {
    ring(colors.track, shareBand, 0f, CIRCLE, colors.sketch)
    if (tally == null) return
    if (tally.hasVotes) {
        val color = colors.share.copy(alpha = if (tally.turnoutPercent < FULL) DIM else 1f)
        ring(color, shareBand, 0f, tally.yesPercent.toFloat() / FULL * CIRCLE, colors.sketch)
    }
    val turn = tally.neededPercent / FULL * 2 * PI

    fun at(radius: Dp) = center + Offset((sin(turn) * radius.toPx()).toFloat(), (-cos(turn) * radius.toPx()).toFloat())
    drawLine(
        color = colors.notch,
        start = at((SHARE_RADIUS - SHARE_WIDTH).dp),
        end = at((SHARE_RADIUS + SHARE_WIDTH).dp),
        strokeWidth = 3.dp.toPx(),
        cap = StrokeCap.Round,
    )
}

private class Band(
    val radius: Dp,
    val width: Dp,
)

/** An arc of [sweep] degrees, [from] degrees clockwise from the top. */
private fun DrawScope.ring(
    color: Color,
    band: Band,
    from: Float,
    sweep: Float,
    sketch: Sketch?,
) {
    val r = band.radius.toPx()
    if (sketch != null) {
        drawSketchArc(sketch, color, center, r, band.width.toPx(), from - QUARTER, sweep)
        return
    }
    drawArc(
        color = color,
        startAngle = from - QUARTER,
        sweepAngle = sweep,
        useCenter = false,
        topLeft = center - Offset(r, r),
        size = Size(2 * r, 2 * r),
        style = Stroke(band.width.toPx()),
    )
}

/** Proposed, voting, result, paid. */
@Composable
internal fun ProposalPath(
    phase: DaoProposalPhase,
    tally: DarkfiDaoTally?,
) {
    val at = phase.pathStep
    val lost = DaoStanding.of(phase, tally) == DaoStanding.Failed
    val steps =
        listOf(
            R.string.ns_dao_step_proposed,
            R.string.ns_dao_voting,
            R.string.ns_dao_step_result,
            R.string.ns_dao_phase_paid,
        )
    Row(modifier = Modifier.fillMaxWidth()) {
        steps.forEachIndexed { index, title ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f).semantics(mergeDescendants = true) { selected = index == at },
            ) {
                PathDot(index, at, lost)
                Text(
                    text = stringResource(title),
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    color =
                        if (index == at) {
                            WalletTheme.colors.onBackgroundHeader
                        } else {
                            WalletTheme.colors.secondaryTitleText
                        },
                )
            }
        }
    }
}

@Composable
private fun PathDot(
    index: Int,
    at: Int,
    lost: Boolean,
) {
    val off = WalletTheme.colors.divider
    val on = MaterialTheme.colorScheme.primary
    val muted = WalletTheme.colors.secondaryTitleText
    val sketch = LocalSketch.current
    val background = MaterialTheme.colorScheme.background
    val card = MaterialTheme.colorScheme.surface
    Canvas(modifier = Modifier.fillMaxWidth().height(20.dp)) {
        scale(scaleX = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, scaleY = 1f) {
            val thick = 2.dp.toPx()
            val left = Offset(0f, center.y)
            val right = Offset(size.width, center.y)
            if (sketch != null) {
                if (index > 0) drawPathLine(sketch, left, center, if (index <= at) on else off)
                if (index < LAST_PATH_STEP) drawPathLine(sketch, center, right, if (index < at) on else off)
                val ink =
                    when {
                        index > at -> off
                        index == at && lost -> muted
                        else -> on
                    }
                drawPathStep(sketch, done = index < at, now = index == at, ink = ink, ground = card)
                return@scale
            }
            if (index > 0) drawLine(if (index <= at) on else off, left, center, thick)
            if (index < LAST_PATH_STEP) drawLine(if (index < at) on else off, center, right, thick)
            val reached = if (index == at && lost) muted else on
            if (index == at && !lost) drawCircle(on.copy(alpha = 0.3f), radius = 10.dp.toPx())
            if (index <= at) {
                drawCircle(reached, radius = 6.dp.toPx())
            } else {
                drawCircle(background, radius = 6.dp.toPx())
                drawCircle(off, radius = 5.dp.toPx(), style = Stroke(thick))
            }
        }
    }
}

private const val FULL = 100f
private const val DIM = 0.45f
private const val CIRCLE = 360f
private const val QUARTER = 90f
private const val MAX_GAP = 5.8f
private const val GAP_SHARE = 4f
private const val CLOCK_RADIUS = 85
private const val CLOCK_WIDTH = 6
private const val SHARE_RADIUS = 67
private const val SHARE_WIDTH = 11
private val clockBand = Band(CLOCK_RADIUS.dp, CLOCK_WIDTH.dp)
private val shareBand = Band(SHARE_RADIUS.dp, SHARE_WIDTH.dp)

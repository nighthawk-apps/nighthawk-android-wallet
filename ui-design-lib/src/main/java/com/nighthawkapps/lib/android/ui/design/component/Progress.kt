@file:Suppress("ktlint:standard:filename")

package com.nighthawkapps.lib.android.ui.design.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.spackle.model.Progress
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.drawSketchLine
import com.nighthawkapps.lib.android.ui.design.sketch.straightLine
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import androidx.compose.material3.LinearProgressIndicator as MaterialLinearProgressIndicator

// Eventually rename to GradientLinearProgressIndicator
@Composable
fun PinkProgress(
    progress: Progress,
    modifier: Modifier = Modifier
) {
    // Needs custom implementation to apply gradient
    LinearProgressIndicator(
        progress = { progress.percent() },
        modifier = modifier,
        color = WalletTheme.colors.progressStart,
        trackColor = WalletTheme.colors.progressBackground,
    )
}

/** Material's bar, or in the two drawn themes a thin line that a thick one runs along. */
@Composable
fun LinearProgressIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = ProgressIndicatorDefaults.linearColor,
    trackColor: Color = ProgressIndicatorDefaults.linearTrackColor,
) {
    val sketch = LocalSketch.current
    if (sketch == null) {
        MaterialLinearProgressIndicator(
            progress = progress,
            modifier = modifier,
            color = color,
            trackColor = trackColor,
        )
        return
    }
    val quiet = quietEdge(enabled = true)
    Box(
        modifier =
            modifier
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress().coerceIn(0f, 1f), 0f..1f) }
                .width(DrawnBarWidth)
                .height(DrawnBarHeight)
                .drawWithCache {
                    val y = size.height / 2
                    val track = sketch.straightLine(Offset(0f, y), Offset(size.width, y), density)
                    onDrawBehind {
                        drawSketchLine(sketch, track, quiet, 1.4.dp.toPx())
                        val done = size.width * progress().coerceIn(0f, 1f)
                        if (done > 0f) {
                            val line = sketch.straightLine(Offset(0f, y), Offset(done, y), density, salt = 1)
                            drawSketchLine(sketch, line, color, 4.dp.toPx())
                        }
                    }
                },
    )
}

private val DrawnBarWidth = 240.dp
private val DrawnBarHeight = 6.dp

private fun Progress.percent() = (current.value + 1.toFloat()) / (last.value + 1).toFloat()

package com.nighthawkapps.lib.android.ui.sketch

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.painterResource
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.sketch.Sketch

/**
 * The wing that carries a payment. It waits while the trail is drawn, stays when
 * the payment is sent, and drops when it failed. The text beside it says the same,
 * so it has no description. With animations off, the trail is there at once.
 */
@Composable
fun PaymentArt(
    sketch: Sketch,
    phase: PaymentPhase,
    modifier: Modifier = Modifier,
) {
    val chalk = sketch.chalk
    Box(modifier.aspectRatio(ART_RATIO)) {
        if (phase == PaymentPhase.FAILED) {
            Drawing(if (chalk) R.drawable.sketch_failed_chalk else R.drawable.sketch_failed_pencil)
        } else {
            val drawn = if (phase == PaymentPhase.SENDING) redrawn() else drawnOnce()
            Drawing(
                if (chalk) R.drawable.sketch_trail_chalk else R.drawable.sketch_trail_pencil,
                Modifier.drawWithContent {
                    clipRect(right = size.width * drawn.value) { this@drawWithContent.drawContent() }
                },
            )
            Drawing(if (chalk) R.drawable.sketch_wing_chalk else R.drawable.sketch_wing_pencil)
        }
    }
}

/** Two wings that pass each other, for a chat with nobody in it yet. */
@Composable
fun EmptyChatArt(
    sketch: Sketch,
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(if (sketch.chalk) R.drawable.sketch_empty_chalk else R.drawable.sketch_empty_pencil),
        contentDescription = null,
        modifier = modifier,
    )
}

@Composable
private fun Drawing(
    id: Int,
    modifier: Modifier = Modifier,
) {
    Image(painter = painterResource(id), contentDescription = null, modifier = modifier.fillMaxSize())
}

@Composable
private fun drawnOnce(): State<Float> {
    val drawn = remember { Animatable(0f) }
    LaunchedEffect(Unit) { drawn.animateTo(1f, tween(ONCE_MS, easing = FastOutSlowInEasing)) }
    return drawn.asState()
}

@Composable
private fun redrawn(): State<Float> =
    rememberInfiniteTransition(label = "sending").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec =
            infiniteRepeatable(
                keyframes {
                    durationMillis = AGAIN_MS
                    0f at 0 using FastOutSlowInEasing
                    1f at AGAIN_MS - HOLD_MS
                },
                RepeatMode.Restart,
            ),
        label = "trail",
    )

private const val ART_RATIO = 8f / 7f
private const val ONCE_MS = 700
private const val AGAIN_MS = 1800
private const val HOLD_MS = 270

package com.nighthawkapps.lib.android.ui.splash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.component.LinearProgressIndicator
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.sketchBox
import kotlinx.coroutines.delay

/**
 * Says that Nym or Tor is still connecting. Going on without it is offered only once the wait looks
 * stuck or has failed, and only if [onSkip] is given: the user may have blocked direct connections.
 */
@Composable
internal fun RouteNotice(
    route: RouteBootstrap,
    startedAtMs: Long,
    onRetry: () -> Unit,
    onSkip: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val label = route.labelRes ?: return
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(route) {
        while (route.isPending && !route.isFailed) {
            nowMs = System.currentTimeMillis()
            delay(TICK_MS)
        }
    }
    val elapsedMs = NymSplashProgress.elapsedSeconds(startedAtMs, nowMs) * MS_PER_SECOND
    val sketch = LocalSketch.current
    val ground = MaterialTheme.colorScheme.surfaceVariant
    Surface(
        modifier =
            if (sketch == null) {
                modifier
            } else {
                modifier.sketchBox(sketch, line = MaterialTheme.colorScheme.outline, under = ground, corner = 16.dp)
            },
        color = if (sketch == null) ground else Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = if (sketch == null) 4.dp else 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(label),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            if (route.isNym && !route.isFailed) {
                LinearProgressIndicator(
                    progress = { NymSplashProgress.fraction(elapsedMs, ready = false) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (route.isFailed) {
                TextButton(onClick = onRetry) { Text(stringResource(R.string.ns_chat_retry)) }
            }
            if (onSkip != null && NymSplashProgress.showContinueWithout(elapsedMs, route.isFailed)) {
                TextButton(onClick = onSkip) {
                    Text(
                        stringResource(
                            if (route.isNym) {
                                R.string.splash_nym_continue_without
                            } else {
                                R.string.splash_tor_continue_without
                            },
                        ),
                    )
                }
            }
        }
    }
}

private const val TICK_MS = 500L
private const val MS_PER_SECOND = 1_000L

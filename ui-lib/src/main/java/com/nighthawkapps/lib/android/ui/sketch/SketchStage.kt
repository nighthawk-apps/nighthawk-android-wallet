package com.nighthawkapps.lib.android.ui.sketch

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.Sketch

/** The street drawing behind a screen: in full, or faint so that a screen can be read over it. */
enum class SketchScene { STREET, FAINT_STREET }

/**
 * What the ground behind all screens shows. A screen asks for the street with
 * [ShowSketchScene]. The activity draws it, because only the activity reaches
 * under the status and gesture bars.
 */
@Stable
class SketchStage {
    private val asked = mutableStateListOf<Pair<Any, SketchScene>>()

    val scene: SketchScene? get() = asked.lastOrNull()?.second

    internal fun ask(
        who: Any,
        scene: SketchScene,
    ) {
        asked.add(who to scene)
    }

    internal fun leave(who: Any) {
        asked.removeAll { it.first === who }
    }
}

@Suppress("CompositionLocalAllowlist")
val LocalSketchStage = staticCompositionLocalOf<SketchStage?> { null }

/** Shows [scene] for as long as this is on screen. Does nothing outside the drawn themes. */
@Composable
fun ShowSketchScene(scene: SketchScene) {
    val stage = LocalSketchStage.current ?: return
    if (scene == SketchScene.FAINT_STREET && !STREET_BEHIND_WALLET) return
    DisposableEffect(stage, scene) {
        val who = Any()
        stage.ask(who, scene)
        onDispose { stage.leave(who) }
    }
}

/** The street over the plain ground. High contrast leaves it out. */
@Composable
fun SketchStreet(
    stage: SketchStage,
    modifier: Modifier = Modifier,
) {
    val sketch = LocalSketch.current ?: return
    if (sketch.plain) return
    Crossfade(targetState = stage.scene, modifier = modifier.fillMaxSize(), label = "street") { scene ->
        when (scene) {
            SketchScene.STREET -> {
                Street(sketch)
            }

            SketchScene.FAINT_STREET -> {
                FaintStreet(sketch)
            }

            null -> {}
        }
    }
}

@Composable
private fun Street(sketch: Sketch) {
    val street = if (sketch.chalk) R.drawable.sketch_street_chalk else R.drawable.sketch_street_pencil
    Image(
        painter = painterResource(street),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = streetPlace,
        modifier = Modifier.fillMaxSize(),
    )
}

/** Phones show it from the top. A wide window skips the empty sky, so that the sun is in it. */
private val streetPlace =
    Alignment { size, space, _ ->
        val sky = if (space.width > space.height) (size.height * SKY).toInt() else 0
        IntOffset((space.width - size.width) / 2, -sky)
    }

@Composable
private fun FaintStreet(sketch: Sketch) {
    Image(
        painter =
            painterResource(
                if (sketch.chalk) R.drawable.sketch_street_home_chalk else R.drawable.sketch_street_home_pencil,
            ),
        contentDescription = null,
        alignment = Alignment.TopStart,
        modifier =
            Modifier
                .fillMaxHeight(FAINT_HEIGHT)
                .aspectRatio(1f, matchHeightConstraintsFirst = true)
                .graphicsLayer { alpha = FAINT }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(FADE_FROM to Color.Black, 1f to Color.Transparent),
                        blendMode = BlendMode.DstIn,
                    )
                },
    )
}

/** Set this to false to keep the ground behind the wallet plain. */
private const val STREET_BEHIND_WALLET = true
private const val FAINT = 0.15f
private const val FAINT_HEIGHT = 0.46f
private const val SKY = 0.1f
private const val FADE_FROM = 0.55f

package com.nighthawkapps.lib.android.ui.design.sketch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntSize
import com.nighthawkapps.lib.android.ui.design.R

/**
 * The blackboard or the sheet that a drawn theme paints under every screen. A
 * full-screen dialog has its own window, so it paints this again under its content.
 */
@Composable
fun SketchGround(
    sketch: Sketch,
    modifier: Modifier = Modifier,
) {
    val base = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
    if (sketch.plain) {
        Box(base)
    } else if (sketch.chalk) {
        val board = ImageBitmap.imageResource(R.drawable.sketch_chalk_board)
        val dust = ImageBitmap.imageResource(R.drawable.sketch_chalk_dust)
        val dustBrush = remember(dust) { tileBrush(dust) }
        Box(
            base.drawBehind {
                drawImage(board, dstSize = IntSize(size.width.toInt() + 1, size.height.toInt() + 1))
                drawRect(dustBrush)
            },
        )
    } else {
        val paper = ImageBitmap.imageResource(R.drawable.sketch_pencil_paper)
        val paperBrush = remember(paper) { tileBrush(paper) }
        Box(base.drawBehind { drawRect(paperBrush) })
    }
}

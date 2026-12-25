package com.nighthawkapps.lib.android.ui.sketch

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.drawSketchLine
import com.nighthawkapps.lib.android.ui.design.sketch.looseLine
import com.nighthawkapps.lib.android.ui.design.sketch.sketchBox
import com.nighthawkapps.lib.android.ui.design.theme.AppThemeVariant
import com.nighthawkapps.lib.android.ui.design.theme.StatusInk
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme

/**
 * Four strokes on the ground of a drawn theme, under its name in the theme list.
 * Only the two drawn themes show them, for themselves and for each other.
 */
@Composable
fun ThemeSwatch(variant: AppThemeVariant?) {
    if (LocalSketch.current == null) return
    if (variant != AppThemeVariant.PAPER && variant != AppThemeVariant.CYBERPUNK) return
    WalletTheme(themeVariant = variant) {
        val sketch = LocalSketch.current ?: return@WalletTheme
        val inks = StatusInk.on(MaterialTheme.colorScheme.background)
        val colors =
            listOf(MaterialTheme.colorScheme.primary, WalletTheme.colors.flowDecrypt, inks.success, inks.warning)
        Box(
            Modifier
                .padding(top = 8.dp)
                .width(144.dp)
                .height(22.dp)
                .sketchBox(
                    sketch = sketch,
                    line = MaterialTheme.colorScheme.outline,
                    under = MaterialTheme.colorScheme.background,
                    corner = 4.dp,
                ).drawWithCache {
                    val unit = density
                    val step = size.width / colors.size
                    val lines =
                        colors.indices.map { i ->
                            val left = i * step + step / 2 - 12 * unit
                            val low = size.height / 2 + 4.5f * unit
                            val high = size.height / 2 - 4.5f * unit
                            sketch.looseLine(
                                listOf(
                                    Offset(left, low),
                                    Offset(left + 9 * unit, high),
                                    Offset(left + 13 * unit, low),
                                    Offset(left + 24 * unit, high),
                                ),
                                unit = unit,
                                salt = i,
                            )
                        }
                    onDrawBehind {
                        lines.forEachIndexed { i, line -> drawSketchLine(sketch, line, colors[i], 2.6f * unit) }
                    }
                },
        )
    }
}

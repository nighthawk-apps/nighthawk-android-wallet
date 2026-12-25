package com.nighthawkapps.lib.android.ui.design.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.sketchRule
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import androidx.compose.material3.HorizontalDivider as MaterialHorizontalDivider

@Preview
@Composable
fun PreviewMaxWidthDivider() {
    WalletTheme(darkTheme = true) {
        Surface {
            MaxWidthHorizontalDivider()
        }
    }
}

@Composable
fun MaxWidthHorizontalDivider(
    thickness: Dp = 1.dp,
    color: Color = WalletTheme.colors.divider
) {
    HorizontalDivider(modifier = Modifier.fillMaxWidth(), thickness = thickness, color = color)
}

/** Material's divider, or one uneven line in the two drawn themes. */
@Composable
fun HorizontalDivider(
    modifier: Modifier = Modifier,
    thickness: Dp = 1.dp,
    color: Color = WalletTheme.colors.divider
) {
    val sketch = LocalSketch.current
    if (sketch == null) {
        MaterialHorizontalDivider(modifier = modifier, thickness = thickness, color = color)
    } else {
        Box(modifier.fillMaxWidth().height(thickness).sketchRule(sketch, color))
    }
}

@file:Suppress("MagicNumber")

package com.nighthawkapps.lib.android.ui.design.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.theme.internal.Chalk
import com.nighthawkapps.lib.android.ui.design.theme.internal.Pencil

/**
 * The colors of the names in Chat for the two drawn themes, in the order that desktop
 * has them. Each reads on the ground, on a card and on a message.
 */
object NickInk {
    internal val chalk =
        listOf(
            Chalk.magenta,
            Color(0xFF8FB8FF),
            Chalk.green,
            Chalk.amber,
            Chalk.violet,
            Color(0xFFFF9BA4),
            Color(0xFF7FE6D0),
            Color(0xFFD9DEE5),
        )

    internal val pencil =
        listOf(
            Pencil.magenta,
            Color(0xFF1F4FB8),
            Pencil.green,
            Pencil.amber,
            Pencil.violet,
            Pencil.red,
            Color(0xFF0B625C),
            Color(0xFF3E4650),
        )

    /** Null in the plain themes, which keep the colors that Chat brings along. */
    @Composable
    fun current(): List<Color>? = LocalSketch.current?.let { if (it.chalk) chalk else pencil }
}

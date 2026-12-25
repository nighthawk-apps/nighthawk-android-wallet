package com.nighthawkapps.lib.android.ui.sketch

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch

/**
 * The same icon with a slightly uneven edge in the two drawn themes, and [id]
 * itself everywhere else, or when there is no uneven one.
 */
@Composable
@DrawableRes
fun sketchIcon(
    @DrawableRes id: Int,
): Int {
    val sketch = LocalSketch.current
    return if (sketch == null || sketch.plain) id else handCut[id] ?: id
}

private val handCut =
    mapOf(
        R.drawable.ic_icon_chat to R.drawable.ic_sketch_chat,
        R.drawable.ic_icon_wallet to R.drawable.ic_sketch_wallet,
        R.drawable.ic_icon_transfer to R.drawable.ic_sketch_transfer,
        R.drawable.ic_icon_dao_hub to R.drawable.ic_sketch_dao_hub,
        R.drawable.ic_icon_settings to R.drawable.ic_sketch_settings,
        R.drawable.ic_icon_scan_qr to R.drawable.ic_sketch_scan_qr,
        R.drawable.ic_qr_scan to R.drawable.ic_sketch_qr_scan,
        R.drawable.ic_icon_downloading to R.drawable.ic_sketch_downloading,
        R.drawable.ic_icon_left_swipe to R.drawable.ic_sketch_left_swipe,
        R.drawable.ic_arrow_right to R.drawable.ic_sketch_arrow_right,
        R.drawable.ic_lock to R.drawable.ic_sketch_lock,
    )

package com.nighthawkapps.lib.android.ui.screen.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration

/** Centers a long form on a wide window. Phones keep the full width. */
@Composable
internal fun NighthawkReadableColumn(content: @Composable () -> Unit) {
    val wide = LocalConfiguration.current.screenWidthDp >= NighthawkCompanionWidth.value.toInt()
    if (!wide) {
        content()
        return
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(
            modifier =
                Modifier
                    .widthIn(max = NighthawkReadableColumnWidth)
                    .fillMaxHeight(),
        ) {
            content()
        }
    }
}

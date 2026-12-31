package com.nighthawkapps.lib.android.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Layout facts for a form Column. A vertically scrolling parent measures children
 * with an unbounded max height, so [androidx.compose.foundation.layout.weight]
 * on a child of that parent throws [IllegalStateException].
 */
internal data class FormColumnLayout(
    val parentScrollsVertically: Boolean,
    val childUsesWeight: Boolean,
) {
    /** Weight is legal only when the parent Column has a bounded height. */
    val isSafe: Boolean
        get() = !(parentScrollsVertically && childUsesWeight)
}

/**
 * Scrollable body of a bounded [Column]. Weight sits on this child of the
 * non-scrolling parent; the scrolling content itself must not use weight.
 */
@Composable
internal fun ColumnScope.WeightedScrollColumn(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        content = content,
    )
}

package com.nighthawkapps.lib.android.ui.design.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.sketchBox

private val HudShape = RoundedCornerShape(8.dp)

/**
 * Charcoal glass HUD frame — DarkFi-like density, Nighthawk Stealth tokens
 * (surface + outline so Light/Midnight stay honest).
 */
@Composable
fun NighthawkHudPanel(
    modifier: Modifier = Modifier,
    connectedGlow: Boolean = false,
    compact: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val border = MaterialTheme.colorScheme.outline
    val sketch = LocalSketch.current
    val glow = if (connectedGlow) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else Color.Transparent
    val frame =
        if (sketch == null) {
            Modifier
                .shadow(if (connectedGlow) 8.dp else 0.dp, HudShape, ambientColor = glow, spotColor = glow)
                .border(BorderStroke(1.dp, border), HudShape)
        } else {
            // A line can't glow, so a connected panel has an accent outline instead.
            Modifier.sketchBox(
                sketch,
                line = if (connectedGlow) MaterialTheme.colorScheme.primary else border,
                under = MaterialTheme.colorScheme.surface,
            )
        }
    Surface(
        modifier = modifier.then(frame).testTag(CommonTag.HUD_PANEL),
        shape = HudShape,
        color = if (sketch == null) MaterialTheme.colorScheme.surface else Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier.padding(if (compact) 4.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 8.dp),
            content = content,
        )
    }
}

@Composable
fun PeerSlotRow(
    slotIndex: Int,
    label: String,
    connected: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = if (compact) 28.dp else 44.dp)
                .testTag("${CommonTag.HUD_PEER_SLOT}$slotIndex"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(8.dp)
                    .background(
                        color =
                            if (connected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline
                            },
                        shape = CircleShape,
                    ),
        )
        Text(
            text = slotIndex.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 4.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color =
                if (connected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun TransportSegment(
    options: List<String>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
) {
    val sketch = LocalSketch.current
    val outline = MaterialTheme.colorScheme.outline
    val frame =
        if (sketch == null) {
            Modifier.border(BorderStroke(1.dp, outline), HudShape)
        } else {
            Modifier.sketchBox(sketch, line = outline)
        }
    val rowModifier =
        modifier
            .then(if (compact) Modifier else Modifier.fillMaxWidth())
            .then(frame)
            .testTag(CommonTag.HUD_TRANSPORT)
    Row(modifier = rowModifier) {
        options.forEachIndexed { index, label ->
            TransportChip(
                label = label,
                selected = index == selectedIndex,
                enabled = enabled,
                compact = compact,
                onClick = { onSelectIndex(index) },
                modifier = if (compact) Modifier else Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun TransportSegment(
    torSelected: Boolean,
    tcpLabel: String,
    torLabel: String,
    onSelectTor: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
) {
    TransportSegment(
        options = listOf(tcpLabel, torLabel),
        selectedIndex = if (torSelected) 1 else 0,
        onSelectIndex = { idx -> onSelectTor(idx == 1) },
        modifier = modifier,
        enabled = enabled,
        compact = compact,
    )
}

@Composable
private fun TransportChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val sketch = LocalSketch.current
    val primary = MaterialTheme.colorScheme.primary
    val picked =
        when {
            !selected -> Modifier.background(Color.Transparent)
            sketch == null -> Modifier.background(primary.copy(alpha = 0.18f))
            else -> Modifier.sketchBox(sketch, line = primary)
        }
    Box(
        modifier =
            modifier
                .then(picked)
                .clickable(enabled = enabled, onClick = onClick)
                .semantics {
                    role = Role.Tab
                    this.selected = selected
                }.heightIn(min = if (compact) 22.dp else 44.dp)
                .padding(
                    horizontal = if (compact) 8.dp else 12.dp,
                    vertical = if (compact) 2.dp else 10.dp,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
            color =
                if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
        )
    }
}

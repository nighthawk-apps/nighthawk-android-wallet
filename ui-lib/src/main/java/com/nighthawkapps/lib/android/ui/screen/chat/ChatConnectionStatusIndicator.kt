@file:Suppress("MagicNumber")

package com.nighthawkapps.lib.android.ui.screen.chat

import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatConnectionState
import com.nighthawkapps.lib.android.sdk.chat.EmbeddedDarkircNodeStatus
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.component.StatusDot
import com.nighthawkapps.lib.android.ui.design.theme.StatusInk

@Composable
fun ChatConnectionStatusIndicator(
    ircState: DarkfiChatConnectionState,
    modifier: Modifier = Modifier,
    size: Dp = 12.dp,
) {
    val label = stringResource(chatIrcStatusContentDescriptionRes(ircState))
    StatusDot(
        color = chatIrcStatusColor(ircState),
        size = size,
        modifier = modifier.semantics { contentDescription = label },
    )
}

@Composable
fun EmbeddedDarkircNodeStatusIndicator(
    nodeStatus: EmbeddedDarkircNodeStatus,
    modifier: Modifier = Modifier,
    size: Dp = 12.dp,
) {
    val label = stringResource(embeddedNodeStatusTextRes(nodeStatus))
    StatusDot(
        color = embeddedNodeStatusColor(nodeStatus),
        size = size,
        modifier = modifier.semantics { contentDescription = label },
    )
}

@Composable
fun chatIrcStatusColor(state: DarkfiChatConnectionState): Color {
    val ink = StatusInk.on(MaterialTheme.colorScheme.background)
    return when (state) {
        DarkfiChatConnectionState.ConnectedDirect,
        DarkfiChatConnectionState.ConnectedViaTor,
        DarkfiChatConnectionState.ConnectedViaNym,
        -> ink.success

        DarkfiChatConnectionState.Connecting,
        DarkfiChatConnectionState.Degraded,
        -> ink.warning

        DarkfiChatConnectionState.Disconnected,
        DarkfiChatConnectionState.Error,
        -> ink.danger
    }
}

@Composable
fun embeddedNodeStatusColor(status: EmbeddedDarkircNodeStatus): Color {
    val ink = StatusInk.on(MaterialTheme.colorScheme.background)
    return when (status) {
        EmbeddedDarkircNodeStatus.Running -> ink.success

        EmbeddedDarkircNodeStatus.Starting -> ink.warning

        EmbeddedDarkircNodeStatus.NotUsed -> Color(0xFF7A8694)

        EmbeddedDarkircNodeStatus.Failed,
        -> ink.danger
    }
}

private fun chatIrcStatusContentDescriptionRes(state: DarkfiChatConnectionState): Int =
    when (state) {
        DarkfiChatConnectionState.Disconnected -> R.string.ns_chat_status_irc_disconnected
        DarkfiChatConnectionState.Connecting -> R.string.ns_chat_status_irc_connecting
        DarkfiChatConnectionState.ConnectedDirect -> R.string.ns_chat_status_irc_connected_direct
        DarkfiChatConnectionState.ConnectedViaTor -> R.string.ns_chat_status_irc_connected_tor
        DarkfiChatConnectionState.ConnectedViaNym -> R.string.ns_chat_status_irc_connected_nym
        DarkfiChatConnectionState.Degraded -> R.string.ns_chat_status_irc_degraded
        DarkfiChatConnectionState.Error -> R.string.ns_chat_status_irc_error
    }

internal fun embeddedNodeStatusTextRes(status: EmbeddedDarkircNodeStatus): Int =
    when (status) {
        EmbeddedDarkircNodeStatus.NotUsed -> R.string.ns_chat_status_node_not_used
        EmbeddedDarkircNodeStatus.Starting -> R.string.ns_chat_status_node_starting
        EmbeddedDarkircNodeStatus.Running -> R.string.ns_chat_status_node_running
        EmbeddedDarkircNodeStatus.Failed -> R.string.ns_chat_status_node_failed
    }

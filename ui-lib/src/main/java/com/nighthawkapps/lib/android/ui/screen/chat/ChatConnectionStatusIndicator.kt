@file:Suppress("MagicNumber")

package com.nighthawkapps.lib.android.ui.screen.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.nighthawkapps.lib.android.ui.design.theme.StatusInk

@Composable
fun ChatConnectionStatusIndicator(
    ircState: DarkfiChatConnectionState,
    modifier: Modifier = Modifier,
    size: Dp = 12.dp,
) {
    val label = stringResource(chatIrcStatusContentDescriptionRes(ircState))
    Surface(
        modifier =
            modifier
                .size(size)
                .semantics { contentDescription = label },
        shape = CircleShape,
        color = chatIrcStatusColor(ircState),
    ) {
        Box {}
    }
}

@Composable
fun EmbeddedDarkircNodeStatusIndicator(
    nodeStatus: EmbeddedDarkircNodeStatus,
    modifier: Modifier = Modifier,
    size: Dp = 12.dp,
) {
    val label = stringResource(embeddedNodeStatusContentDescriptionRes(nodeStatus))
    Surface(
        modifier =
            modifier
                .size(size)
                .semantics { contentDescription = label },
        shape = CircleShape,
        color = embeddedNodeStatusColor(nodeStatus),
    ) {
        Box {}
    }
}

@Composable
fun chatIrcStatusColor(state: DarkfiChatConnectionState): Color {
    val light = StatusInk.lightSurface(MaterialTheme.colorScheme.background)
    return when (state) {
        DarkfiChatConnectionState.ConnectedDirect,
        DarkfiChatConnectionState.ConnectedViaTor,
        DarkfiChatConnectionState.ConnectedViaNym,
        -> StatusInk.success(light)

        DarkfiChatConnectionState.Connecting,
        DarkfiChatConnectionState.Degraded,
        -> StatusInk.warning(light)

        DarkfiChatConnectionState.Disconnected,
        DarkfiChatConnectionState.Error,
        -> StatusInk.danger(light)
    }
}

@Composable
fun embeddedNodeStatusColor(status: EmbeddedDarkircNodeStatus): Color {
    val light = StatusInk.lightSurface(MaterialTheme.colorScheme.background)
    return when (status) {
        EmbeddedDarkircNodeStatus.Running -> StatusInk.success(light)

        EmbeddedDarkircNodeStatus.Starting -> StatusInk.warning(light)

        EmbeddedDarkircNodeStatus.NotUsed -> Color(0xFF7A8694)

        EmbeddedDarkircNodeStatus.MissingBinary,
        EmbeddedDarkircNodeStatus.Failed,
        -> StatusInk.danger(light)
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

private fun embeddedNodeStatusContentDescriptionRes(status: EmbeddedDarkircNodeStatus): Int =
    when (status) {
        EmbeddedDarkircNodeStatus.NotUsed -> R.string.ns_chat_status_node_not_used
        EmbeddedDarkircNodeStatus.Starting -> R.string.ns_chat_status_node_starting
        EmbeddedDarkircNodeStatus.Running -> R.string.ns_chat_status_node_running
        EmbeddedDarkircNodeStatus.MissingBinary -> R.string.ns_chat_status_node_missing_binary
        EmbeddedDarkircNodeStatus.Failed -> R.string.ns_chat_status_node_failed
    }

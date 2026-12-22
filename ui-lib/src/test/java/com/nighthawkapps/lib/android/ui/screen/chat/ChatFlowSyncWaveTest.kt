package com.nighthawkapps.lib.android.ui.screen.chat

import com.nighthawkapps.lib.android.sdk.chat.ChatText
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatConnectionState
import com.nighthawkapps.lib.android.sdk.chat.EmbeddedDarkircNodeStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatFlowSyncWaveTest {
    @Test
    fun wave_showsWhileStartingOrConnecting() {
        assertTrue(
            shouldShowChatFlowSyncWave(DarkfiChatConnectionState.Disconnected, EmbeddedDarkircNodeStatus.Starting),
        )
        assertTrue(
            shouldShowChatFlowSyncWave(DarkfiChatConnectionState.Connecting, EmbeddedDarkircNodeStatus.Running),
        )
        assertTrue(
            shouldShowChatFlowSyncWave(DarkfiChatConnectionState.Connecting, EmbeddedDarkircNodeStatus.NotUsed),
        )
    }

    @Test
    fun wave_hidesWhenConnectedIdleOrFailed() {
        assertFalse(
            shouldShowChatFlowSyncWave(DarkfiChatConnectionState.ConnectedViaNym, EmbeddedDarkircNodeStatus.Running),
        )
        assertFalse(
            shouldShowChatFlowSyncWave(DarkfiChatConnectionState.Disconnected, EmbeddedDarkircNodeStatus.NotUsed),
        )
        assertFalse(shouldShowChatFlowSyncWave(DarkfiChatConnectionState.Error, EmbeddedDarkircNodeStatus.Running))
        assertFalse(
            shouldShowChatFlowSyncWave(DarkfiChatConnectionState.Connecting, EmbeddedDarkircNodeStatus.Failed),
        )
    }

    @Test
    fun startupCaption_isHonest() {
        assertEquals(ChatText.STATUS_STARTING, chatStartupCaption(EmbeddedDarkircNodeStatus.Starting))
        assertEquals(ChatText.STATUS_CONNECTING, chatStartupCaption(EmbeddedDarkircNodeStatus.Running))
    }

    @Test
    fun progress_movesOnlyWithMessagesOrPeers() {
        val idle = chatFlowProgress(messageCount = 0, connectedPeerSlots = 0, meshPeers = 0)
        assertEquals(0L, idle)
        assertTrue(chatFlowProgress(messageCount = 0, connectedPeerSlots = 1, meshPeers = 0) > idle)
        assertTrue(chatFlowProgress(messageCount = 3, connectedPeerSlots = 0, meshPeers = 0) > idle)
        assertTrue(chatFlowProgress(messageCount = 0, connectedPeerSlots = 0, meshPeers = 2) > idle)
    }
}

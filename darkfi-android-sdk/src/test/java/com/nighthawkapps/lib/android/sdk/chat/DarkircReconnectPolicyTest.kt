package com.nighthawkapps.lib.android.sdk.chat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DarkircReconnectPolicyTest {
    @Test
    fun nudgeOnIntervalOnly() {
        assertFalse(DarkircReconnectPolicy.shouldNudgePeers(0))
        assertFalse(DarkircReconnectPolicy.shouldNudgePeers(19))
        assertTrue(DarkircReconnectPolicy.shouldNudgePeers(20))
        assertFalse(DarkircReconnectPolicy.shouldNudgePeers(21))
        assertTrue(DarkircReconnectPolicy.shouldNudgePeers(40))
    }

    @Test
    fun benignPhasesNeverRequestReconnectWhileDaemonAlive() {
        for (phase in listOf("static_sync", "syncing_dag", "loading_history", "connected")) {
            assertTrue("Expected benign phase: $phase", DarkircReconnectPolicy.isBenignPhase(phase))
            assertFalse(
                "Benign phase $phase must not tear down readJob when Disconnected",
                DarkircReconnectPolicy.shouldRequestReconnect(
                    chatState = DarkfiChatConnectionState.Disconnected,
                    daemonStatus = "running",
                    phase = phase,
                ),
            )
            assertFalse(
                "Benign phase $phase must not tear down readJob when Connecting",
                DarkircReconnectPolicy.shouldRequestReconnect(
                    chatState = DarkfiChatConnectionState.Connecting,
                    daemonStatus = "starting",
                    phase = phase,
                ),
            )
        }
        assertFalse(DarkircReconnectPolicy.isBenignPhase("starting"))
        assertFalse(DarkircReconnectPolicy.isBenignPhase("waiting_for_peers"))
    }

    @Test
    fun deadDaemonAlwaysRequestsReconnect() {
        assertTrue(
            DarkircReconnectPolicy.shouldRequestReconnect(
                chatState = DarkfiChatConnectionState.ConnectedDirect,
                daemonStatus = "not_running",
                phase = "connected",
            ),
        )
        assertTrue(
            DarkircReconnectPolicy.shouldRequestReconnect(
                chatState = DarkfiChatConnectionState.Connecting,
                daemonStatus = "failed",
                phase = "starting",
            ),
        )
    }

    @Test
    fun stalledOrStartingPhaseAlwaysRequestsReconnect() {
        assertTrue(DarkircReconnectPolicy.phaseStalled("waiting_for_peers"))
        assertTrue(
            DarkircReconnectPolicy.shouldRequestReconnect(
                chatState = DarkfiChatConnectionState.Connecting,
                daemonStatus = "running",
                phase = "waiting_for_peers",
            ),
        )
        assertTrue(
            DarkircReconnectPolicy.shouldRequestReconnect(
                chatState = DarkfiChatConnectionState.Connecting,
                daemonStatus = "starting",
                phase = "starting",
            ),
        )
    }
}

package com.nighthawkapps.lib.android.sdk.chat

import com.nighthawkapps.lib.uniffi.blackhawk.DarkircTransport

/**
 * User-facing copy for native `darkirc_connection_phase` values.
 * Keep technical diagnostics out of the main chat surface.
 */
object DarkircPhaseLabels {
    fun progressMessage(
        phase: String,
        transport: DarkircTransport? = null,
    ): String? =
        when (phase) {
            "connected" -> null

            "starting" -> "Starting DarkIRC…"

            "waiting_for_peers" -> "Waiting for peers…"

            "static_sync" -> "Syncing network graph…"

            "syncing_dag" -> "Syncing messages…"

            "loading_history" -> "Loading chat history…"

            "failed" -> "DarkIRC could not connect"

            "stopping" -> "Stopping DarkIRC…"

            "stopped" -> "DarkIRC stopped"

            else -> "Connecting to DarkIRC…"
        }

    fun waveStatusMessage(phase: String): String =
        when (phase) {
            "waiting_for_peers" -> "peers"
            "static_sync", "syncing_dag", "loading_history" -> "sync"
            "starting", "stopped", "stopping" -> "connect"
            else -> "connect"
        }

    fun connectedSummary(transport: DarkircTransport): String =
        when (transport) {
            DarkircTransport.NYM -> "Connected via Nym"
            DarkircTransport.TOR -> "Connected via Tor"
            DarkircTransport.DIRECT -> "Connected"
        }

    fun isConnectInProgress(
        phase: String,
        daemonStatus: String,
    ): Boolean {
        if (phase == "connected" || phase == "failed" || phase == "stopped" || phase == "stopping") {
            return false
        }
        return daemonStatus == "running" || daemonStatus == "starting"
    }
}
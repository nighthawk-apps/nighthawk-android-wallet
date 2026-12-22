package com.nighthawkapps.lib.android.sdk.chat

/**
 * User-facing copy for native `darkirc_connection_phase` values.
 * Keep technical diagnostics out of the main chat surface.
 */
object DarkircPhaseLabels {
    fun progressMessage(phase: String): ChatText? =
        when (phase) {
            "connected" -> null
            "starting" -> ChatText.STATUS_STARTING
            "waiting_for_peers" -> ChatText.STATUS_LOOKING_FOR_PEERS
            "static_sync" -> ChatText.STATUS_SYNCING
            "syncing_dag" -> ChatText.STATUS_SYNCING_MESSAGES
            "loading_history" -> ChatText.STATUS_LOADING_HISTORY
            "failed" -> ChatText.STATUS_FAILED
            "stopping" -> ChatText.STATUS_DISCONNECTING
            "stopped" -> ChatText.STATUS_OFF
            else -> ChatText.STATUS_CONNECTING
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

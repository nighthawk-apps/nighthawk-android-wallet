package com.nighthawkapps.lib.android.sdk.chat

/**
 * Shared reconnect / peer-stall policy for DarkIRC (UI poll loop + wallet coordinator).
 */
object DarkircReconnectPolicy {
    /** readJob polls every 2s; nudge every ~40s while stuck in waiting_for_peers. */
    const val READ_JOB_NUDGE_INTERVAL_POLLS: Int = 20

    private val BENIGN_PHASES =
        setOf("static_sync", "syncing_dag", "loading_history", "connected")

    fun shouldNudgePeers(
        stallPolls: Int,
        every: Int = READ_JOB_NUDGE_INTERVAL_POLLS
    ): Boolean = stallPolls > 0 && stallPolls % every == 0

    fun phaseStalled(phase: String): Boolean = phase == "waiting_for_peers"

    fun isBenignPhase(phase: String): Boolean = phase in BENIGN_PHASES

    fun shouldRequestReconnect(
        chatState: DarkfiChatConnectionState,
        daemonStatus: String,
        phase: String,
    ): Boolean {
        if (daemonStatus == "not_running" || daemonStatus == "failed") {
            return true
        }
        if (isBenignPhase(phase)) {
            return false
        }
        if (phaseStalled(phase) || phase == "starting") {
            return true
        }
        return chatState.needsIrcReconnectNudge()
    }
}

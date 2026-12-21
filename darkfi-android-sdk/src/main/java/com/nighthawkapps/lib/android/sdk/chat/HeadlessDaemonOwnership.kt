package com.nighthawkapps.lib.android.sdk.chat

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Whether DarkIRC is up only because the outgoing-queue worker started it for a headless drain.
 *
 * The worker may stop a daemon it started once its queue is drained, so a background resend does
 * not leave chat running. It must not stop a daemon anything else uses: the chat screen, the
 * keep-alive service, a call, or a test. Stopping one of those after a DM sent from there dropped
 * the connection and left the user unreachable for incoming calls.
 *
 * Ownership starts only when the drain itself starts the daemon. Any connect or resume from
 * outside the drain ([claimedByOtherCaller]) takes it back, and it is never re-taken while the
 * daemon stays up, so a daemon the drain left up for a retry is stopped by the next drain only if
 * nobody else connected in between. The stop decision and the release happen under the same lock
 * as a claim, so a claim that lands first always wins, and [claimedSince] tells the drain that a
 * claim landed while its stop ran.
 */
internal class HeadlessDaemonOwnership {
    @Volatile
    var ownedByHeadlessDrain: Boolean = false
        private set

    private var claims: Long = 0L

    /** Snapshot of the claim counter before reading daemon/connect state. */
    @Synchronized
    fun claimToken(): Long = claims

    /**
     * The drain is about to call connect. [daemonStatus] is `null` when it could not be read.
     * A connect another caller already has in flight, a foregrounded app, or a claim that landed
     * after [claimToken] was captured belongs to that caller, whatever the status says.
     */
    @Synchronized
    fun headlessDrainConnecting(
        daemonStatus: String?,
        otherConnectInFlight: Boolean,
        claimToken: Long? = null,
        appInForeground: Boolean = false,
    ) {
        val claimChanged = claimToken != null && claims != claimToken
        val daemonDown = daemonStatus != null && daemonStatus !in DAEMON_UP_STATUSES
        val anotherCaller = otherConnectInFlight || appInForeground || claimChanged
        if (daemonDown && !anotherCaller) {
            ownedByHeadlessDrain = true
        }
    }

    /** The app, the keep-alive service, a call or a test asked for chat: the daemon is theirs. */
    @Synchronized
    fun claimedByOtherCaller() {
        ownedByHeadlessDrain = false
        claims++
    }

    /**
     * Called right before the drain would stop the daemon. Gives up ownership and returns a token
     * for [claimedSince] only when the drain still owns the daemon, its queue is drained, and
     * nothing else needs chat: the app is in the background, no call is ringing or active, and
     * the keep-alive service is not running. Returns `null` when the daemon must stay up.
     */
    @Synchronized
    fun releaseForStop(
        drained: Boolean,
        appInForeground: Boolean,
        callInProgress: Boolean,
        keepAliveServiceActive: Boolean,
    ): Long? {
        val stop =
            ownedByHeadlessDrain &&
                drained &&
                !appInForeground &&
                !callInProgress &&
                !keepAliveServiceActive
        if (!stop) return null
        ownedByHeadlessDrain = false
        return claims
    }

    /** True when someone claimed chat after [releaseForStop] handed out [token]. */
    @Synchronized
    fun claimedSince(token: Long): Boolean = claims != token

    companion object {
        /** `darkirc_status()` values for a daemon that is already up; connect attaches to it. */
        val DAEMON_UP_STATUSES = setOf("running", "starting")
    }
}

/** What a headless drain needs from the chat controller. Unit tests drive the drain with a fake. */
internal interface HeadlessDrainHost {
    /** `darkirc_status()`, or `null` when it could not be read. */
    fun daemonStatus(): String?

    fun connectionPhase(): String

    fun connectInFlight(): Boolean

    /** Starts or attaches to DarkIRC without claiming it for anyone. */
    fun connect()

    /** Sends what the outgoing queue holds; true when nothing is left to send. */
    suspend fun drainQueue(): Boolean

    fun awaitingAck(): Boolean

    fun appInForeground(): Boolean

    fun callInProgress(): Boolean

    fun keepAliveServiceActive(): Boolean

    fun stop()
}

/**
 * Connects if needed, drains the outgoing queue, waits [ackWaitMs] for acknowledgements, then
 * stops DarkIRC only when this drain started it and nothing else needs it. A claim that lands
 * while the stop runs gets chat back through [HeadlessDrainHost.connect].
 *
 * Returns true when the queue is drained and nothing awaits an acknowledgement.
 */
internal suspend fun HeadlessDaemonOwnership.runHeadlessDrain(
    host: HeadlessDrainHost,
    timeoutMs: Long,
    ackWaitMs: Long,
    pollMs: Long = 1_000L,
): Boolean {
    val startClaimToken = claimToken()
    val statusAtStart = host.daemonStatus()
    if (!isReadyForImmediateSend(statusAtStart ?: "not_running", host.connectionPhase())) {
        headlessDrainConnecting(
            daemonStatus = statusAtStart,
            otherConnectInFlight = host.connectInFlight(),
            claimToken = startClaimToken,
            appInForeground = host.appInForeground(),
        )
        host.connect()
        withTimeoutOrNull(timeoutMs) {
            while (true) {
                val status = host.daemonStatus() ?: "not_running"
                if (isReadyForImmediateSend(status, host.connectionPhase()) || status == "failed") break
                delay(pollMs)
            }
        }
    }

    val drained = host.drainQueue()
    // Give contacts who are online a moment to acknowledge before stopping.
    if (host.awaitingAck()) delay(ackWaitMs)
    val awaitingAck = host.awaitingAck()
    val stopToken =
        releaseForStop(
            drained = drained,
            appInForeground = host.appInForeground(),
            callInProgress = host.callInProgress(),
            keepAliveServiceActive = host.keepAliveServiceActive(),
        )
    if (stopToken != null) {
        host.stop()
        if (claimedSince(stopToken)) host.connect()
    }
    // Unacknowledged DMs keep the worker scheduled, so they are resent later.
    return drained && !awaitingAck
}

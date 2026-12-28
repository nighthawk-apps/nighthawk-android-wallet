package com.nighthawkapps.lib.android.sdk.nym

import android.content.Context
import com.nighthawkapps.lib.android.sdk.tor.TorBootstrapUiState
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.uniffi.blackhawk.nymStatus
import com.nighthawkapps.lib.uniffi.blackhawk.startNymProxy
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/** The in-process Nym proxy, as far as [NymConnector] needs it. */
internal interface NymProxy {
    /** Asks for a start; one that already runs goes on. False when it cannot start at all. */
    fun start(): Boolean

    /** One of the `NYM_STATUS_` values of [AppNymCoordinator], or `bootstrapping`. */
    fun status(): String

    /** A tunnel that is being replaced counts: dials wait for the new one. */
    fun isUp(): Boolean =
        status().let {
            it == AppNymCoordinator.NYM_STATUS_CONNECTED || it == AppNymCoordinator.NYM_STATUS_RECONNECTING
        }
}

internal class RustNymProxy(
    private val app: Context,
    private val port: Int,
) : NymProxy {
    override fun start(): Boolean {
        if (!PlatformTls.ensureInitialized(app)) return false
        // Rust also refuses while an older proxy is still stopping, so a refusal is worth another try.
        runCatching { startNymProxy(port.toString()) }
            .onFailure { Twig.warn { "AppNym: start failed: $it" } }
        return true
    }

    override fun status(): String = runCatching { nymStatus() }.getOrDefault(AppNymCoordinator.NYM_STATUS_STOPPED)
}

/**
 * Brings the Nym proxy up and reports how that goes.
 *
 * A failure is reported, but it is not the end. Rust can still be trying when the user is told, and
 * once it gives up it is started again. So the app notices by itself when Nym does connect.
 */
internal class NymConnector(
    private val proxy: NymProxy,
    private val isWanted: () -> Boolean,
    private val isInForeground: () -> Boolean,
    private val report: (TorBootstrapUiState) -> Unit,
) {
    suspend fun run() {
        var canStart = proxy.start()
        var restarts = 0
        var waitedMs = 0L
        var saidFailed = false
        while (isWanted()) {
            currentCoroutineContext().ensureActive()
            if (proxy.isUp()) {
                report(TorBootstrapUiState.Ready)
                return
            }
            val status = proxy.status()
            val gaveUp =
                status == AppNymCoordinator.NYM_STATUS_FAILED || status == AppNymCoordinator.NYM_STATUS_STOPPED
            val isLastTry = restarts > 0 || !canStart
            if (waitedMs >= SLOW_MS || (gaveUp && isLastTry)) saidFailed = true
            report(if (saidFailed) TorBootstrapUiState.Failed else TorBootstrapUiState.Bootstrapping)
            if (gaveUp) {
                delay(restartPauseMs(saidFailed))
                if (!isWanted()) break
                canStart = proxy.start()
                restarts++
            }
            val pollMs = if (saidFailed && !isInForeground()) BACKGROUND_POLL_MS else POLL_MS
            delay(pollMs)
            waitedMs += pollMs
        }
        report(TorBootstrapUiState.Disabled)
    }

    private fun restartPauseMs(saidFailed: Boolean): Long =
        when {
            !saidFailed -> FIRST_RESTART_PAUSE_MS
            isInForeground() -> RESTART_PAUSE_MS
            else -> BACKGROUND_RESTART_PAUSE_MS
        }

    companion object {
        const val POLL_MS = 500L

        /** Nobody looks at the failure, and each look wakes the phone. */
        const val BACKGROUND_POLL_MS = 15_000L

        /** Rust may still be trying after this, but the user should get to choose. */
        const val SLOW_MS = 120_000L
        const val FIRST_RESTART_PAUSE_MS = 1_500L
        const val RESTART_PAUSE_MS = 10_000L

        /** Each start costs data and battery. Coming back to the app starts at once. */
        const val BACKGROUND_RESTART_PAUSE_MS = 300_000L
    }
}

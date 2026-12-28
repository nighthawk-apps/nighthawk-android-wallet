package com.nighthawkapps.lib.android.sdk.nym

import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatConnectionBridge
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatPreferences
import com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork
import com.nighthawkapps.lib.android.sdk.net.SessionTransport
import com.nighthawkapps.lib.android.sdk.net.TransportNative
import com.nighthawkapps.lib.android.sdk.tor.AppTorCoordinator
import com.nighthawkapps.lib.android.sdk.tor.TorBootstrapUiState
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiWalletCoordinator
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.uniffi.blackhawk.stopNymProxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * App-wide lifecycle of the in-process Nym mixnet SOCKS proxy, the default wallet network.
 *
 * Rust also starts the proxy when a wallet opens with `useNym`; starting it here at launch lets the
 * splash show mixnet progress and lets HTTP clients use the port before the wallet opens.
 */
object AppNymCoordinator {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _bootstrapState = MutableStateFlow(TorBootstrapUiState.Idle)
    val bootstrapState: StateFlow<TorBootstrapUiState> = _bootstrapState.asStateFlow()

    /** Wall-clock start of the current bootstrap attempt, for elapsed-time progress in the UI. */
    private val _bootstrapStartedAtMs = MutableStateFlow(0L)
    val bootstrapStartedAtMs: StateFlow<Long> = _bootstrapStartedAtMs.asStateFlow()

    private val networkChange = NewestJob(scope)
    private val connectLock = Any()
    private var connecting: Job? = null

    /**
     * Non-blocking: start the Nym proxy when Nym is the wallet network. Also the answer to a tap on
     * Retry, so a wait that failed begins again.
     */
    fun warmStartIfEnabled(context: Context) {
        val prefs = DarkfiChatPreferences(context.applicationContext)
        TransportNative.setDirectDisabled(prefs.disableDirectConnection)
        if (SessionTransport.effective(prefs) != PrivacyNetwork.Nym) {
            _bootstrapState.value = TorBootstrapUiState.Disabled
            return
        }
        connect(context, anew = true)
    }

    /**
     * Starts the proxy and waits for the mixnet tunnel. Returns the SOCKS port to dial, or null when
     * Nym is not the wallet network or bootstrap failed. After a failure [bootstrapState] still turns
     * to [TorBootstrapUiState.Ready] when the tunnel comes up later.
     */
    suspend fun ensureReady(context: Context): Int? {
        val prefs = DarkfiChatPreferences(context.applicationContext)
        if (SessionTransport.effective(prefs) != PrivacyNetwork.Nym) {
            _bootstrapState.value = TorBootstrapUiState.Disabled
            return null
        }
        if (RustNymProxy(context.applicationContext, prefs.nymSocksPort).isUp()) {
            _bootstrapState.value = TorBootstrapUiState.Ready
        } else {
            connect(context, anew = false)
        }
        val outcome =
            bootstrapState.first { it != TorBootstrapUiState.Bootstrapping && it != TorBootstrapUiState.Idle }
        return TransportNative.nymDialPort(prefs.nymSocksPort).takeIf { outcome == TorBootstrapUiState.Ready }
    }

    /** Follow the proxy until the tunnel is up. [anew] starts over when that is already going on. */
    private fun connect(
        context: Context,
        anew: Boolean,
    ) {
        val app = context.applicationContext
        val prefs = DarkfiChatPreferences(app)
        synchronized(connectLock) {
            if (connecting?.isActive == true && !anew) return
            connecting?.cancel()
            // On a return to the app the tunnel is most likely still up. The connector finds out.
            if (!anew || _bootstrapState.value != TorBootstrapUiState.Ready) markBootstrapping()
            connecting =
                scope.launch {
                    val job = coroutineContext.job
                    NymConnector(
                        proxy = RustNymProxy(app, prefs.nymSocksPort),
                        isWanted = { SessionTransport.effective(prefs) == PrivacyNetwork.Nym },
                        isInForeground = ::isInForeground,
                        // A connector that was replaced must not report over the new one.
                        report = { state -> synchronized(connectLock) { if (job.isActive) report(state) } },
                    ).run()
                }
        }
    }

    private fun isInForeground(): Boolean =
        ProcessLifecycleOwner
            .get()
            .lifecycle.currentState
            .isAtLeast(Lifecycle.State.STARTED)

    private fun report(state: TorBootstrapUiState) {
        val before = _bootstrapState.value
        if (state == before) return
        if (state == TorBootstrapUiState.Bootstrapping) markBootstrapping() else _bootstrapState.value = state
        when (state) {
            TorBootstrapUiState.Ready -> {
                Twig.info { "AppNym: mixnet tunnel ready" }
                // Chat gave up on the failure. In the background nothing else would tell it.
                if (before == TorBootstrapUiState.Failed) DarkfiChatConnectionBridge.requestReconnect()
            }

            TorBootstrapUiState.Failed -> {
                Twig.warn { "AppNym: mixnet bootstrap failed or is slow; still trying" }
            }

            else -> {
                Unit
            }
        }
    }

    private fun markBootstrapping() {
        if (_bootstrapState.value != TorBootstrapUiState.Bootstrapping || _bootstrapStartedAtMs.value == 0L) {
            _bootstrapStartedAtMs.value = System.currentTimeMillis()
        }
        _bootstrapState.value = TorBootstrapUiState.Bootstrapping
    }

    /**
     * Splash escape hatch for this process only. The stored network stays Nym so the next
     * launch tries the mixnet again. Does not reopen the wallet by itself.
     */
    fun disableFromSplash(context: Context) {
        if (DarkfiChatPreferences(context.applicationContext).disableDirectConnection) {
            Twig.info { "AppNym: ignoring splash disable while Direct connections are permanently disabled" }
            return
        }
        SessionTransport.continueWithoutNym()
        _bootstrapState.value = TorBootstrapUiState.Disabled
        scope.launch(Dispatchers.IO) {
            runCatching { stopNymProxy() }
        }
        Twig.info { "AppNym: session-only direct from splash on ${context.applicationContext.packageName}" }
    }

    /**
     * Settings change that must outlive the screen: another [network], or other options for the
     * same one. A later change ends this one.
     */
    fun applyPrivacyNetworkAsync(
        context: Context,
        network: PrivacyNetwork,
        walletCoordinator: DarkfiWalletCoordinator,
    ) {
        networkChange.launch { applyPrivacyNetwork(context, network, walletCoordinator) }
    }

    /**
     * Settings change: persist the app network, take everything off the old one, and reopen the
     * wallet once the matching proxy is up. Chat leaves the old network at once: the user may have
     * just decided not to connect directly any more.
     */
    suspend fun applyPrivacyNetwork(
        context: Context,
        network: PrivacyNetwork,
        walletCoordinator: DarkfiWalletCoordinator,
    ) {
        val app = context.applicationContext
        val prefs = DarkfiChatPreferences(app)
        val targetNetwork =
            if (prefs.disableDirectConnection && network == PrivacyNetwork.Direct) {
                PrivacyNetwork.Nym
            } else {
                network
            }
        SessionTransport.clear()
        prefs.privacyNetwork = targetNetwork
        TransportNative.setDirectDisabled(prefs.disableDirectConnection)
        if (targetNetwork == PrivacyNetwork.Nym) {
            PlatformTls.ensureInitialized(app)
        } else {
            runCatching { stopNymProxy() }
            _bootstrapState.value = TorBootstrapUiState.Disabled
        }
        // Also before Tor itself: a proxy that runs already would stay on its old port.
        AppTorCoordinator.stopEmbeddedTor()
        if (targetNetwork == PrivacyNetwork.Tor) runCatching { AppTorCoordinator.useAppStorage(app) }
        val kind =
            when (targetNetwork) {
                PrivacyNetwork.Tor -> 1
                PrivacyNetwork.Direct -> 2
                PrivacyNetwork.Nym -> 0
            }
        // Before chat connects: this changes the password of the proxy, and chat reads it only once.
        TransportNative.apply(kind, prefs.nymSocksPort, prefs.socksPort)
        // Rust starts its own Tor every time. It would take the port of the user's Tor.
        if (targetNetwork == PrivacyNetwork.Tor && !prefs.useEmbeddedTor) AppTorCoordinator.stopEmbeddedTor()
        if (targetNetwork == PrivacyNetwork.Nym) connect(app, anew = true)
        AppTorCoordinator.restartEmbeddedDarkircForTransport(app)
        when (targetNetwork) {
            PrivacyNetwork.Nym -> ensureReady(app)
            PrivacyNetwork.Tor -> AppTorCoordinator.ensureSocksReady(app)
            PrivacyNetwork.Direct -> Unit
        }
        // "Continue without" ended the wait, and has moved the app to a direct connection itself.
        if (SessionTransport.effective(prefs) != targetNetwork) return
        AppTorCoordinator.restartEmbeddedDarkircForTransport(app)
        AppTorCoordinator.restartEmbeddedDarkfidForTransport(app)
        walletCoordinator.reloadSynchronizer()
        walletCoordinator.rescanBlockchain()
    }

    const val NYM_STATUS_STOPPED = "stopped"
    const val NYM_STATUS_CONNECTED = "connected"
    const val NYM_STATUS_RECONNECTING = "reconnecting"
    const val NYM_STATUS_FAILED = "failed"
}

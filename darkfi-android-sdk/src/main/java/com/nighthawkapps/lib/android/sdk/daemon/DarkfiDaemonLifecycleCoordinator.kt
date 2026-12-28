package com.nighthawkapps.lib.android.sdk.daemon

import android.content.Context
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatConnectionBridge
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatConnectionState
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatController
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatPreferences
import com.nighthawkapps.lib.android.sdk.chat.DarkircReconnectPolicy
import com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession
import com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork
import com.nighthawkapps.lib.android.sdk.net.SessionTransport
import com.nighthawkapps.lib.android.sdk.nym.AppNymCoordinator
import com.nighthawkapps.lib.android.sdk.tor.AppTorCoordinator
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSyncStatus
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSynchronizer
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiWalletCoordinator
import com.nighthawkapps.lib.android.sdk.wallet.darkfid.DarkfidConnectionProbe
import com.nighthawkapps.lib.android.sdk.wallet.darkfid.DarkfidDaemonBootstrap
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.uniffi.blackhawk.darkircConnectionPhase
import com.nighthawkapps.lib.uniffi.blackhawk.darkircNudgePeers
import com.nighthawkapps.lib.uniffi.blackhawk.darkircStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Owns app-start bootstrap and periodic reconnect for embedded darkirc + wallet scan/subscribe.
 *
 * Wallet business logic stays in Rust (`drk` / UniFFI); chat P2P runs in Blackhawk, in this process.
 * This class only orchestrates process lifecycle and exposes one status stream to the UI.
 */
class DarkfiDaemonLifecycleCoordinator internal constructor(
    private val appContext: Context,
    private val reconnectIntervalMs: Long = RECONNECT_INTERVAL_MS,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val walletCoordinatorProvider: () -> DarkfiWalletCoordinator,
) {
    private val chatPrefs by lazy { DarkfiChatPreferences(appContext) }
    private val daemonPrefs by lazy { DarkfiDaemonPreferences(appContext) }

    private val _status = MutableStateFlow(DarkfiDaemonStatus.Starting)
    val status: StateFlow<DarkfiDaemonStatus> = _status.asStateFlow()

    private var reconnectJob: Job? = null
    private var observeJob: Job? = null
    private var callEndJob: Job? = null
    private var bootstrapComplete = false
    private val startedOnce = AtomicBoolean(false)
    private val autoRetryInFlight = AtomicBoolean(false)

    @Volatile
    private var lastAutoRetryAtMs: Long = 0L

    @Volatile
    private var lastChatResumeNudgeMs: Long = 0L

    @Volatile
    private var latestWalletStatus: DarkfiSyncStatus? = null

    @Volatile
    private var inForeground = false

    fun onForeground() {
        inForeground = true
        if (startedOnce.compareAndSet(false, true)) {
            start()
            return
        }
        scope.launch {
            if (daemonPrefs.runEmbeddedDarkfid) {
                DarkfidDaemonBootstrap.warmOnForeground(appContext)
            }
            resumeChatUnderCoordinator(force = false)
            // Any screen, not only Wallet: a sync that dropped while backgrounded restarts now.
            retryWalletConnectionIfDisconnected()
            startReconnectLoop()
        }
    }

    fun onChatUiResume() {
        scope.launch {
            resumeChatUnderCoordinator(force = false)
            startReconnectLoop()
        }
    }

    private fun resumeChatUnderCoordinator(force: Boolean = false) {
        if (!chatPrefs.runEmbeddedDarkirc) return
        val now = System.currentTimeMillis()
        if (!force && now - lastChatResumeNudgeMs < CHAT_RESUME_COOLDOWN_MS) {
            return
        }
        lastChatResumeNudgeMs = now
        if (inForeground || hasActiveOrRingingCall()) {
            com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircDaemonService
                .start(appContext)
        }
        DarkfiChatController.getOrCreate(appContext).onAppResume()
    }

    fun onBackground() {
        inForeground = false
        if (hasActiveOrRingingCall()) {
            // Call path already promoted the FGS; re-starting from background can downgrade
            // mic/camera types on Android 14+ when startForeground throws.
            // Still apply the background teardown once the call ends if we stay backgrounded.
            scope.launch {
                NhCallSession.snapshot.first { !isLiveCall(it) }
                if (!inForeground) {
                    reconnectJob?.cancel()
                    reconnectJob = null
                }
            }
            return
        }
        reconnectJob?.cancel()
        reconnectJob = null
    }

    private fun hasActiveOrRingingCall(): Boolean = isLiveCall(NhCallSession.snapshot.value)

    private fun isLiveCall(snap: NhCallSession.Snapshot?): Boolean {
        if (snap == null) return false
        return when (snap.phase) {
            NhCallSession.Phase.Incoming,
            NhCallSession.Phase.Outgoing,
            NhCallSession.Phase.Active,
            -> true

            else -> false
        }
    }

    fun start() {
        startedOnce.set(true)
        inForeground = true
        scope.launch {
            bootstrapComplete = false
            _status.value = DarkfiDaemonStatus.Starting
            ensureActiveRouteReady()
            DarkfidDaemonBootstrap.maybeStart(appContext)
            if (daemonPrefs.runEmbeddedDarkfid) {
                DarkfidDaemonBootstrap.prepareLoopbackRpc(appContext)
                awaitEmbeddedDarkfidIfNeeded()
            }
            if (chatPrefs.runEmbeddedDarkirc && inForeground) {
                com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircDaemonService
                    .start(appContext)
            }
            resumeChatUnderCoordinator(force = true)
            bootstrapComplete = true
            observeSubsystems()
            observeCallEnd()
            if (inForeground) {
                startReconnectLoop()
            }
        }
    }

    /**
     * The system restarted the chat keep-alive service after it killed the process. Nothing
     * else runs until the app is opened, so start chat now and keep receiving messages.
     * This does not open the wallet; that waits for the foreground path and its PIN.
     */
    fun onRestartedBySystem() {
        if (!chatPrefs.runEmbeddedDarkirc) return
        Twig.info { "DarkIRC: keep-alive service restarted by the system; starting chat" }
        scope.launch {
            ensureActiveRouteReady()
            DarkfiChatController.getOrCreate(appContext).connectOrRetry()
        }
    }

    private suspend fun ensureActiveRouteReady() {
        when (SessionTransport.effective(chatPrefs)) {
            PrivacyNetwork.Nym -> AppNymCoordinator.ensureReady(appContext)
            PrivacyNetwork.Tor -> AppTorCoordinator.ensureSocksReady(appContext)
            PrivacyNetwork.Direct -> Unit
        }
    }

    private suspend fun awaitEmbeddedDarkfidIfNeeded() {
        val wallet = walletCoordinatorProvider().persistableWallet.value ?: return
        val ok = DarkfidConnectionProbe.awaitLoopbackRpc(appContext, wallet.endpoint)
        if (!ok) {
            Twig.warn { "Embedded darkfid: JSON-RPC not reachable at ${wallet.endpoint.toDisplayString()}" }
        }
    }

    /** Manual restart from home indicator or Settings after endpoint change. */
    fun restartConnection() {
        scope.launch {
            _status.value = DarkfiDaemonStatus.Connecting
            Twig.info { "DarkFi daemon: manual restart requested" }
            ensureActiveRouteReady()
            if (daemonPrefs.runEmbeddedDarkfid) {
                DarkfidDaemonBootstrap.restartEmbedded(appContext)
            } else {
                DarkfidDaemonBootstrap.stop(appContext)
            }
            if (chatPrefs.runEmbeddedDarkirc) {
                com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircDaemonService
                    .start(appContext)
            } else {
                com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircDaemonService
                    .stop(appContext)
            }
            walletCoordinatorProvider().reloadSynchronizer()
            walletCoordinatorProvider().refresh()
            DarkfiChatConnectionBridge.requestReconnect()
        }
    }

    /**
     * Triggers an immediate reconnect when entering the Wallet screen while disconnected.
     * Throttled so rapid screen re-entries or ON_RESUME cycles do not thrash sockets or Nym/Tor.
     */
    fun retryWalletConnectionIfDisconnected(force: Boolean = false): Boolean {
        val syncStatusFlow = walletCoordinatorProvider().synchronizer.value?.status
        val walletStatus = (syncStatusFlow as? StateFlow<DarkfiSyncStatus>)?.value ?: latestWalletStatus
        val now = System.currentTimeMillis()
        val eligible =
            (force || DarkfiDaemonStatusMapping.shouldAutoRetryWalletSync(walletStatus)) &&
                (force || now - lastAutoRetryAtMs >= AUTO_RETRY_COOLDOWN_MS)
        if (!eligible || !autoRetryInFlight.compareAndSet(false, true)) {
            return false
        }
        lastAutoRetryAtMs = now
        _status.value = DarkfiDaemonStatus.Connecting
        scope.launch {
            try {
                Twig.info {
                    "DarkFi daemon: auto-retry wallet connection on Wallet entry (status=$walletStatus)"
                }
                ensureActiveRouteReady()
                walletCoordinatorProvider().reloadSynchronizer()
                walletCoordinatorProvider().refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Twig.warn(e) { "DarkFi daemon: auto-retry wallet connection failed" }
            } finally {
                autoRetryInFlight.set(false)
            }
        }
        return true
    }

    /**
     * When a call ends, nudge wallet sync if it is not running, so a sync that failed while
     * the call held the network (or while backgrounded during the call) does not stay stopped.
     */
    private fun observeCallEnd() {
        if (callEndJob?.isActive == true) return
        callEndJob =
            scope.launch {
                var wasLive = false
                NhCallSession.snapshot.collect { snap ->
                    val live = isLiveCall(snap)
                    if (wasLive && !live) {
                        retryWalletConnectionIfDisconnected()
                    }
                    wasLive = live
                }
            }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeSubsystems() {
        if (observeJob?.isActive == true) {
            return
        }
        observeJob =
            scope.launch {
                walletCoordinatorProvider()
                    .synchronizer
                    .flatMapLatest { sync ->
                        statusFlowFor(sync)
                    }.distinctUntilChanged()
                    .collectLatest { mapped ->
                        _status.value = mapped
                    }
            }
    }

    private fun statusFlowFor(sync: DarkfiSynchronizer?): Flow<DarkfiDaemonStatus> {
        if (sync == null) {
            return flowOf(
                DarkfiDaemonStatusMapping.map(
                    walletPresent = false,
                    walletStatus = null,
                    walletHasError = false,
                    chatState = DarkfiChatStatusRegistry.state.value,
                    embeddedDarkircEnabled = chatPrefs.runEmbeddedDarkirc,
                    bootstrapComplete = bootstrapComplete,
                ),
            )
        }
        return combine(
            sync.status,
            sync.walletErrors,
            DarkfiChatStatusRegistry.state,
            walletCoordinatorProvider().persistableWallet,
        ) { walletStatus, walletError, chatState, wallet ->
            latestWalletStatus = walletStatus
            DarkfiDaemonStatusMapping.map(
                walletPresent = wallet != null,
                walletStatus = walletStatus,
                walletHasError = walletError != null,
                chatState = chatState,
                embeddedDarkircEnabled = chatPrefs.runEmbeddedDarkirc,
                bootstrapComplete = bootstrapComplete,
            )
        }
    }

    /**
     * Upstream `DARKFID_RETRY_TIME` ≈ 20s between scan/subscribe attempts.
     *
     * IRC reconnect is **not** forced on every tick — only when [DarkfiChatConnectionState.needsIrcReconnectNudge]
     * so a healthy read loop is not torn down every 20s.
     */
    private fun startReconnectLoop() {
        if (!inForeground && !hasActiveOrRingingCall()) return
        if (reconnectJob?.isActive == true) return
        reconnectJob =
            scope.launch {
                while (isActive && (inForeground || hasActiveOrRingingCall())) {
                    delay(if (hasActiveOrRingingCall()) CALL_RECONNECT_INTERVAL_MS else reconnectIntervalMs)
                    if (!inForeground && !hasActiveOrRingingCall()) break
                    ensureActiveRouteReady()
                    if (daemonPrefs.runEmbeddedDarkfid) {
                        DarkfidDaemonBootstrap.warmOnForeground(appContext)
                    }
                    // No clearnet TCP probe. Socket(Proxy.NO_PROXY) to the lightwalletd
                    // host leaked every 20s and bypassed Nym/Tor. Sync state comes from FFI.
                    if (_status.value != DarkfiDaemonStatus.Connected) {
                        Twig.debug { "DarkFi daemon: not connected — refresh" }
                        walletCoordinatorProvider().refresh()
                    }
                    // Keep-alive FGS: start() is a no-op when already active, and
                    // swallows background-start denials until the next foreground resume.
                    if (chatPrefs.runEmbeddedDarkirc && (inForeground || hasActiveOrRingingCall())) {
                        com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircDaemonService
                            .start(appContext)
                    }
                    nudgeIrcReconnectIfNeeded()
                }
            }
    }

    private fun nudgeIrcReconnectIfNeeded() {
        val chatState = DarkfiChatStatusRegistry.state.value
        val status = runCatching { darkircStatus() }.getOrDefault("not_running")
        val phase = runCatching { darkircConnectionPhase() }.getOrDefault("stopped")
        if (DarkircReconnectPolicy.phaseStalled(phase)) {
            runCatching { darkircNudgePeers() }
        }
        if (!DarkircReconnectPolicy.shouldRequestReconnect(chatState, status, phase)) {
            Twig.debug {
                "DarkFi daemon: IRC session healthy ($chatState status=$status phase=$phase) — skip reconnect nudge"
            }
            return
        }
        if (DarkfiChatConnectionBridge.requestReconnect()) {
            Twig.debug { "DarkFi daemon: IRC reconnect nudged ($chatState status=$status phase=$phase)" }
        } else if (chatPrefs.runEmbeddedDarkirc) {
            DarkfiChatController.getOrCreate(appContext).restartIfNetworkChanged()
            Twig.debug { "DarkFi daemon: IRC reconnect invoked directly ($chatState status=$status phase=$phase)" }
        }
    }

    companion object {
        private const val RECONNECT_INTERVAL_MS = 20_000L
        private const val CALL_RECONNECT_INTERVAL_MS = 8_000L
        private const val AUTO_RETRY_COOLDOWN_MS = 10_000L
        private const val CHAT_RESUME_COOLDOWN_MS = 2_000L

        @Volatile
        private var instance: DarkfiDaemonLifecycleCoordinator? = null

        fun install(
            context: Context,
            autoStart: Boolean = true,
            walletCoordinatorProvider: () -> DarkfiWalletCoordinator,
        ): DarkfiDaemonLifecycleCoordinator =
            instance ?: synchronized(this) {
                instance ?: DarkfiDaemonLifecycleCoordinator(
                    context.applicationContext,
                    walletCoordinatorProvider = walletCoordinatorProvider,
                ).also {
                    instance = it
                    if (autoStart) {
                        it.start()
                    }
                }
            }

        fun get(): DarkfiDaemonLifecycleCoordinator =
            instance ?: error(
                "DarkfiDaemonLifecycleCoordinator not installed",
            )
    }
}

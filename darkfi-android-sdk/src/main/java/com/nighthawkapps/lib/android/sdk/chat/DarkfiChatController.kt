@file:Suppress("MaxLineLength", "TooManyFunctions")

package com.nighthawkapps.lib.android.sdk.chat

import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.WorkManager
import com.nighthawkapps.lib.android.sdk.chat.call.CallServicePresence
import com.nighthawkapps.lib.android.sdk.chat.call.CameraFrame
import com.nighthawkapps.lib.android.sdk.chat.call.NhCallCoordinator
import com.nighthawkapps.lib.android.sdk.chat.call.NhCallSignal
import com.nighthawkapps.lib.android.sdk.chat.call.NhRtcMediaBridge
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircContactCryptoConfig
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircCryptoManager
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircDaemonService
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircDmPubkeyParser
import com.nighthawkapps.lib.android.sdk.chat.dm.DmConversationLimits
import com.nighthawkapps.lib.android.sdk.chat.dm.DmConversationMeta
import com.nighthawkapps.lib.android.sdk.chat.dm.DmConversationStore
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatReadLine
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatReadMark
import com.nighthawkapps.lib.android.sdk.chat.hud.OutboundPeerSlot
import com.nighthawkapps.lib.android.sdk.chat.hud.OutboundPeerSlots
import com.nighthawkapps.lib.android.sdk.daemon.DarkfiChatStatusRegistry
import com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork
import com.nighthawkapps.lib.android.sdk.net.SessionTransport
import com.nighthawkapps.lib.android.sdk.net.SocksAuthCredentials
import com.nighthawkapps.lib.android.sdk.net.TransportNative
import com.nighthawkapps.lib.android.sdk.nym.AppNymCoordinator
import com.nighthawkapps.lib.android.sdk.time.nowUnixSeconds
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.uniffi.blackhawk.DarkircEventCallback
import com.nighthawkapps.lib.uniffi.blackhawk.DarkircTransport
import com.nighthawkapps.lib.uniffi.blackhawk.configureDarkirc
import com.nighthawkapps.lib.uniffi.blackhawk.darkircConnectionPhase
import com.nighthawkapps.lib.uniffi.blackhawk.darkircNudgePeers
import com.nighthawkapps.lib.uniffi.blackhawk.darkircOutboundSlots
import com.nighthawkapps.lib.uniffi.blackhawk.darkircStatus
import com.nighthawkapps.lib.uniffi.blackhawk.dmRetryDelaySecs
import com.nighthawkapps.lib.uniffi.blackhawk.resendChatMessage
import com.nighthawkapps.lib.uniffi.blackhawk.sendChatMessage
import com.nighthawkapps.lib.uniffi.blackhawk.startDarkirc
import com.nighthawkapps.lib.uniffi.blackhawk.stopDarkirc
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

// `NHCALL2:` plus the one-letter frame kind.
private val CALL_KIND_TAG_LEN = NhCallSignal.PREFIX.length + 1

data class ChatChannelMessage(
    val eventId: String,
    val channel: String,
    val nick: String,
    val text: String,
    val timestampMs: Long,
    val isOutgoing: Boolean = false,
)

/**
 * Bridges the Compose chat UI to a native EventGraph via FFI.
 *
 * Prefer [getOrCreate] so connect/read jobs survive Activity pause/recreate and
 * stay bound to an application-scoped [CoroutineScope] rather than `lifecycleScope`.
 */
class DarkfiChatController internal constructor(
    private val scope: CoroutineScope,
    appContext: Context,
    private val outgoingQueue: DarkfiChatOutgoingQueueStore,
    private val nativeGateway: DarkircNativeGateway,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    constructor(
        scope: CoroutineScope,
        appContext: Context,
    ) : this(
        scope = scope,
        appContext = appContext,
        outgoingQueue = DarkfiChatOutgoingQueueStore.create(appContext.applicationContext),
        nativeGateway = DefaultDarkircNativeGateway,
        ioDispatcher = Dispatchers.IO,
    )

    private val app = appContext.applicationContext
    private val preferences = DarkfiChatPreferences(app)
    private var resendTicker: kotlinx.coroutines.Job? = null

    init {
        ChatDeliveryStore.load(app)
    }

    private val pendingCallSignals =
        com.nighthawkapps.lib.android.sdk.chat.call
            .PendingCallSignalQueue()
    private val calls by lazy {
        NhCallCoordinator(
            scope = scope,
            dispatcher = ioDispatcher,
            media = NhRtcMediaBridge(context = app, scope = scope),
            presence = CallServicePresence(app),
            iceConfig = preferences::buildCallIceConfig,
            sendSignal = ::sendCallSignal,
            record = { peer, line, detail -> recordNotice(peer, line, detail?.resolve(app)) },
        )
    }

    /** The user chose a direct chat connection until the next [stop], see [continueWithoutNym]. */
    @Volatile
    private var chatSessionDirectFallback: Boolean = false

    private val _canContinueWithoutNym = MutableStateFlow(false)

    /** Chat cannot get through Nym. Only [continueWithoutNym] may then open a direct connection. */
    val canContinueWithoutNym: StateFlow<Boolean> = _canContinueWithoutNym.asStateFlow()

    /** Wallet contacts snapshot for [resolveContactTarget]; refreshed off the UI thread. */
    @Volatile
    private var cachedWalletContacts: List<NighthawkContact> = emptyList()

    /** Event IDs already delivered to the UI — prevents duplicate rendering from
     *  live relay + history replay or self-echo. */
    private val seenEventIds = LinkedHashSet<String>()

    private fun setConnectionState(state: DarkfiChatConnectionState) {
        _connectionState.value = state
        DarkfiChatStatusRegistry.update(state)
    }

    private val _connectionState = MutableStateFlow(DarkfiChatConnectionState.Disconnected)
    val connectionState: StateFlow<DarkfiChatConnectionState> = _connectionState.asStateFlow()

    private val _diagnosticDetail = MutableStateFlow<ChatText?>(null)
    val diagnosticDetail: StateFlow<ChatText?> = _diagnosticDetail.asStateFlow()

    private val _messagesByChannel = MutableStateFlow<Map<String, List<ChatChannelMessage>>>(emptyMap())
    val messagesByChannel: StateFlow<Map<String, List<ChatChannelMessage>>> = _messagesByChannel.asStateFlow()

    private val _readMarks = MutableStateFlow<Map<String, ChatReadMark>?>(null)

    /** How far each thread has been read. Null until loaded from disk. */
    val readMarks: StateFlow<Map<String, ChatReadMark>?> = _readMarks.asStateFlow()
    private var readMarkSave: Job? = null

    private val _joinedChannels = MutableStateFlow(DarkfiChatDefaults.DEFAULT_PUBLIC_CHANNELS.toMutableList())
    val joinedChannels: StateFlow<List<String>> = _joinedChannels.asStateFlow()

    private val _selectedChannel =
        MutableStateFlow(DarkfiChatDefaults.DEFAULT_PUBLIC_CHANNELS.firstOrNull() ?: "#nighthawk")
    val selectedChannel: StateFlow<String> = _selectedChannel.asStateFlow()

    private val _dmContacts = MutableStateFlow<List<DarkircContactCryptoConfig>>(emptyList())
    val dmContacts: StateFlow<List<DarkircContactCryptoConfig>> = _dmContacts.asStateFlow()

    private val _dmConversations = MutableStateFlow<List<DmConversationMeta>>(emptyList())
    val dmConversations: StateFlow<List<DmConversationMeta>> = _dmConversations.asStateFlow()

    private val _embeddedNodeStatus = MutableStateFlow(EmbeddedDarkircNodeStatus.NotUsed)
    val embeddedNodeStatus: StateFlow<EmbeddedDarkircNodeStatus> = _embeddedNodeStatus.asStateFlow()

    private val _useTorForChat = MutableStateFlow(preferences.useTorForChat)
    val useTorForChat: StateFlow<Boolean> = _useTorForChat.asStateFlow()

    private val _outboundSlots =
        MutableStateFlow(OutboundPeerSlots.synthesize(phase = "stopped", daemonRunning = false))
    val outboundSlots: StateFlow<List<OutboundPeerSlot>> = _outboundSlots.asStateFlow()

    private val _nhid = MutableStateFlow<String?>(null)
    val nhid: StateFlow<String?> = _nhid.asStateFlow()
    val chatIdentityPublicId: StateFlow<String?> = _nhid.asStateFlow()

    @Volatile
    private var connectJob: Job? = null
    private val connectLaunchLock = Any()
    private var readJob: Job? = null
    private val headlessOwnership = HeadlessDaemonOwnership()
    private var restartJob: Job? = null

    // Guarded by connectLaunchLock; only an explicit stop invalidates a pending restart.
    private var stopGeneration: Long = 0

    // Guarded by connectLaunchLock. Refreshes a daemon that is already running, off the lock.
    private var refreshJob: Job? = null

    private val callSignalSendMutex = Mutex()
    private val outboxDrainLock = Any()

    /** One at a time, so that frames leave in the order the call engine wrote them. */
    private val callSignalDispatcher = ioDispatcher.limitedParallelism(1)

    /** The route that the daemon runs on, or that a connect under way is going to use. */
    @Volatile
    private var activeRoute: ChatRoute? = null

    val defaultChannels: List<String> get() = DarkfiChatDefaults.DEFAULT_PUBLIC_CHANNELS

    init {
        scope.launch {
            com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.snapshot.collect { snap ->
                when (snap?.phase) {
                    com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Phase.Active,
                    com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Phase.Ended,
                    com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Phase.Idle,
                    null,
                    -> {
                        com.nighthawkapps.lib.android.sdk.chat.call.NhCallRinger
                            .stopRing()
                    }

                    else -> {
                        Unit
                    }
                }
                if (snap?.phase == com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Phase.Active && snap.mediaLinked) {
                    com.nighthawkapps.lib.android.sdk.chat.call.NhCallRinger
                        .stopRing()
                }
            }
        }
        scope.launch(ioDispatcher) {
            refreshDmStateFromDisk()
            refreshChatIdentity(DarkfiChatIdentity(app))
            val loaded = ChatHistoryStore.load(app)
            if (loaded.isNotEmpty()) {
                _messagesByChannel.update { cur -> if (cur.isEmpty()) loaded else cur }
            }
            _readMarks.value = ChatHistoryStore.loadReadMarks(app)
        }
    }

    fun refreshDmStateFromDisk() {
        _dmContacts.value = DarkircCryptoManager.loadContacts(app)
        _dmConversations.value = DmConversationStore.loadAll(app)
        cachedWalletContacts =
            runCatching { NighthawkContactStore.load(app) }
                .getOrDefault(emptyList())
    }

    internal fun resolveContactTarget(rawChannel: String): String {
        val trimmed = rawChannel.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return trimmed
        val contacts = _dmContacts.value
        if (contacts.isEmpty()) {
            return trimmed
        }
        return DmChannelMatcher.resolveContactChannel(trimmed, contacts, cachedWalletContacts)
    }

    /** True only when [contactLabel] has a signature-verified `"omr4"` card and an active PQ ratchet key. */
    fun contactSupportsWalletFrames(contactLabel: String): Boolean {
        val label = contactLabel.trim()
        val contact =
            if (label.isEmpty() || label.startsWith("#")) {
                null
            } else {
                cachedWalletContacts.firstOrNull {
                    it.nickname.equals(label, ignoreCase = true) || it.id.equals(label, ignoreCase = true)
                } ?: runCatching { NighthawkContactStore.findByNick(app, label) }.getOrNull()
            }
        val crypto =
            if (contact == null) {
                null
            } else {
                _dmContacts.value.firstOrNull { it.nick.equals(label, ignoreCase = true) }
            }
        val ratchetCapable =
            contact != null &&
                crypto != null &&
                !crypto.pqPublicB64.isNullOrBlank() &&
                crypto.dmChachaPublicBase58.trim() == contact.dmPublicKey.trim()
        return ChatWalletFrames.contactSupportsWalletFrames(contact, ratchetCapable)
    }

    fun refreshChatIdentity(identity: DarkfiChatIdentity = DarkfiChatIdentity(app)) {
        val currentNhid = runCatching { identity.nhid() }.getOrNull()?.takeIf { it.isNotBlank() }
        _nhid.value = currentNhid
        if (currentNhid != null && preferences.ircNickname.isBlank()) {
            val suffix = currentNhid.removePrefix("nhid1").ifBlank { currentNhid }.take(IDENTITY_NICK_PREFIX_LEN)
            preferences.ircNickname =
                DarkfiChatPreferences.sanitizeNickname("hawk_$suffix")
        }
    }

    fun markDmConversationRead(contactLabel: String) {
        val label = contactLabel.trim()
        if (label.isEmpty()) return
        val hasUnread =
            _dmConversations.value.any { it.contactLabel.equals(label, ignoreCase = true) && it.unreadCount > 0 }
        if (!hasUnread) return
        scope.launch(ioDispatcher) {
            DmConversationStore.markRead(app, label)
            refreshDmStateFromDisk()
        }
    }

    /** The message [eventId] of [thread] has been on screen. */
    fun markThreadRead(
        thread: String,
        eventId: String,
    ) {
        val marks = _readMarks.value ?: return
        val messages = _messagesByChannel.value[thread].orEmpty()
        val mark = ChatReadLine.advance(messages, marks[thread], eventId, System.currentTimeMillis())
        if (mark == null || mark == marks[thread]) return
        _readMarks.update { it.orEmpty() + (thread to mark) }
        saveReadMarks(READ_MARK_SAVE_DELAY_MS)
    }

    /** Write the read marks now: the thread closes or the app goes to the background. */
    fun flushReadMarks() = saveReadMarks(delayMs = 0L)

    private fun saveReadMarks(delayMs: Long) {
        if (_readMarks.value == null) return
        readMarkSave?.cancel()
        readMarkSave =
            scope.launch(ioDispatcher) {
                delay(delayMs)
                ChatHistoryStore.saveReadMarks(app) { _readMarks.value.orEmpty() }
            }
    }

    private fun forgetReadMark(thread: String) {
        _readMarks.update { marks -> marks?.filterKeys { !it.equals(thread, ignoreCase = true) } }
    }

    fun onAppResume() {
        // The chat screen is attaching: the daemon is the app's now, not the outgoing-queue worker's.
        headlessOwnership.claimedByOtherCaller()
        scope.launch(Dispatchers.IO) {
            refreshOutboundSlots()
            maybeNudgeStalledPeers()
            val status = runCatching { nativeGateway.status() }.getOrDefault("not_running")
            val phase = runCatching { nativeGateway.connectionPhase() }.getOrDefault("stopped")
            if (isReadyForImmediateSend(status, phase)) {
                drainOutgoingQueue()
                startResendTicker()
                drainPendingCallSignals()
                val snap = com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.snapshot.value
                if (snap != null && !snap.mediaLinked) {
                    calls.onReconnected()
                }
            } else if (
                DarkircReconnectPolicy.shouldRequestReconnect(_connectionState.value, status, phase) ||
                (status in setOf("running", "starting") && readJob?.isActive != true)
            ) {
                connectOrRetry(allowTransportRestart = true)
            }
        }
    }

    private fun maybeNudgeStalledPeers() {
        nudgeStalledPeersIfCurrent { true }
    }

    /** [stillCurrent] runs under [connectLaunchLock] right before the nudge, which can block. */
    private fun nudgeStalledPeersIfCurrent(stillCurrent: () -> Boolean) {
        val status = runCatching { nativeGateway.status() }.getOrDefault("not_running")
        if (status != "running" && status != "starting") return
        val phase = runCatching { nativeGateway.connectionPhase() }.getOrDefault("stopped")
        if (phase != "waiting_for_peers") return
        if (!synchronized(connectLaunchLock) { stillCurrent() }) return
        runCatching { nativeGateway.nudgePeers() }
            .onFailure { Twig.warn(it) { "darkircNudgePeers failed" } }
    }

    private fun isCallInProgress(): Boolean {
        val phase =
            com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.snapshot.value
                ?.phase ?: return false
        return phase == com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Phase.Outgoing ||
            phase == com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Phase.Incoming ||
            phase == com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Phase.Active
    }

    private fun isAppInForeground(): Boolean =
        runCatching {
            ProcessLifecycleOwner
                .get()
                .lifecycle.currentState
                .isAtLeast(Lifecycle.State.STARTED)
        }.getOrDefault(false)

    var ircNickname: String
        get() = preferences.ircNickname
        set(value) {
            preferences.ircNickname = DarkfiChatPreferences.sanitizeNickname(value)
        }

    /**
     * Connect for the app, the keep-alive service or a test. This claims the daemon, so the
     * outgoing-queue worker will not stop it after a headless drain. Code inside the controller
     * that only keeps the existing session alive calls the private overload instead.
     */
    fun connectOrRetry() {
        headlessOwnership.claimedByOtherCaller()
        connectOrRetry(allowTransportRestart = true)
    }

    /**
     * [allowTransportRestart] is false when called from [restartForNetworkChange], so a status
     * flip between the two `darkircStatus()` reads cannot bounce the calls back and forth.
     */
    private fun connectOrRetry(allowTransportRestart: Boolean) {
        val disabled = !preferences.runEmbeddedDarkirc
        if (disabled) stop()
        if (disabled || connectJob?.isActive == true) return
        // Daemon already up: keep the existing EventGraph subscription, but
        // always refresh UI connection state (previously we returned while the
        // Compose screen still showed Disconnected after process reuse).
        // Captured before the status read, so a stop that lands after it is visible to the refresh.
        val generation = synchronized(connectLaunchLock) { stopGeneration }
        val status = nativeGateway.status()
        if (status == "running" || status == "starting") {
            val wanted = chatTransportFor(SessionTransport.effective(preferences))
            // A session the user made DIRECT instead of this wanted transport is expected to differ;
            // restartForNetworkChange() would call straight back here and recurse forever.
            if (allowTransportRestart && shouldMoveTo(wanted) && restartJob?.isActive != true) {
                Twig.info { "DarkIRC transport ${activeRoute?.transport} != $wanted; restarting" }
                restartForNetworkChange()
                return
            }
            val transport = activeRoute?.transport ?: wanted
            val connectedState = connectedStateFor(transport)
            refreshRunningDaemon(generation, status, connectedState)
            return
        }

        // If daemon is in a failed or stuck state, fully stop and drain before
        // restarting so the next start_darkirc is clean.
        if (status == "failed" || status == "stopping") {
            try {
                nativeGateway.stop()
            } catch (_: Exception) {
            }
        }

        // Two callers can both pass the check at the top (the app reconnecting while the
        // outgoing-queue worker reconnects after its stop). Only one may launch, or the job a
        // later stop() cancels is not the one running. stop() takes the same lock.
        synchronized(connectLaunchLock) {
            if (connectJob?.isActive != true) {
                connectJob =
                    scope.launch(Dispatchers.IO) {
                        runNativeDarkircSequence()
                    }
            }
        }
    }

    /**
     * The daemon is already running: raise the foreground service, nudge stalled peers and keep
     * the read job alive, off [connectLaunchLock]. Callers such as a network change reach this
     * while holding that lock, and [stop] must not wait for the nudge or the service start.
     * Each step rechecks [generation] and this job under the lock, so a refresh that [stop]
     * cancelled does nothing afterwards.
     */
    private fun refreshRunningDaemon(
        generation: Long,
        status: String,
        connectedState: DarkfiChatConnectionState,
    ) {
        val refresh =
            scope.launch(ioDispatcher) {
                val job = coroutineContext.job

                fun stillCurrent(): Boolean = job.isActive && generation == stopGeneration

                fun whileCurrent(effect: () -> Unit): Boolean =
                    synchronized(connectLaunchLock) {
                        if (!stillCurrent()) return false
                        effect()
                        true
                    }
                if (!raiseServiceForRefresh(::stillCurrent)) return@launch
                scope.launch(Dispatchers.IO) {
                    DarkircCryptoManager.syncContactsToNative(app)
                }
                nudgeStalledPeersIfCurrent(::stillCurrent)
                if (!whileCurrent { ensureReadJob(connectedState) }) return@launch
                if (readJob?.isActive == true) {
                    scope.launch(Dispatchers.IO) {
                        val currentStatus = runCatching { nativeGateway.status() }.getOrDefault(status)
                        val currentPhase = runCatching { nativeGateway.connectionPhase() }.getOrDefault("starting")
                        synchronized(connectLaunchLock) {
                            if (stillCurrent()) applyDarkircPhaseToUi(connectedState, currentPhase, currentStatus)
                        }
                    }
                }
            }
        synchronized(connectLaunchLock) {
            if (generation != stopGeneration) {
                refresh.cancel()
                return
            }
            refreshJob?.cancel()
            refreshJob = refresh
        }
    }

    private suspend fun runNativeDarkircSequence() {
        _canContinueWithoutNym.value = false
        setConnectionState(DarkfiChatConnectionState.Connecting)
        try {
            val route = chooseRoute()
            val transport = route.transport
            activeRoute = route
            // If a previous daemon is still winding down, wait for it to fully
            // stop before starting a new one, otherwise the native start is
            // rejected while the status is still "stopping".
            awaitDaemonNotRunning()

            // Nym and Tor need their SOCKS proxy carrying traffic before the daemon starts;
            // otherwise fail loudly rather than silently leaking over clearnet.
            val socksPort: Int? =
                when (transport) {
                    DarkircTransport.NYM -> resolveNymSocksPortOrNull()
                    DarkircTransport.TOR -> resolveTorSocksPortOrNull()
                    DarkircTransport.DIRECT -> 0
                }
            if (socksPort == null) {
                reportNoProxy(transport)
                return
            }

            startDaemon(currentCoroutineContext().job, transport, socksPort)

            // Nym's SOCKS proxy can be up while mixnet DNS never reaches the
            // lilith seeds, so the phase stays waiting_for_peers. A direct
            // connection would work but shows them the user's IP address, so
            // the user decides. Until then chat keeps trying over Nym.
            if (transport == DarkircTransport.NYM && nymPeersNeverArrived()) {
                offerDirectConnection(transport)
            }

            // Poll fine-grained phase so UI stays on Connecting until peers + DAG sync.
            // The connected posture must reflect the transport actually in use
            // so the UI's network indicator is honest.
            // The foreground service starts off the lock, so a stop can land while it starts.
            val connect = currentCoroutineContext().job
            synchronized(connectLaunchLock) {
                connect.ensureActive()
                ensureReadJob(connectedStateFor(transport))
            }
        } catch (e: CancellationException) {
            // Whoever ended this connect has set the state already.
            throw e
        } catch (e: Exception) {
            Twig.error(e) { "DarkIRC connect failed via FFI" }
            _embeddedNodeStatus.value = EmbeddedDarkircNodeStatus.Failed
            setConnectionState(DarkfiChatConnectionState.Error)
            _diagnosticDetail.value = ChatText.STATUS_FAILED
        }
    }

    /** Chat P2P follows the app network, unless the user chose a direct connection for this session. */
    private fun chooseRoute(): ChatRoute {
        val wanted = wantedRoute()
        // The user agreed to go on without Nym. That is no consent for a session that should use Tor.
        if (wanted.transport != DarkircTransport.NYM) chatSessionDirectFallback = false
        val direct = !preferences.disableDirectConnection && chatSessionDirectFallback
        _diagnosticDetail.value = if (direct) ChatText.STATUS_NYM_FALLBACK else ChatText.STATUS_CONNECTING
        return if (direct) wanted.copy(transport = DarkircTransport.DIRECT) else wanted
    }

    /** What the settings ask for now. */
    private fun wantedRoute(): ChatRoute {
        val wanted = chatTransportFor(SessionTransport.effective(preferences))
        val embeddedTor = wanted == DarkircTransport.TOR && preferences.useEmbeddedTor
        return ChatRoute(
            transport = wanted,
            wanted = wanted,
            configuredPort =
                when (wanted) {
                    DarkircTransport.NYM -> preferences.nymSocksPort
                    DarkircTransport.TOR -> preferences.socksPort
                    DarkircTransport.DIRECT -> 0
                },
            embeddedTor = embeddedTor,
            proxyLogin = if (embeddedTor || wanted == DarkircTransport.NYM) nativeGateway.proxyLogin() else null,
        )
    }

    private fun reportNoProxy(transport: DarkircTransport) {
        offerDirectConnection(transport)
        _embeddedNodeStatus.value = EmbeddedDarkircNodeStatus.Failed
        setConnectionState(DarkfiChatConnectionState.Error)
        _diagnosticDetail.value =
            if (transport == DarkircTransport.NYM) {
                ChatText.STATUS_NYM_NOT_CONNECTED
            } else {
                ChatText.STATUS_TOR_UNREACHABLE
            }
    }

    /** Starts the daemon for [connect], unless a stop has cancelled that during the wait for the proxy. */
    private fun startDaemon(
        connect: Job,
        transport: DarkircTransport,
        socksPort: Int,
    ) {
        val datastore = darkircDatastoreDir()
        datastore.mkdirs()
        // Register DM contacts in native daemon memory without writing secrets to disk,
        // and apply persisted darkirc DAG / fast-mode configuration before starting.
        DarkircCryptoManager.syncContactsToNative(app)
        runCatching {
            nativeGateway.configure(
                preferences.darkircDagsCount.toUInt(),
                preferences.darkircFastMode,
            )
        }.onFailure { Twig.warn(it) { "configureDarkirc before start failed" } }
        synchronized(connectLaunchLock) {
            connect.ensureActive()
            nativeGateway.start(
                datastorePath = datastore.absolutePath,
                transport = transport,
                socksPort = socksPort.toUShort(),
                callback = daemonEvents(),
            )
            _embeddedNodeStatus.value = EmbeddedDarkircNodeStatus.Starting
        }
        // Raise FGS while chat is active in foreground so Android does not suspend P2P sockets.
        // Outside the lock, so stop() does not wait for the service start.
        if (preferences.runEmbeddedDarkirc && isAppInForeground()) {
            DarkircDaemonService.start(app)
            synchronized(connectLaunchLock) {
                // A newer connection may have raised the service again; only undo it if chat is still stopped.
                if (!connect.isActive && chatIsStopped()) DarkircDaemonService.stop(app)
            }
        }
    }

    private fun daemonEvents(): DarkircEventCallback =
        object : DarkircEventCallback {
            override fun onMessage(
                eventId: String,
                channel: String,
                nick: String,
                message: String,
                timestamp: ULong,
                isOutgoing: Boolean,
            ) = ingestIncomingMessage(
                ChatChannelMessage(
                    eventId = eventId,
                    channel = channel,
                    nick = nick,
                    text = message,
                    timestampMs = timestamp.toLong(),
                    isOutgoing = isOutgoing,
                ),
            )

            override fun onDelivered(
                channel: String,
                messageId: String,
            ) = handleDelivered(messageId)
        }

    /**
     * Resolve a reachable Tor SOCKS5 port for the chat daemon, or null if none
     * is available. Uses the same [AppTorCoordinator] path as wallet routing so
     * we wait for Arti to finish bootstrapping (not only TCP bind).
     */
    private suspend fun resolveNymSocksPortOrNull(): Int? {
        _diagnosticDetail.value = ChatText.STATUS_WAITING_FOR_NYM
        return nativeGateway.nymSocksPort(app)
    }

    private fun connectedStateFor(transport: DarkircTransport): DarkfiChatConnectionState =
        when (transport) {
            DarkircTransport.NYM -> DarkfiChatConnectionState.ConnectedViaNym
            DarkircTransport.TOR -> DarkfiChatConnectionState.ConnectedViaTor
            DarkircTransport.DIRECT -> DarkfiChatConnectionState.ConnectedDirect
        }

    private suspend fun resolveTorSocksPortOrNull(): Int? {
        _diagnosticDetail.value = ChatText.STATUS_WAITING_FOR_TOR
        return com.nighthawkapps.lib.android.sdk.tor.AppTorCoordinator
            .ensureSocksReady(app)
    }

    /** Caller holds [connectLaunchLock], so a stop cannot land between its check and this launch. */
    private fun ensureReadJob(connectedState: DarkfiChatConnectionState) {
        if (readJob?.isActive == true) return
        readJob =
            scope.launch(Dispatchers.IO) {
                var peerStallPolls = 0
                while (isActive) {
                    val status = runCatching { nativeGateway.status() }.getOrDefault("not_running")
                    when (status) {
                        "failed" -> {
                            val phase = runCatching { nativeGateway.connectionPhase() }.getOrNull()
                            Twig.warn { "DarkIRC: readJob observed status=failed phase=$phase" }
                            setConnectionState(DarkfiChatConnectionState.Error)
                            _embeddedNodeStatus.value = EmbeddedDarkircNodeStatus.Failed
                            break
                        }

                        "running", "starting" -> {
                            val wasConnected = _connectionState.value.isConnected
                            val phase = runCatching { nativeGateway.connectionPhase() }.getOrDefault("starting")
                            applyDarkircPhaseToUi(connectedState, phase, status)
                            if (phase == "waiting_for_peers") {
                                peerStallPolls += 1
                                if (DarkircReconnectPolicy.shouldNudgePeers(peerStallPolls)) {
                                    maybeNudgeStalledPeers()
                                }
                            } else {
                                peerStallPolls = 0
                            }
                            val nowConnected = _connectionState.value.isConnected
                            if (nowConnected && (!wasConnected || outgoingQueue.loadAll().any { it.delivery == "queued" })) {
                                drainOutgoingQueue()
                                startResendTicker()
                            }
                            if (nowConnected && (!wasConnected || !pendingCallSignals.isEmpty())) {
                                drainPendingCallSignals()
                            }
                            if (nowConnected && !wasConnected) {
                                calls.onReconnected()
                            }
                        }

                        "stopping", "not_running" -> {
                            setConnectionState(DarkfiChatConnectionState.Disconnected)
                            _embeddedNodeStatus.value = EmbeddedDarkircNodeStatus.NotUsed
                            break
                        }
                    }
                    delay(2000)
                }
            }
    }

    /**
     * Map native `darkirc_connection_phase` onto UI connection state.
     * Only reports Connected when phase is `connected` — earlier phases stay Connecting.
     */
    private fun applyDarkircPhaseToUi(
        connectedState: DarkfiChatConnectionState,
        phaseOverride: String? = null,
        daemonStatus: String? = null,
    ) {
        val rawPhase =
            phaseOverride ?: runCatching { nativeGateway.connectionPhase() }.getOrDefault("starting")
        val status = daemonStatus ?: runCatching { nativeGateway.status() }.getOrDefault("not_running")
        val phase =
            if (rawPhase == "stopped" && (status == "running" || status == "starting")) {
                "starting"
            } else {
                rawPhase
            }
        _diagnosticDetail.value =
            when (phase) {
                "connected" -> null
                else -> DarkircPhaseLabels.progressMessage(phase)
            }
        when (phase) {
            "connected" -> {
                _canContinueWithoutNym.value = false
                setConnectionState(connectedState)
                _embeddedNodeStatus.value = EmbeddedDarkircNodeStatus.Running
            }

            "failed" -> {
                setConnectionState(DarkfiChatConnectionState.Error)
                _embeddedNodeStatus.value = EmbeddedDarkircNodeStatus.Failed
            }

            "stopped", "stopping" -> {
                setConnectionState(DarkfiChatConnectionState.Disconnected)
                _embeddedNodeStatus.value = EmbeddedDarkircNodeStatus.NotUsed
            }

            else -> {
                setConnectionState(DarkfiChatConnectionState.Connecting)
                _embeddedNodeStatus.value = EmbeddedDarkircNodeStatus.Starting
            }
        }
        refreshOutboundSlots(phase)
    }

    private fun darkircDatastoreDir(): File = File(File(app.filesDir, "darkirc"), "darkirc_db")

    fun refreshOutboundSlots(phase: String? = null) {
        val resolvedPhase =
            phase ?: runCatching { nativeGateway.connectionPhase() }.getOrDefault("stopped")
        val running =
            runCatching { nativeGateway.status() }.getOrDefault("not_running") in
                setOf("running", "starting")
        val nativeJson =
            runCatching { darkircOutboundSlots() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
        val json = nativeJson ?: OutboundPeerSlots.readFile(darkircDatastoreDir())
        _outboundSlots.value = OutboundPeerSlots.resolve(json, resolvedPhase, running)
    }

    suspend fun restartDaemon(): Boolean {
        val generation = synchronized(connectLaunchLock) { stopGeneration }
        return withContext(Dispatchers.IO) {
            headlessOwnership.claimedByOtherCaller()
            runCatching {
                nativeGateway.configure(
                    preferences.darkircDagsCount.toUInt(),
                    preferences.darkircFastMode,
                )
            }
            // A stop that landed while this restart was starting must not stop a newer connection.
            val stoppedForRestart =
                synchronized(connectLaunchLock) {
                    if (generation != stopGeneration) {
                        false
                    } else {
                        stopDaemon()
                        true
                    }
                }
            if (!stoppedForRestart) return@withContext false
            awaitDaemonNotRunning()
            // Under the launch lock and as the connect job, so a stop() can cancel it.
            val restart = currentCoroutineContext()
            val launched =
                synchronized(connectLaunchLock) {
                    restart.ensureActive()
                    if (generation != stopGeneration) {
                        null
                    } else {
                        connectJob?.takeIf { it.isActive }
                            ?: scope.launch(ioDispatcher) { runNativeDarkircSequence() }.also { connectJob = it }
                    }
                } ?: return@withContext false
            launched.join()
            runCatching { nativeGateway.status() in setOf("running", "starting") }.getOrDefault(false)
        }
    }

    suspend fun configureAndMaybeRestart(
        dagsCount: Int,
        fastMode: Boolean,
        restart: Boolean,
    ): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                nativeGateway.configure(dagsCount.toUInt(), fastMode)
            }.onFailure { Twig.warn(it) { "configureDarkirc failed" } }
            if (restart) {
                restartDaemon()
            } else {
                true
            }
        }

    suspend fun connectAndDrainHeadless(timeoutMs: Long = 60_000L): Boolean =
        withContext(Dispatchers.IO) {
            val pending = outgoingQueue.loadAll()
            if (pending.none { it.delivery != "failed" }) {
                if (pending.isEmpty()) {
                    WorkManager.getInstance(app).cancelUniqueWork(OutgoingChatReconnectWorker.UNIQUE_WORK_NAME)
                }
                return@withContext true
            }
            headlessOwnership.runHeadlessDrain(
                host = headlessDrainHost,
                timeoutMs = timeoutMs,
                ackWaitMs = HEADLESS_ACK_WAIT_MS,
            )
        }

    /** The controller as the outgoing-queue worker's drain sees it; its connect claims nothing. */
    private val headlessDrainHost =
        object : HeadlessDrainHost {
            override fun daemonStatus(): String? = runCatching { nativeGateway.status() }.getOrNull()

            override fun connectionPhase(): String = runCatching { nativeGateway.connectionPhase() }.getOrDefault("stopped")

            override fun connectInFlight(): Boolean = connectJob?.isActive == true

            override fun connect() = connectOrRetry(allowTransportRestart = true)

            override suspend fun drainQueue(): Boolean = drainOutgoingQueue()

            override fun awaitingAck(): Boolean = outgoingQueue.loadAll().any { it.delivery == "awaiting_ack" }

            override fun appInForeground(): Boolean = isAppInForeground()

            override fun callInProgress(): Boolean = isCallInProgress()

            override fun keepAliveServiceActive(): Boolean = DarkircDaemonService.isActive

            override fun stop() = this@DarkfiChatController.stop()
        }

    /**
     * Persist Tor on/off as the app network and restart the EventGraph so the HUD switch is real.
     * SOCKS still comes from Settings → Network privacy.
     */
    fun applyChatTransport(useTor: Boolean) {
        preferences.useTorForChat = useTor
        restartIfNetworkChanged()
    }

    /**
     * Reconnect entry point: restarts the daemon when the app network no longer matches the
     * transport it runs on, otherwise behaves like [connectOrRetry]. Used by the chat screen's
     * Retry, the transport switch and the keep-alive nudge, so it takes the daemon over from the
     * outgoing-queue worker.
     */
    fun restartIfNetworkChanged() {
        headlessOwnership.claimedByOtherCaller()
        restartForNetworkChange()
    }

    /** [restartIfNetworkChanged] without claiming the daemon, for the connect path itself. */
    private fun restartForNetworkChange() {
        // Captured before the state reads, so a stop that lands before the lock is visible below.
        val generation = synchronized(connectLaunchLock) { stopGeneration }
        _useTorForChat.value = preferences.useTorForChat
        val wanted = wantedRoute()
        val route = activeRoute
        // A connect that still waits for its proxy would otherwise start on the old network.
        val inUse = connectJob?.isActive == true || nativeGateway.status() in setOf("running", "starting")
        val stays = route == null || route == wanted || directFallbackMatches(wanted.transport)
        synchronized(connectLaunchLock) {
            // A stop that landed after the capture above must not reconnect or restart.
            if (generation == stopGeneration) {
                if (!inUse) {
                    launchConnectJob()
                } else if (stays) {
                    refreshRunningDaemonIfRunning(generation)
                } else {
                    Twig.info { "DarkIRC: app network changed (${route?.transport} -> ${wanted.transport}), restarting daemon" }
                    if (restartJob?.isActive != true) {
                        val restartGeneration = generation
                        restartJob =
                            scope.launch(Dispatchers.IO) {
                                if (!stopDaemonForRestart(restartGeneration, coroutineContext.job)) return@launch
                                awaitDaemonNotRunning()
                                // Cancellation is cooperative: check it atomically with launching the new connection.
                                synchronized(connectLaunchLock) {
                                    coroutineContext.ensureActive()
                                    launchConnectJob()
                                }
                            }
                    }
                }
            }
        }
    }

    private fun offerDirectConnection(failed: DarkircTransport) {
        _canContinueWithoutNym.value = failed == DarkircTransport.NYM && !preferences.disableDirectConnection
    }

    /** The user accepts that the chat servers see their IP address, for chat only and until it stops. */
    fun continueWithoutNym() {
        // Captured before the offer is consumed, so a stop before the lock is visible below.
        val generation = synchronized(connectLaunchLock) { stopGeneration }
        if (preferences.disableDirectConnection || !_canContinueWithoutNym.compareAndSet(true, false)) return
        synchronized(connectLaunchLock) {
            if (generation != stopGeneration) return
            restartJob?.cancel()
            val restartGeneration = generation
            restartJob =
                scope.launch(Dispatchers.IO) {
                    if (!stopDaemonForRestart(restartGeneration, coroutineContext.job)) return@launch
                    awaitDaemonNotRunning()
                    synchronized(connectLaunchLock) {
                        coroutineContext.ensureActive()
                        chatSessionDirectFallback = true
                        launchConnectJob()
                    }
                }
        }
    }

    /** Caller holds [connectLaunchLock]. True when no connection is starting or running. */
    private fun chatIsStopped(): Boolean =
        connectJob?.isActive != true &&
            runCatching { nativeGateway.status() }.getOrDefault("not_running") !in setOf("running", "starting")

    /**
     * Raises the foreground service for a refresh, off [connectLaunchLock], so [stop] does not wait
     * for it. Returns false when the refresh is no longer current and nothing else was done.
     */
    private fun raiseServiceForRefresh(stillCurrent: () -> Boolean): Boolean {
        val raiseService =
            synchronized(connectLaunchLock) {
                stillCurrent() && preferences.runEmbeddedDarkirc && isAppInForeground()
            }
        if (raiseService) {
            DarkircDaemonService.start(app)
            // stop() stops the service under the lock; undo a start that raced past it.
            synchronized(connectLaunchLock) {
                // A newer connection may have raised the service again; only undo it if chat is still stopped.
                if (!stillCurrent() && chatIsStopped()) DarkircDaemonService.stop(app)
            }
            return true
        }
        return synchronized(connectLaunchLock) { stillCurrent() }
    }

    /**
     * Starts the connect job unless one is running. Callers hold [connectLaunchLock] and have
     * already checked the stop generation and cancellation, so this only registers the job:
     * the status read and a stop of a failed daemon run inside the job, not under the lock.
     */
    private fun launchConnectJob() {
        if (!preferences.runEmbeddedDarkirc) {
            stop()
            return
        }
        if (connectJob?.isActive == true) return
        connectJob =
            scope.launch(ioDispatcher) {
                val connect = coroutineContext.job
                val status = runCatching { nativeGateway.status() }.getOrDefault("not_running")
                // If daemon is in a failed or stuck state, fully stop and drain before
                // restarting so the next start_darkirc is clean.
                if (status == "failed" || status == "stopping") {
                    // Under the lock, so this cannot stop a connection started after a later stop().
                    synchronized(connectLaunchLock) {
                        if (connect.isActive && connectJob === connect) {
                            try {
                                nativeGateway.stop()
                            } catch (_: Exception) {
                            }
                        }
                    }
                }
                runNativeDarkircSequence()
            }
    }

    /**
     * [refreshRunningDaemon] for a network change that keeps its route. The daemon may have
     * stopped since the network change read its status, and then this connects instead.
     */
    private fun refreshRunningDaemonIfRunning(generation: Long) {
        refreshJob?.cancel()
        refreshJob =
            scope.launch(ioDispatcher) {
                val job = coroutineContext.job
                val status = runCatching { nativeGateway.status() }.getOrDefault("not_running")
                if (status == "running" || status == "starting") {
                    val wanted = chatTransportFor(SessionTransport.effective(preferences))
                    refreshRunningDaemon(generation, status, connectedStateFor(activeRoute?.transport ?: wanted))
                } else {
                    synchronized(connectLaunchLock) {
                        if (job.isActive && generation == stopGeneration) launchConnectJob()
                    }
                }
            }
    }

    private fun shouldMoveTo(wanted: DarkircTransport): Boolean =
        activeRoute.let { it != null && it.transport != wanted } && !directFallbackMatches(wanted)

    /** True when the running session is the direct connection the user chose instead of [wanted]. */
    private fun directFallbackMatches(wanted: DarkircTransport): Boolean =
        chatSessionDirectFallback &&
            !preferences.disableDirectConnection &&
            activeRoute.let { it?.transport == DarkircTransport.DIRECT && it.wanted == wanted }

    /**
     * True when Nym stays on `waiting_for_peers` (or dies) for [limitMs].
     * A phase that has started syncing is not a stall.
     */
    private suspend fun nymPeersNeverArrived(limitMs: Long = 25_000L): Boolean {
        val deadline = System.currentTimeMillis() + limitMs
        var peerSince = 0L
        while (System.currentTimeMillis() < deadline) {
            val status = runCatching { nativeGateway.status() }.getOrDefault("not_running")
            val phase = runCatching { nativeGateway.connectionPhase() }.getOrDefault("stopped")
            if (status == "failed") return true
            if (
                phase == "connected" ||
                phase == "static_sync" ||
                phase == "syncing_dag" ||
                phase == "loading_history"
            ) {
                return false
            }
            if (phase == "waiting_for_peers") {
                if (peerSince == 0L) peerSince = System.currentTimeMillis()
                _diagnosticDetail.value = ChatText.STATUS_LOOKING_FOR_PEERS
                if (System.currentTimeMillis() - peerSince >= limitMs) return true
            }
            delay(1_000L)
        }
        val phase = runCatching { nativeGateway.connectionPhase() }.getOrDefault("waiting_for_peers")
        return phase == "waiting_for_peers" || phase == "starting" || phase == "stopped"
    }

    private suspend fun awaitDaemonNotRunning(timeoutMs: Long = 5_000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            when (nativeGateway.status()) {
                "not_running", "failed" -> return

                // If the daemon is stuck in 'starting' for the full timeout,
                // break out so the caller can decide to force-proceed.
                else -> delay(200)
            }
        }
        Twig.warn {
            "awaitDaemonNotRunning timed out (status=${nativeGateway.status()}). " +
                "A start after a stop has been pending replaces a stuck daemon."
        }
    }

    /** Stops chat until the next connect: also a restart that is under way, and the resends. */
    fun stop() {
        synchronized(connectLaunchLock) {
            stopGeneration++
            restartJob?.cancel()
            restartJob = null
            refreshJob?.cancel()
            refreshJob = null
            resendTicker?.cancel()
            resendTicker = null
            stopDaemon()
        }
    }

    private fun stopDaemon() {
        // Under the launch lock, so a connect lands wholly before this stop (and is cancelled
        // here) or wholly after it, never with its job dropped half way. stopDarkirc() does not
        // wait for the daemon, so the lock is held only briefly.
        synchronized(connectLaunchLock) {
            chatSessionDirectFallback = false
            _canContinueWithoutNym.value = false
            connectJob?.cancel()
            connectJob = null
            readJob?.cancel()
            readJob = null
            setConnectionState(DarkfiChatConnectionState.Disconnected)
            _diagnosticDetail.value = null
            _embeddedNodeStatus.value = EmbeddedDarkircNodeStatus.NotUsed
            try {
                nativeGateway.stop()
            } catch (e: Exception) {
                Twig.error(e) { "Failed to stop darkirc daemon" }
            }
            DarkircDaemonService.stop(app)
        }
    }

    /**
     * Stops the daemon for a restart, unless [stop] already ran or this restart was cancelled.
     * The check and the stop share [connectLaunchLock], so a connection started after that stop
     * is not stopped by the restart that the stop cancelled.
     */
    private fun stopDaemonForRestart(
        generation: Long,
        restart: Job,
    ): Boolean {
        val stopped =
            synchronized(connectLaunchLock) {
                if (!restart.isActive || generation != stopGeneration) {
                    false
                } else {
                    stopDaemon()
                    true
                }
            }
        return stopped
    }

    /**
     * Stop the daemon and wait for it to reach `not_running` / `failed` before
     * returning. Use this when you need to immediately restart — plain [stop]
     * is fire-and-forget, which can leave the daemon in `stopping` when
     * [connectOrRetry] runs.
     */
    suspend fun stopAndAwait(timeoutMs: Long = 5_000) {
        // Not stop(): this waits for the daemon to stop without counting as an explicit stop.
        stopDaemon()
        awaitDaemonNotRunning(timeoutMs)
    }

    /**
     * DarkIRC replays its whole history at every start. What a full thread has already let go
     * would come back below its newest messages, and look new.
     */
    private fun wasTrimmed(
        kept: List<ChatChannelMessage>,
        msg: ChatChannelMessage,
    ) = kept.size >= ChatHistoryStore.MAX_PER_THREAD && msg.timestampMs < kept.minOf { it.timestampMs }

    private fun ingestIncomingMessage(rawMsg: ChatChannelMessage) {
        if (ChatWalletFrames.isClueKeyFrame(rawMsg.text)) return
        // Deduplicate: skip if this event was already delivered (nhmsg: IDs compared case-insensitively).
        val dedupId = canonicalDedupEventId(rawMsg.eventId)
        synchronized(seenEventIds) {
            if (!seenEventIds.add(dedupId)) return
            // Prune to cap memory — oldest entries are evicted when set grows
            // beyond 10k. LinkedHashSet preserves insertion order.
            if (seenEventIds.size > SEEN_EVENT_IDS_MAX) {
                val it = seenEventIds.iterator()
                while (seenEventIds.size > SEEN_EVENT_IDS_MAX - 1000 && it.hasNext()) {
                    it.next()
                    it.remove()
                }
            }
        }
        val decrypted =
            DarkfiChatCrypto.decryptMessageIfPossible(
                app,
                rawMsg,
                delegateWireCryptoToDaemon = true,
            )
        val canonicalChannel = resolveContactTarget(decrypted.channel)
        val routed =
            if (canonicalChannel != decrypted.channel) {
                decrypted.copy(channel = canonicalChannel)
            } else {
                decrypted
            }
        if (ChatWalletFrames.isClueKeyFrame(routed.text)) return
        val isPaymentNotice = ChatWalletFrames.isPaymentNoticeFrame(routed.text)
        if (isPaymentNotice && routed.channel.trim().startsWith("#")) return
        val msg =
            if (routed.isOutgoing && routed.nick.isBlank()) {
                routed.copy(nick = preferences.ensureIrcNickname())
            } else {
                routed
            }
        if (NhCallSignal
                .isCallFrame(msg.text)
        ) {
            // Calls only ride a contact's encrypted DM. A public `#channel` line is
            // unauthenticated (anyone can post it): never ring, never render.
            if (msg.channel.trim().startsWith("#")) return
            if (!msg.isOutgoing) calls.onFrame(msg.channel, msg.text)
            // Never render or persist NHCALL2: lines as chat bubbles (even if expired or malformed).
            return
        }
        var alreadyShown = false
        _messagesByChannel.update { cur ->
            val existing = cur[msg.channel].orEmpty()
            // A resent DM keeps its delivery id, so its echo can arrive after the copy restored
            // from history. Showing it twice would also crash the thread's keyed list.
            alreadyShown =
                existing.any { canonicalDedupEventId(it.eventId) == dedupId } || wasTrimmed(existing, msg)
            if (alreadyShown) return@update cur
            val next = cur.toMutableMap()
            // Drop optimistic local/queued echo once the real EventGraph id arrives.
            next[msg.channel] = (pruneOptimisticMatch(existing, msg) + msg).takeLast(ChatHistoryStore.MAX_PER_THREAD)
            next
        }
        if (alreadyShown) return
        ChatHistoryStore.append(app, msg)
        val preview =
            if (isPaymentNotice) {
                app.getString(com.nighthawkapps.lib.android.sdk.R.string.chat_payment_notice_preview)
            } else {
                msg.text
            }
        ChatMessageNotifier.maybeNotify(
            context = app,
            channel = msg.channel,
            nick = msg.nick,
            preview = preview,
            isOutgoing = msg.isOutgoing,
            timestampMs = msg.timestampMs,
            ownNick = preferences.ensureIrcNickname(),
        )
        if (!msg.channel.startsWith("#")) {
            DmConversationStore.touchMessage(
                app,
                msg.channel,
                preview = "${msg.nick}: $preview",
                atMs = msg.timestampMs,
                incrementUnread = !msg.isOutgoing,
            )
            refreshDmStateFromDisk()
        }
    }

    private fun recordLocalOutgoing(
        contactLabel: String,
        plaintext: String,
    ): String {
        val nick = preferences.ensureIrcNickname()
        val eventId = "local-${System.nanoTime()}"
        val line =
            ChatChannelMessage(
                eventId = eventId,
                channel = contactLabel,
                nick = nick,
                text = plaintext,
                timestampMs = System.currentTimeMillis(),
                isOutgoing = true,
            )
        _messagesByChannel.update { cur ->
            val next = cur.toMutableMap()
            next[contactLabel] = next[contactLabel].orEmpty() + line
            next
        }
        if (!contactLabel.startsWith("#")) {
            DmConversationStore.touchMessage(
                app,
                contactLabel,
                preview = "$nick: $plaintext",
                atMs = line.timestampMs,
            )
            refreshDmStateFromDisk()
        }
        ChatHistoryStore.append(app, line)
        return eventId
    }

    private fun retagOutgoing(
        channel: String,
        eventId: String,
        prefix: String,
    ) {
        _messagesByChannel.update { cur ->
            val next = cur.toMutableMap()
            next[channel] =
                next[channel].orEmpty().map { line ->
                    if (line.eventId == eventId) {
                        line.copy(eventId = "$prefix-${line.eventId.substringAfter('-', line.eventId)}")
                    } else {
                        line
                    }
                }
            next
        }
    }

    private fun retagFirstQueuedOutgoing(
        channel: String,
        text: String,
        prefix: String,
    ) {
        _messagesByChannel.update { cur ->
            val next = cur.toMutableMap()
            var retagged = false
            next[channel] =
                next[channel].orEmpty().map { line ->
                    if (!retagged && line.eventId.startsWith("queued-") && line.text == text) {
                        retagged = true
                        line.copy(eventId = "$prefix-${line.eventId.substringAfter('-', line.eventId)}")
                    } else {
                        line
                    }
                }
            next
        }
    }

    internal fun handleDelivered(messageId: String) {
        ChatDeliveryStore.markDelivered(app, messageId)
        outgoingQueue.removeByDeliveryId(messageId)
        if (outgoingQueue.loadAll().isEmpty()) {
            nativeGateway.cancelReconnectWork(app)
        }
    }

    /** While the app runs, resend unacknowledged DMs as they fall due. */
    private fun startResendTicker() {
        if (resendTicker?.isActive == true) return
        resendTicker =
            scope.launch(ioDispatcher) {
                while (true) {
                    delay(RESEND_TICK_MS)
                    if (outgoingQueue.loadAll().any { it.delivery == "awaiting_ack" }) {
                        drainOutgoingQueue()
                    }
                }
            }
    }

    /** One run at a time: two at once would both send the same queued message. */
    internal fun drainOutgoingQueue(): Boolean =
        synchronized(outboxDrainLock) {
            drainOutgoingQueueLocked()
        }

    private fun drainOutgoingQueueLocked(): Boolean {
        val pending = outgoingQueue.loadAll().filter { it.delivery != "failed" }
        val status = runCatching { nativeGateway.status() }.getOrDefault("not_running")
        val phase = runCatching { nativeGateway.connectionPhase() }.getOrDefault("stopped")
        if (pending.isNotEmpty() && isReadyForImmediateSend(status, phase)) {
            for (rec in pending) {
                if (!trySendQueuedRecord(rec)) break
            }
        }
        val remaining = outgoingQueue.loadAll()
        if (remaining.isEmpty()) {
            nativeGateway.cancelReconnectWork(app)
        }
        // Sent and awaiting acknowledgement counts as drained; resends follow their schedule.
        return remaining.none { it.delivery == "queued" || it.delivery == "sending" }
    }

    private fun trySendQueuedRecord(rec: PendingOutgoingChatRecord): Boolean {
        val currentStatus = runCatching { nativeGateway.status() }.getOrDefault("not_running")
        val currentPhase = runCatching { nativeGateway.connectionPhase() }.getOrDefault("stopped")
        if (!isReadyForImmediateSend(currentStatus, currentPhase)) {
            return false
        }
        if (rec.deliveryId != null) return resendIfDue(rec)
        outgoingQueue.updateDelivery(rec.id, "sending")
        return try {
            val targetChan = resolveContactTarget(rec.channelNormalized)
            val body =
                DarkfiChatCrypto.encryptMessageIfPossible(
                    app,
                    targetChan,
                    rec.textSanitized,
                    delegateWireCryptoToDaemon = true,
                )
            val nick = preferences.ensureIrcNickname()
            val deliveryId = sendRegisteringContacts(targetChan, nick, body)
            if (deliveryId.isEmpty() || ChatDeliveryStore.isDelivered(app, deliveryId)) {
                outgoingQueue.remove(rec.id)
            } else {
                outgoingQueue.update(rec.id) { awaitingAck(it, deliveryId) }
                if (ChatDeliveryStore.isDelivered(app, deliveryId)) {
                    outgoingQueue.remove(rec.id)
                }
            }
            retagFirstQueuedOutgoing(rec.channelNormalized, rec.textSanitized, "local")
            notifyPaymentRequestDelivered(rec.channelNormalized, rec.textSanitized)
            true
        } catch (e: Exception) {
            handleQueuedSendFailure(rec, e)
        }
    }

    private fun handleQueuedSendFailure(
        rec: PendingOutgoingChatRecord,
        error: Exception,
    ): Boolean {
        val stillReady =
            isReadyForImmediateSend(
                runCatching { nativeGateway.status() }.getOrDefault("not_running"),
                runCatching { nativeGateway.connectionPhase() }.getOrDefault("stopped"),
            )
        if (!stillReady) {
            outgoingQueue.updateDelivery(rec.id, "queued")
            Twig.warn(error) { "Stopping drain at ${rec.id}" }
            return false
        }
        outgoingQueue.updateDelivery(rec.id, "failed")
        retagFirstQueuedOutgoing(rec.channelNormalized, rec.textSanitized, "failed")
        Twig.warn(error) { "Marking outgoing record ${rec.id} failed; continuing drain" }
        return true
    }

    /** Sent and waiting for the contact's acknowledgement; first resend per blackhawk's schedule. */
    private fun awaitingAck(
        rec: PendingOutgoingChatRecord,
        deliveryId: String,
    ): PendingOutgoingChatRecord =
        rec.copy(
            delivery = "awaiting_ack",
            deliveryId = deliveryId,
            attempts = 0,
            nextAttemptAtMs = System.currentTimeMillis() + retryDelayMs(0),
        )

    private fun retryDelayMs(attempt: Int): Long =
        (nativeGateway.retryDelaySecs(attempt.toUInt())?.toLong() ?: -1L).let {
            if (it < 0) -1L else it * MILLIS_PER_SECOND
        }

    /**
     * Resend an unacknowledged DM under its delivery id once it is due. The contact
     * shows one message however many copies arrive. Gives up (failed) after a week.
     * Returns false only when the daemon is no longer ready, so the drain stops.
     */
    internal fun resendIfDue(rec: PendingOutgoingChatRecord): Boolean {
        val deliveryId = rec.deliveryId ?: return true
        if (ChatDeliveryStore.isDelivered(app, deliveryId)) {
            outgoingQueue.remove(rec.id)
            return true
        }
        if (System.currentTimeMillis() < rec.nextAttemptAtMs) return true
        val nextDelay = retryDelayMs(rec.attempts + 1)
        return try {
            val targetChan = resolveContactTarget(rec.channelNormalized)
            val nick = preferences.ensureIrcNickname()
            resendRegisteringContacts(targetChan, nick, rec.textSanitized, deliveryId)
            if (ChatDeliveryStore.isDelivered(app, deliveryId)) {
                outgoingQueue.remove(rec.id)
            } else {
                advanceResendRecord(rec, deliveryId, nextDelay, forceFail = false)
            }
            true
        } catch (e: Exception) {
            handleResendFailure(rec, deliveryId, nextDelay, e)
        }
    }

    private fun handleResendFailure(
        rec: PendingOutgoingChatRecord,
        deliveryId: String,
        nextDelay: Long,
        error: Exception,
    ): Boolean {
        val stillReady =
            isReadyForImmediateSend(
                runCatching { nativeGateway.status() }.getOrDefault("not_running"),
                runCatching { nativeGateway.connectionPhase() }.getOrDefault("stopped"),
            )
        if (!stillReady) {
            Twig.warn(error) { "Resend of ${rec.id} failed; retrying on the next drain" }
            return false
        }
        val contactMissing = error.message?.contains(DM_CONTACT_NOT_REGISTERED, ignoreCase = true) == true
        advanceResendRecord(rec, deliveryId, nextDelay, forceFail = contactMissing)
        Twig.warn(error) { "Resend of ${rec.id} failed while connected; continuing drain" }
        return true
    }

    private fun advanceResendRecord(
        rec: PendingOutgoingChatRecord,
        deliveryId: String,
        nextDelay: Long,
        forceFail: Boolean,
    ) {
        val failed = forceFail || nextDelay < 0
        outgoingQueue.update(rec.id) {
            if (failed) {
                it.copy(delivery = "failed", attempts = it.attempts + 1)
            } else {
                it.copy(attempts = it.attempts + 1, nextAttemptAtMs = System.currentTimeMillis() + nextDelay)
            }
        }
        if (failed) {
            retagOutgoing(rec.channelNormalized, ChatDeliveryLabel.ACKED_PREFIX + deliveryId, "failed")
        }
    }

    private fun recordNotice(
        contactLabel: String,
        text: ChatText,
        arg: String? = null,
    ) = recordSystemMessage(contactLabel, text.resolve(app, arg))

    private fun recordSystemMessage(
        contactLabel: String,
        plaintext: String,
    ) {
        val line =
            ChatChannelMessage(
                eventId = "system-${System.nanoTime()}",
                channel = contactLabel,
                nick = "System",
                text = plaintext,
                timestampMs = System.currentTimeMillis(),
            )
        _messagesByChannel.update { cur ->
            val next = cur.toMutableMap()
            next[contactLabel] = next[contactLabel].orEmpty() + line
            next
        }
    }

    /**
     * Send an `NHCALL2:` signaling frame over the peer's encrypted DarkIRC DM channel
     * without recording a chat bubble, history line, DM preview, or delayed outbox entry.
     */
    private fun sendCallSignal(
        peerLabel: String,
        wire: String,
    ) {
        val target = resolveContactTarget(peerLabel)
        if (target.isEmpty() || target.startsWith("#")) return
        scope.launch(callSignalDispatcher) {
            callSignalSendMutex.withLock {
                val kindTag = wire.take(CALL_KIND_TAG_LEN)
                val status = runCatching { nativeGateway.status() }.getOrDefault("not_running")
                val phase = runCatching { nativeGateway.connectionPhase() }.getOrDefault("stopped")
                if (!isReadyForImmediateSend(status, phase)) {
                    pendingCallSignals.enqueue(target, wire)
                    android.util.Log.w("DarkfiChatCall", "TX queued $kindTag offline ($status/$phase)")
                    Twig.warn { "DarkIRC call signal queued until reconnect ($status / $phase)" }
                    _diagnosticDetail.value = ChatText.CALL_RECONNECTING
                    maybeNudgeStalledPeers()
                    if (DarkircReconnectPolicy.shouldRequestReconnect(_connectionState.value, status, phase)) {
                        connectOrRetry(allowTransportRestart = true)
                    }
                    return@withLock
                }
                if (!sendCallSignalImmediate(target, wire, kindTag)) {
                    val curStatus = runCatching { nativeGateway.status() }.getOrDefault("not_running")
                    val curPhase = runCatching { nativeGateway.connectionPhase() }.getOrDefault("stopped")
                    if (!isReadyForImmediateSend(curStatus, curPhase)) {
                        pendingCallSignals.enqueue(target, wire)
                        _diagnosticDetail.value = ChatText.CALL_RECONNECTING
                    }
                }
            }
        }
    }

    private fun sendCallSignalImmediate(
        target: String,
        wire: String,
        kindTag: String = wire.take(CALL_KIND_TAG_LEN),
    ): Boolean =
        try {
            val nick = preferences.ensureIrcNickname()
            val wireBody =
                DarkfiChatCrypto.encryptMessageIfPossible(
                    app,
                    target,
                    wire,
                    delegateWireCryptoToDaemon = true,
                )
            sendRegisteringContacts(target, nick, wireBody)
            android.util.Log.i("DarkfiChatCall", "TX ok $kindTag")
            true
        } catch (e: Exception) {
            android.util.Log.e("DarkfiChatCall", "TX fail $kindTag: ${e.message}")
            Twig.error(e) { "FFI call signal send failed" }
            _diagnosticDetail.value = ChatText.CALL_UNREACHABLE
            false
        }

    /**
     * Sends via the daemon. Retries once, after re-registering DM contacts, only when the
     * daemon refused because the contact was not registered: that check runs before the DAG
     * insert, so nothing went out. Any other failure may come after the event was inserted,
     * and resending it would put a second copy (and a second ratchet step) on the wire.
     */
    private fun sendRegisteringContacts(
        target: String,
        nick: String,
        body: String,
    ): String =
        try {
            nativeGateway.sendMessage(target, nick, body)
        } catch (e: Exception) {
            if (e.message?.contains(DM_CONTACT_NOT_REGISTERED) != true) throw e
            nativeGateway.syncContactsToNative(app)
            nativeGateway.sendMessage(target, nick, body)
        }

    private fun resendRegisteringContacts(
        target: String,
        nick: String,
        body: String,
        deliveryId: String,
    ) {
        try {
            nativeGateway.resendMessage(target, nick, body, deliveryId)
        } catch (e: Exception) {
            if (e.message?.contains(DM_CONTACT_NOT_REGISTERED) != true) throw e
            nativeGateway.syncContactsToNative(app)
            nativeGateway.resendMessage(target, nick, body, deliveryId)
        }
    }

    private suspend fun drainPendingCallSignals() {
        callSignalSendMutex.withLock {
            if (pendingCallSignals.isEmpty()) return@withLock
            val status = runCatching { nativeGateway.status() }.getOrDefault("not_running")
            val phase = runCatching { nativeGateway.connectionPhase() }.getOrDefault("stopped")
            if (!isReadyForImmediateSend(status, phase)) return@withLock
            val activeCallId =
                com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.snapshot.value
                    ?.callId
            val nowUnixS = nowUnixSeconds()
            val items = pendingCallSignals.drainFresh(activeCallId = activeCallId, nowUnixS = nowUnixS)
            for (idx in items.indices) {
                val entry = items[idx]
                val curStatus = runCatching { nativeGateway.status() }.getOrDefault("not_running")
                val curPhase = runCatching { nativeGateway.connectionPhase() }.getOrDefault("stopped")
                if (!isReadyForImmediateSend(curStatus, curPhase)) {
                    pendingCallSignals.requeueFront(items.subList(idx, items.size))
                    return@withLock
                }
                if (!sendCallSignalImmediate(entry.peerLabel, entry.wire)) {
                    val afterStatus = runCatching { nativeGateway.status() }.getOrDefault("not_running")
                    val afterPhase = runCatching { nativeGateway.connectionPhase() }.getOrDefault("stopped")
                    if (!isReadyForImmediateSend(afterStatus, afterPhase)) {
                        pendingCallSignals.requeueFront(items.subList(idx, items.size))
                        return@withLock
                    }
                }
            }
        }
    }

    fun placeCall(
        peerLabel: String,
        video: Boolean
    ) {
        val target = resolveContactTarget(peerLabel)
        if (target.isEmpty() || target.startsWith("#")) return
        calls.place(target, video)
    }

    fun answerActiveCall(withVideo: Boolean? = null) = calls.answer(withVideo)

    /** Ends the call, or declines it while it rings. */
    fun hangupActiveCall() = calls.hangUp()

    fun toggleCallMute() = calls.toggleMute()

    fun toggleCallVideo() = calls.toggleVideo()

    fun attachRemoteVideoSurface(surface: android.view.Surface?) = calls.attachRemoteSurface(surface)

    fun setUiCameraAttached(attached: Boolean) = calls.setUiCameraAttached(attached)

    fun pushLocalCameraFrame(frame: CameraFrame) = calls.pushCameraFrame(frame)

    fun clearEndedCall() = calls.clearEnded()

    @Volatile
    var onPaymentRequestDelivered: (suspend (contactLabel: String, address: String) -> Unit)? = null

    private fun notifyPaymentRequestDelivered(
        channelNormalized: String,
        text: String,
    ) {
        if (channelNormalized.startsWith("#")) return
        val trimmed = text.trim()
        if (!trimmed.startsWith("drk:", ignoreCase = true)) return
        val addr =
            trimmed
                .substring(DRK_URI_PREFIX_LENGTH)
                .substringBefore('?')
                .substringBefore('#')
                .trim()
        if (addr.isEmpty() || !contactSupportsWalletFrames(channelNormalized)) return
        onPaymentRequestDelivered?.let { cb ->
            scope.launch(Dispatchers.IO) {
                runCatching { cb(channelNormalized, addr) }
            }
        }
    }

    fun sendToChannel(
        channel: String,
        text: String,
        onSent: (() -> Unit)? = null,
    ) {
        val normalized = resolveContactTarget(channel)
        if (normalized.isEmpty()) return
        val body = text.trim().takeIf { it.isNotEmpty() } ?: return
        if (ChatWalletFrames.isReservedWalletFrame(body)) {
            Twig.warn { "Refusing manual reserved wallet frame prefix" }
            return
        }

        // Slash commands as in the DarkFi manual.
        if (body.startsWith("/")) runCommand(normalized, body) else sendText(normalized, body, onSent)
    }

    private fun runCommand(
        channel: String,
        line: String,
    ) {
        val parts = line.split("\\s+".toRegex(), limit = 2)
        val arg = parts.getOrNull(1)?.trim().orEmpty()
        when (val command = parts.first().lowercase()) {
            "/nick" -> changeNick(channel, arg)
            "/join" -> joinChannel(channel, arg)
            "/part", "/leave" -> leaveChannel(channel)
            "/clear" -> clearChannel(channel)
            "/me" -> sendAction(channel, arg)
            "/msg" -> sendDirect(channel, arg)
            "/help" -> recordSystemMessage(channel, COMMAND_HELP.joinToString("\n") { it.resolve(app) })
            else -> recordNotice(channel, ChatText.COMMAND_UNKNOWN, command)
        }
    }

    private fun clearChannel(channel: String) {
        _messagesByChannel.update { it + (channel to emptyList()) }
        forgetReadMark(channel)
        scope.launch(ioDispatcher) { ChatHistoryStore.removeThread(app, channel) }
    }

    private fun changeNick(
        channel: String,
        nick: String,
    ) {
        if (nick.isEmpty() || nick.toByteArray().size > MAX_NICK_BYTES) {
            recordNotice(channel, ChatText.COMMAND_INVALID_NICK)
            return
        }
        val sanitized = DarkfiChatPreferences.sanitizeNickname(nick)
        preferences.ircNickname = sanitized
        recordNotice(channel, ChatText.NICK_CHANGED, sanitized)
    }

    private fun joinChannel(
        channel: String,
        name: String,
    ) {
        if (name.isEmpty()) {
            recordNotice(channel, ChatText.COMMAND_USAGE_JOIN)
            return
        }
        val target = if (name.startsWith("#")) name else "#$name"
        _joinedChannels.update { cur ->
            if (target !in cur) (cur + target).toMutableList() else cur
        }
        _selectedChannel.value = target
        recordNotice(target, ChatText.CHANNEL_JOINED, target)
    }

    private fun leaveChannel(channel: String) {
        _joinedChannels.update { cur -> cur.toMutableList().also { it.remove(channel) } }
        _messagesByChannel.update { it - channel }
        _joinedChannels.value.firstOrNull()?.let { _selectedChannel.value = it }
    }

    private fun sendAction(
        channel: String,
        action: String,
    ) {
        if (action.isEmpty()) {
            recordNotice(channel, ChatText.COMMAND_USAGE_ME)
            return
        }
        sendText(channel, "* ${preferences.ensureIrcNickname()} $action")
    }

    private fun sendDirect(
        channel: String,
        arg: String,
    ) {
        val (name, text) =
            DmChannelMatcher.splitMessageTarget(
                arg = arg,
                contactNames = _dmContacts.value.map { it.nick } + cachedWalletContacts.map { it.nickname },
            )
        val target = resolveContactTarget(name)
        if (target.isEmpty() || text.isEmpty()) {
            recordNotice(channel, ChatText.COMMAND_USAGE_MSG)
            return
        }
        if (ChatWalletFrames.isReservedWalletFrame(text)) {
            Twig.warn { "Refusing manual reserved wallet frame prefix in /msg" }
            return
        }
        sendText(target, text)
    }

    /** Shows the message, sends it, and keeps it in the queue while it cannot be sent or is not acknowledged. */
    private fun sendText(
        normalized: String,
        body: String,
        onSent: (() -> Unit)? = null,
    ) {
        if (ChatWalletFrames.isReservedWalletFrame(body)) {
            Twig.warn { "Refusing manual reserved wallet frame prefix" }
            return
        }
        scope.launch(ioDispatcher) {
            val status = runCatching { nativeGateway.status() }.getOrDefault("not_running")
            val phase = runCatching { nativeGateway.connectionPhase() }.getOrDefault("stopped")
            if (isReadyForImmediateSend(status, phase)) {
                val wireBody =
                    DarkfiChatCrypto.encryptMessageIfPossible(
                        app,
                        normalized,
                        body,
                        delegateWireCryptoToDaemon = true,
                    )
                // Optimistic local bubble so public-channel sends are never invisible
                // while waiting for EventGraph self-echo / peer relay.
                val localId = recordLocalOutgoing(normalized, body)
                try {
                    val nick = preferences.ensureIrcNickname()
                    val deliveryId = sendRegisteringContacts(normalized, nick, wireBody)
                    notifyPaymentRequestDelivered(normalized, body)
                    onSent?.invoke()
                    if (deliveryId.isNotEmpty() && !ChatDeliveryStore.isDelivered(app, deliveryId)) {
                        // Keep it until the contact acknowledges it; resent on blackhawk's schedule.
                        val queued =
                            PendingOutgoingChatRecord(
                                channelNormalized = normalized,
                                textSanitized = body,
                                queuedAtEpochMs = System.currentTimeMillis(),
                            )
                        outgoingQueue.enqueue(awaitingAck(queued, deliveryId))
                        if (ChatDeliveryStore.isDelivered(app, deliveryId)) {
                            outgoingQueue.removeByDeliveryId(deliveryId)
                        } else {
                            nativeGateway.scheduleReconnectWork(app)
                            startResendTicker()
                        }
                    }
                } catch (e: Exception) {
                    retagOutgoing(normalized, localId, "failed")
                    Twig.error(e) { "FFI send failed" }
                    _diagnosticDetail.value = ChatText.MESSAGE_NOT_SENT
                }
                return@launch
            }

            queueUntilConnected(normalized, body)
        }
    }

    private fun queueUntilConnected(
        channel: String,
        body: String,
    ) {
        val now = System.currentTimeMillis()
        outgoingQueue.enqueue(
            PendingOutgoingChatRecord(
                channelNormalized = channel,
                textSanitized = body,
                queuedAtEpochMs = now,
            ),
        )
        nativeGateway.scheduleReconnectWork(app)
        val line =
            ChatChannelMessage(
                eventId = "queued-${System.nanoTime()}",
                channel = channel,
                nick = preferences.ensureIrcNickname(),
                text = body,
                timestampMs = now,
                isOutgoing = true,
            )
        _messagesByChannel.update { it + (channel to it[channel].orEmpty() + line) }
    }

    suspend fun addDmContact(
        contactLabel: String,
        theirPublicBase58: String,
        generateMySecret: Boolean = true,
        /** When sharing a pubkey first, pass the same secret so the contact matches. */
        mySecretBase58: String? = null,
        /** ML-KEM-768 key from the contact's signed card; null for a stock DarkIRC contact. */
        pqPublicB64: String? = null,
        nhId: String? = null,
        dmEpoch: Int? = null,
        capabilities: List<String> = emptyList(),
        signatureVerified: Boolean = false,
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val label = contactLabel.trim().take(DmConversationLimits.CONTACT_LABEL_MAX_LEN)
                require(label.isNotBlank()) { "contact label required" }
                val theirPublic = theirPublicBase58.trim()
                val explicit = mySecretBase58?.trim()?.takeIf { it.isNotBlank() }
                val mySecret =
                    explicit
                        ?: DarkircCryptoManager.loadShareKeypair(app)?.myDmChachaSecretBase58
                        ?: if (generateMySecret) {
                            DarkircCryptoManager.ensureShareKeypair(app)?.myDmChachaSecretBase58
                                ?: error("could not generate DM secret")
                        } else {
                            error("my secret required")
                        }
                val config =
                    DarkircContactCryptoConfig(
                        nick = label,
                        dmChachaPublicBase58 = theirPublic,
                        myDmChachaSecretBase58 = mySecret,
                        pqPublicB64 = pqPublicB64,
                    )
                val saving =
                    NighthawkContact(
                        id = label.lowercase(java.util.Locale.ROOT),
                        nickname = label,
                        dmPublicKey = theirPublic,
                        walletAddress = walletAddressToKeep(label, theirPublic, nhId),
                        nhId = nhId?.trim()?.takeIf { it.isNotEmpty() },
                        dmEpoch = dmEpoch,
                        capabilities = capabilities,
                        signatureVerified = signatureVerified,
                    )
                saveContactKeys(saving, config)
                val existingContact = NighthawkContactStore.findByNick(app, label)
                val existingMeta = DmConversationStore.find(app, label, theirPublic)
                val identity = resolveDmContactIdentity(saving, existingContact, existingMeta)
                NighthawkContactStore.upsert(
                    app,
                    saving.copy(
                        nhId = identity.nhId,
                        dmEpoch = identity.dmEpoch,
                        capabilities = identity.capabilities,
                        signatureVerified = identity.signatureVerified,
                    ),
                    myDmSecret = mySecret,
                )
                DmConversationStore.upsert(
                    app,
                    (existingMeta ?: DmConversationMeta(contactLabel = label)).copy(
                        contactLabel = label,
                        peerPublicKeyBase58 = theirPublic,
                        nhId = identity.conversationNhId,
                    ),
                )
                refreshDmStateFromDisk()
            }
        }

    /** The saved wallet address of [label], if [newKey] or the Nighthawk ID shows it is still the same person. */
    private fun walletAddressToKeep(
        label: String,
        newKey: String,
        nhId: String?,
    ): String? {
        val known = NighthawkContactStore.findByNick(app, label)
        val samePerson = known?.nhId != null && known.nhId.trim().equals(nhId?.trim(), ignoreCase = true)
        return known?.walletAddress?.takeIf { samePerson || known.dmPublicKey.trim() == newKey }
    }

    /** Refuses a key that must not replace the stored one, before anything is changed. */
    private fun saveContactKeys(
        saving: NighthawkContact,
        config: DarkircContactCryptoConfig,
    ) {
        val sameName = DarkircCryptoManager.loadContacts(app).filter { it.nick.equals(config.nick, ignoreCase = true) }
        val stored = sameName.firstOrNull { it.nick == config.nick } ?: sameName.firstOrNull()
        requireKeyMayBeSaved(
            saving = saving,
            storedKeys = stored,
            storedMeta = stored?.let { DmConversationStore.find(app, it.nick, it.dmChachaPublicBase58) },
            contacts = NighthawkContactStore.load(app),
        )
        // The lock keeps a drain from sending what waits for the old key with the new one.
        synchronized(outboxDrainLock) {
            nativeGateway.saveContact(app, config)
            if (stored != null && stored.dmChachaPublicBase58.trim() != saving.dmPublicKey) {
                outgoingQueue.removeByChannel(config.nick)
            }
        }
    }

    /**
     * Saves a contact from what the user pasted: a contact card or a bare DM key. A signed card
     * keeps its Nighthawk ID, key number and capabilities; [DarkircDmPubkeyParser] drops the ones
     * that an unsigned card only claims.
     */
    suspend fun addDmContactFromCard(
        contactLabel: String,
        cardOrKey: String,
        mySecretBase58: String,
    ): Result<Unit> {
        val card = DarkircDmPubkeyParser.parseCard(cardOrKey)
        return addDmContact(
            contactLabel = contactLabel,
            theirPublicBase58 = card?.publicKeyBase58 ?: cardOrKey,
            mySecretBase58 = mySecretBase58,
            pqPublicB64 = card?.pqPublicB64,
            nhId = card?.nhId,
            dmEpoch = card?.dmEpoch,
            capabilities = card?.capabilities.orEmpty(),
            signatureVerified = card?.signatureVerified == true,
        )
    }

    suspend fun removeDmContact(contactLabel: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val label = contactLabel.trim()
                DarkircCryptoManager.removeContact(app, label)
                NighthawkContactStore.remove(app, label)
                DmConversationStore.remove(app, label)
                // The lock keeps a drain from sending what is being removed.
                synchronized(outboxDrainLock) { outgoingQueue.removeByChannel(label) }
                _messagesByChannel.update { cur -> cur.filterKeys { !it.equals(label, ignoreCase = true) } }
                forgetReadMark(label)
                ChatHistoryStore.removeThread(app, label)
                refreshDmStateFromDisk()
            }
        }

    /**
     * Public key for "share pubkey" / new DM. The secret is stored and reused by
     * [addDmContact] so the displayed key is not thrown away for a different keypair.
     */
    fun generateEphemeralDmShareKeypair() = DarkircCryptoManager.ensureShareKeypair(app)

    companion object {
        private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** Prefix of the native refusal raised before any DAG insert (blackhawk dm_crypto.rs). */
        private const val DM_CONTACT_NOT_REGISTERED = "DM contact is not registered"

        private const val MILLIS_PER_SECOND = 1000L

        /** Scrolling moves the read mark often. The history file is written once it rests. */
        private const val READ_MARK_SAVE_DELAY_MS = 1_000L

        /** How long a background drain waits for acknowledgements before stopping DarkIRC. */
        private const val HEADLESS_ACK_WAIT_MS = 20_000L

        /** How often a running app checks for unacknowledged DMs that are due a resend. */
        private const val RESEND_TICK_MS = 30_000L

        @Volatile
        private var instance: DarkfiChatController? = null

        /** Process-wide controller; safe to call from UI and daemon lifecycle. */
        fun getOrCreate(appContext: Context): DarkfiChatController =
            instance ?: synchronized(this) {
                instance ?: DarkfiChatController(appScope, appContext.applicationContext).also {
                    instance = it
                }
            }

        /** Cap for the seenEventIds dedup set. Oldest entries are pruned when
         *  the set exceeds this size to prevent unbounded memory growth. */
        private const val SEEN_EVENT_IDS_MAX = 10_000
        private const val IDENTITY_NICK_PREFIX_LEN = 6
        private const val DRK_URI_PREFIX_LENGTH = 4
    }
}

/** As long as blackhawk accepts, in UTF-8 bytes. */
private const val MAX_NICK_BYTES = 24

private val COMMAND_HELP =
    listOf(
        ChatText.COMMAND_HELP_HEADER,
        ChatText.COMMAND_HELP_NICK,
        ChatText.COMMAND_HELP_JOIN,
        ChatText.COMMAND_HELP_PART,
        ChatText.COMMAND_HELP_CLEAR,
        ChatText.COMMAND_HELP_ME,
        ChatText.COMMAND_HELP_MSG,
        ChatText.COMMAND_HELP_HELP,
    )

private const val OPTIMISTIC_CLOCK_SKEW_BACKWARD_MS = 60_000L
private const val OPTIMISTIC_LOCAL_FORWARD_WINDOW_MS = 300_000L

internal interface DarkircNativeGateway {
    suspend fun nymSocksPort(context: Context): Int? = AppNymCoordinator.ensureReady(context)

    /** What the app's own Nym or Tor proxy asks for. The daemon reads it only when it starts. */
    fun proxyLogin(): SocksAuthCredentials? = TransportNative.socksAuth()

    fun configure(
        dagsCount: UInt,
        fastMode: Boolean,
    ) = configureDarkirc(dagsCount, fastMode)

    fun start(
        datastorePath: String,
        transport: DarkircTransport,
        socksPort: UShort,
        callback: DarkircEventCallback,
    ) = startDarkirc(datastorePath, transport, socksPort, callback)

    fun stop() = stopDarkirc()

    fun status(): String = darkircStatus()

    fun nudgePeers() = darkircNudgePeers()

    fun connectionPhase(): String = darkircConnectionPhase()

    fun sendMessage(
        channel: String,
        nick: String,
        message: String,
    ): String = sendChatMessage(channel, nick, message)

    fun resendMessage(
        channel: String,
        nick: String,
        message: String,
        messageId: String,
    ) = resendChatMessage(channel, nick, message, messageId)

    fun retryDelaySecs(attempt: UInt): ULong? = dmRetryDelaySecs(attempt)

    fun syncContactsToNative(context: Context) = DarkircCryptoManager.syncContactsToNative(context)

    fun saveContact(
        context: Context,
        config: DarkircContactCryptoConfig,
    ) = DarkircCryptoManager.saveContact(context, config)

    fun cancelReconnectWork(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(OutgoingChatReconnectWorker.UNIQUE_WORK_NAME)
    }

    fun scheduleReconnectWork(context: Context) {
        OutgoingChatReconnectWorker.schedule(context)
    }
}

private object DefaultDarkircNativeGateway : DarkircNativeGateway

/** [transport] differs from [wanted] only while the user goes on without Nym. */
private data class ChatRoute(
    val transport: DarkircTransport,
    val wanted: DarkircTransport,
    val configuredPort: Int,
    val embeddedTor: Boolean,
    val proxyLogin: SocksAuthCredentials?,
)

internal fun chatTransportFor(network: PrivacyNetwork): DarkircTransport =
    when (network) {
        PrivacyNetwork.Nym -> DarkircTransport.NYM
        PrivacyNetwork.Tor -> DarkircTransport.TOR
        PrivacyNetwork.Direct -> DarkircTransport.DIRECT
    }

internal fun isReadyForImmediateSend(
    daemonStatus: String,
    connectionPhase: String,
): Boolean = daemonStatus == "running" && connectionPhase == "connected"

internal fun canonicalDedupEventId(eventId: String): String =
    if (eventId.startsWith(ChatDeliveryLabel.ACKED_PREFIX, ignoreCase = true)) {
        eventId.lowercase(java.util.Locale.ROOT)
    } else {
        eventId
    }

internal fun pruneOptimisticMatch(
    existing: List<ChatChannelMessage>,
    msg: ChatChannelMessage,
): List<ChatChannelMessage> {
    var dropped = false
    return existing.filterNot { line ->
        if (dropped) return@filterNot false
        val isOptimistic =
            line.eventId.startsWith("local-") ||
                line.eventId.startsWith("queued-") ||
                line.eventId.startsWith("failed-")
        val deltaMs = msg.timestampMs - line.timestampMs
        val withinWindow =
            if (line.eventId.startsWith("queued-")) {
                deltaMs >= -OPTIMISTIC_CLOCK_SKEW_BACKWARD_MS
            } else {
                deltaMs in -OPTIMISTIC_CLOCK_SKEW_BACKWARD_MS..OPTIMISTIC_LOCAL_FORWARD_WINDOW_MS
            }
        val matches =
            isOptimistic &&
                line.nick == msg.nick &&
                line.text == msg.text &&
                withinWindow
        if (matches) dropped = true
        matches
    }
}

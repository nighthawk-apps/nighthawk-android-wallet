@file:Suppress("MaxLineLength", "TooManyFunctions")

package com.nighthawkapps.lib.android.sdk.chat

import android.content.Context
import android.os.Build
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.WorkManager
import com.nighthawkapps.lib.android.sdk.chat.call.NhCallSignal
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircContactCryptoConfig
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircCryptoManager
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircDaemonService
import com.nighthawkapps.lib.android.sdk.chat.dm.DmConversationLimits
import com.nighthawkapps.lib.android.sdk.chat.dm.DmConversationMeta
import com.nighthawkapps.lib.android.sdk.chat.dm.DmConversationStore
import com.nighthawkapps.lib.android.sdk.chat.hud.OutboundPeerSlot
import com.nighthawkapps.lib.android.sdk.chat.hud.OutboundPeerSlots
import com.nighthawkapps.lib.android.sdk.daemon.DarkfiChatStatusRegistry
import com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork
import com.nighthawkapps.lib.android.sdk.net.SessionTransport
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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

// `NHCALL1:` plus the one-letter frame kind.
private val CALL_KIND_TAG_LEN = NhCallSignal.PREFIX.length + 1
private const val DTLS_FP_BYTES = 32
private val PLACEHOLDER_DTLS_FP = "00".repeat(DTLS_FP_BYTES)
private const val FALLBACK_UFRAG_ID_CHARS = 6
private const val CALL_ID_BYTES = 8
private const val ENDED_CALL_CLEAR_DELAY_MS = 1_200L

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
    private val earlyCallCandidates =
        com.nighthawkapps.lib.android.sdk.chat.call
            .EarlyCallCandidateBuffer()
    private val rtcMediaBridge by lazy {
        com.nighthawkapps.lib.android.sdk.chat.call.NhRtcMediaBridge(
            context = app,
            scope = scope,
            onOutgoingSignal = { peer, wire -> sendCallSignal(peer, wire) },
        )
    }

    @Volatile
    private var chatSessionDirectFallback: Boolean = false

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

    private val _diagnosticDetail = MutableStateFlow<String?>(null)
    val diagnosticDetail: StateFlow<String?> = _diagnosticDetail.asStateFlow()

    private val _messagesByChannel = MutableStateFlow<Map<String, List<ChatChannelMessage>>>(emptyMap())
    val messagesByChannel: StateFlow<Map<String, List<ChatChannelMessage>>> = _messagesByChannel.asStateFlow()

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
    private var endedClearJob: Job? = null
    private val callSignalSendMutex = Mutex()
    private val outboxDrainLock = Any()

    /** Transport the running daemon was started with, so the connected state reports it honestly. */
    @Volatile
    private var activeTransport: DarkircTransport? = null

    @Volatile
    private var activeWantedTransport: DarkircTransport? = null

    @Volatile
    private var activeConfiguredSocksPort: Int = -1

    @Volatile
    private var activeUseEmbeddedTor: Boolean = true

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
            if (loaded.isEmpty()) return@launch
            _messagesByChannel.update { cur -> if (cur.isEmpty()) loaded else cur }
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

    private fun finishCallCleanup() {
        com.nighthawkapps.lib.android.sdk.chat.call.NhCallRinger
            .stopRing()
        com.nighthawkapps.lib.android.sdk.chat.call.NhCallCameraLifecycle
            .pause()
        com.nighthawkapps.lib.android.sdk.chat.call.NhCallForegroundService
            .stop(app)
        endedClearJob?.cancel()
        endedClearJob =
            scope.launch(Dispatchers.Default) {
                delay(ENDED_CALL_CLEAR_DELAY_MS)
                clearEndedCall()
            }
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

    fun onAppResume() {
        // The chat screen is attaching: the daemon is the app's now, not the outgoing-queue worker's.
        headlessOwnership.claimedByOtherCaller()
        scope.launch(Dispatchers.IO) {
            refreshOutboundSlots()
            maybeNudgeStalledPeers()
            val status = runCatching { darkircStatus() }.getOrDefault("not_running")
            val phase = runCatching { darkircConnectionPhase() }.getOrDefault("stopped")
            if (isReadyForImmediateSend(status, phase)) {
                drainOutgoingQueue()
                startResendTicker()
                drainPendingCallSignals()
                val snap = com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.snapshot.value
                if (snap != null && !snap.mediaLinked) {
                    maybeRegatherCallIceOnReconnect()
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
        val status = runCatching { darkircStatus() }.getOrDefault("not_running")
        if (status != "running" && status != "starting") return
        val phase = runCatching { darkircConnectionPhase() }.getOrDefault("stopped")
        if (phase != "waiting_for_peers") return
        runCatching { darkircNudgePeers() }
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
        val status = darkircStatus()
        if (status == "running" || status == "starting") {
            val wanted = chatTransportFor(SessionTransport.effective(preferences))
            // A session that fell back to DIRECT for this wanted transport is expected to differ;
            // restartForNetworkChange() would call straight back here and recurse forever.
            if (
                allowTransportRestart &&
                activeTransport != null &&
                activeTransport != wanted &&
                !directFallbackMatches(wanted) &&
                restartJob?.isActive != true
            ) {
                Twig.info { "DarkIRC transport $activeTransport != $wanted; restarting" }
                restartForNetworkChange()
                return
            }
            val transport = activeTransport ?: wanted
            val connectedState = connectedStateFor(transport)
            if (preferences.runEmbeddedDarkirc && isAppInForeground()) {
                DarkircDaemonService.start(app)
            }
            scope.launch(Dispatchers.IO) {
                DarkircCryptoManager.syncContactsToNative(app)
            }
            maybeNudgeStalledPeers()
            ensureReadJob(connectedState)
            if (readJob?.isActive == true) {
                scope.launch(Dispatchers.IO) {
                    val currentStatus = runCatching { darkircStatus() }.getOrDefault(status)
                    val currentPhase = runCatching { darkircConnectionPhase() }.getOrDefault("starting")
                    applyDarkircPhaseToUi(connectedState, currentPhase, currentStatus)
                }
            }
            return
        }

        // If daemon is in a failed or stuck state, fully stop and drain before
        // restarting so the next start_darkirc is clean.
        if (status == "failed" || status == "stopping") {
            try {
                stopDarkirc()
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

    private suspend fun runNativeDarkircSequence(fallbackFromNym: Boolean = false) {
        val emulatorDirect =
            runningOnEmulator() &&
                !preferences.disableDirectConnection &&
                SessionTransport.effective(preferences) == PrivacyNetwork.Nym
        val useDirectFallback =
            fallbackFromNym ||
                (chatSessionDirectFallback && !preferences.disableDirectConnection) ||
                emulatorDirect
        // Emulator DIRECT is a session fallback too; without the flag directFallbackMatches()
        // is false and every connectOrRetry() tick restarts the daemon.
        if (emulatorDirect) chatSessionDirectFallback = true
        setConnectionState(DarkfiChatConnectionState.Connecting)
        _diagnosticDetail.value =
            when {
                emulatorDirect && !fallbackFromNym -> {
                    "Connecting directly on the emulator…"
                }

                useDirectFallback -> {
                    "Nym could not reach chat peers. Connecting directly for this session…"
                }

                else -> {
                    "Connecting…"
                }
            }

        try {
            // If a previous daemon is still winding down, wait for it to fully
            // stop before starting a new one, otherwise the native start is
            // rejected while the status is still "stopping".
            awaitDaemonNotRunning()

            val root = File(app.filesDir, "darkirc")
            root.mkdirs()
            val sledDb = File(root, "darkirc_db")
            sledDb.mkdirs()

            // Chat P2P follows the app network. Nym and Tor need their SOCKS proxy carrying
            // traffic before the daemon starts; otherwise fail loudly rather than silently
            // leaking over clearnet.
            val transport =
                if (useDirectFallback) {
                    DarkircTransport.DIRECT
                } else {
                    chatTransportFor(SessionTransport.effective(preferences))
                }
            val configuredPort =
                when (transport) {
                    DarkircTransport.NYM -> preferences.nymSocksPort
                    DarkircTransport.TOR -> preferences.socksPort
                    DarkircTransport.DIRECT -> 0
                }
            val configuredEmbeddedTor = preferences.useEmbeddedTor
            val socksPort: Int? =
                when (transport) {
                    DarkircTransport.NYM -> resolveNymSocksPortOrNull()
                    DarkircTransport.TOR -> resolveTorSocksPortOrNull()
                    DarkircTransport.DIRECT -> 0
                }
            if (socksPort == null) {
                if (
                    transport == DarkircTransport.NYM &&
                    !useDirectFallback &&
                    !preferences.disableDirectConnection
                ) {
                    Twig.info { "DarkIRC: Nym tunnel is down; opening the DAG directly for this session" }
                    chatSessionDirectFallback = true
                    runNativeDarkircSequence(fallbackFromNym = true)
                    return
                }
                _embeddedNodeStatus.value = EmbeddedDarkircNodeStatus.Failed
                setConnectionState(DarkfiChatConnectionState.Error)
                _diagnosticDetail.value =
                    if (transport == DarkircTransport.NYM) {
                        "Nym is not connected. Check Nym in Settings, then tap Retry."
                    } else {
                        "Tor is not reachable. Check Tor in Settings, then tap Retry."
                    }
                return
            }

            val callback =
                object : DarkircEventCallback {
                    override fun onMessage(
                        eventId: String,
                        channel: String,
                        nick: String,
                        message: String,
                        timestamp: ULong,
                        isOutgoing: Boolean,
                    ) {
                        val rawMsg =
                            ChatChannelMessage(
                                eventId = eventId,
                                channel = channel,
                                nick = nick,
                                text = message,
                                timestampMs = timestamp.toLong(),
                                isOutgoing = isOutgoing,
                            )
                        ingestIncomingMessage(rawMsg)
                    }

                    override fun onDelivered(
                        channel: String,
                        messageId: String,
                    ) {
                        handleDelivered(messageId)
                    }
                }

            // Register DM contacts in native daemon memory without writing secrets to disk,
            // and apply persisted darkirc DAG / fast-mode configuration before starting.
            DarkircCryptoManager.syncContactsToNative(app)
            runCatching {
                configureDarkirc(
                    preferences.darkircDagsCount.toUInt(),
                    preferences.darkircFastMode,
                )
            }.onFailure { Twig.warn(it) { "configureDarkirc before start failed" } }
            startDarkirc(
                datastorePath = sledDb.absolutePath,
                transport = transport,
                socksPort = socksPort.toUShort(),
                callback = callback,
            )
            activeWantedTransport = chatTransportFor(SessionTransport.effective(preferences))
            activeTransport = transport
            activeConfiguredSocksPort = configuredPort
            activeUseEmbeddedTor = configuredEmbeddedTor
            // Raise FGS while chat is active in foreground so Android does not suspend P2P sockets.
            if (preferences.runEmbeddedDarkirc && isAppInForeground()) {
                DarkircDaemonService.start(app)
            }
            _embeddedNodeStatus.value = EmbeddedDarkircNodeStatus.Starting

            // The connected posture must reflect the transport actually in use
            // so the UI's network indicator is honest.
            val connectedState = connectedStateFor(transport)

            // Nym's SOCKS proxy can be up while mixnet DNS never reaches the
            // lilith seeds, so the phase stays waiting_for_peers. Direct TCP
            // to those seeds still works. This session only.
            if (
                transport == DarkircTransport.NYM &&
                !useDirectFallback &&
                !preferences.disableDirectConnection &&
                nymPeersNeverArrived()
            ) {
                Twig.info { "DarkIRC: Nym never reached DAG seeds; retrying direct for this session" }
                chatSessionDirectFallback = true
                runCatching { stopDarkirc() }
                awaitDaemonNotRunning(timeoutMs = 10_000L)
                runNativeDarkircSequence(fallbackFromNym = true)
                return
            }

            // Poll fine-grained phase so UI stays on Connecting until peers + DAG sync.
            ensureReadJob(connectedState)
        } catch (e: Exception) {
            Twig.error(e) { "DarkIRC connect failed via FFI" }
            _embeddedNodeStatus.value = EmbeddedDarkircNodeStatus.Failed
            setConnectionState(DarkfiChatConnectionState.Error)
            _diagnosticDetail.value = "Chat could not connect. Check your network, then tap Retry."
        }
    }

    /**
     * Resolve a reachable Tor SOCKS5 port for the chat daemon, or null if none
     * is available. Uses the same [AppTorCoordinator] path as wallet routing so
     * we wait for Arti to finish bootstrapping (not only TCP bind).
     */
    private suspend fun resolveNymSocksPortOrNull(): Int? {
        _diagnosticDetail.value = "Waiting for Nym…"
        return AppNymCoordinator.ensureReady(app)
    }

    private fun connectedStateFor(transport: DarkircTransport): DarkfiChatConnectionState =
        when (transport) {
            DarkircTransport.NYM -> DarkfiChatConnectionState.ConnectedViaNym
            DarkircTransport.TOR -> DarkfiChatConnectionState.ConnectedViaTor
            DarkircTransport.DIRECT -> DarkfiChatConnectionState.ConnectedDirect
        }

    private suspend fun resolveTorSocksPortOrNull(): Int? {
        _diagnosticDetail.value = "Waiting for Tor…"
        return com.nighthawkapps.lib.android.sdk.tor.AppTorCoordinator
            .ensureSocksReady(app)
    }

    private fun ensureReadJob(connectedState: DarkfiChatConnectionState) {
        if (readJob?.isActive == true) return
        readJob =
            scope.launch(Dispatchers.IO) {
                var peerStallPolls = 0
                while (isActive) {
                    val status = runCatching { darkircStatus() }.getOrDefault("not_running")
                    when (status) {
                        "failed" -> {
                            Twig.warn {
                                "DarkIRC: readJob observed status=failed phase=${runCatching { darkircConnectionPhase() }.getOrNull()}"
                            }
                            setConnectionState(DarkfiChatConnectionState.Error)
                            _embeddedNodeStatus.value = EmbeddedDarkircNodeStatus.Failed
                            break
                        }

                        "running", "starting" -> {
                            val wasConnected = _connectionState.value.isConnected
                            val phase = runCatching { darkircConnectionPhase() }.getOrDefault("starting")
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
                                maybeRegatherCallIceOnReconnect()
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
            phaseOverride ?: runCatching { darkircConnectionPhase() }.getOrDefault("starting")
        val status = daemonStatus ?: runCatching { darkircStatus() }.getOrDefault("not_running")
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
            phase ?: runCatching { darkircConnectionPhase() }.getOrDefault("stopped")
        val running =
            runCatching { darkircStatus() }.getOrDefault("not_running") in
                setOf("running", "starting")
        val nativeJson =
            runCatching { darkircOutboundSlots() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
        val json = nativeJson ?: OutboundPeerSlots.readFile(darkircDatastoreDir())
        _outboundSlots.value = OutboundPeerSlots.resolve(json, resolvedPhase, running)
    }

    suspend fun restartDaemon(): Boolean =
        withContext(Dispatchers.IO) {
            headlessOwnership.claimedByOtherCaller()
            runCatching {
                configureDarkirc(
                    preferences.darkircDagsCount.toUInt(),
                    preferences.darkircFastMode,
                )
            }
            stopAndAwait()
            runNativeDarkircSequence()
            runCatching { darkircStatus() in setOf("running", "starting") }.getOrDefault(false)
        }

    suspend fun configureAndMaybeRestart(
        dagsCount: Int,
        fastMode: Boolean,
        restart: Boolean,
    ): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                configureDarkirc(dagsCount.toUInt(), fastMode)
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
            override fun daemonStatus(): String? = runCatching { darkircStatus() }.getOrNull()

            override fun connectionPhase(): String = runCatching { darkircConnectionPhase() }.getOrDefault("stopped")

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
        _useTorForChat.value = preferences.useTorForChat
        val wanted = chatTransportFor(SessionTransport.effective(preferences))
        val wantedPort =
            when (wanted) {
                DarkircTransport.NYM -> preferences.nymSocksPort
                DarkircTransport.TOR -> preferences.socksPort
                DarkircTransport.DIRECT -> 0
            }
        val wantedEmbeddedTor = preferences.useEmbeddedTor
        val running = darkircStatus() in setOf("running", "starting")
        val torSubmodeMatch = wanted != DarkircTransport.TOR || activeUseEmbeddedTor == wantedEmbeddedTor
        if (
            !running ||
            activeTransport == null ||
            directFallbackMatches(wanted) ||
            (activeTransport == wanted && activeConfiguredSocksPort == wantedPort && torSubmodeMatch)
        ) {
            connectOrRetry(allowTransportRestart = false)
            return
        }
        Twig.info { "DarkIRC: app network changed ($activeTransport -> $wanted), restarting daemon" }
        if (restartJob?.isActive == true) {
            return
        }
        restartJob =
            scope.launch(Dispatchers.IO) {
                stopAndAwait()
                connectOrRetry(allowTransportRestart = true)
            }
    }

    /** True when the running session is the DIRECT fallback chosen for [wanted]. */
    private fun directFallbackMatches(wanted: DarkircTransport): Boolean =
        chatSessionDirectFallback &&
            !preferences.disableDirectConnection &&
            activeTransport == DarkircTransport.DIRECT &&
            activeWantedTransport == wanted

    /** Same class of failure as the iOS simulator: Nym's local proxy closes the seed dials. */
    private fun runningOnEmulator(): Boolean {
        val fingerprint = Build.FINGERPRINT.orEmpty()
        val hardware = Build.HARDWARE.orEmpty()
        val product = Build.PRODUCT.orEmpty()
        return fingerprint.startsWith("generic") ||
            fingerprint.contains("emulator") ||
            hardware.contains("ranchu") ||
            hardware.contains("goldfish") ||
            product.contains("sdk")
    }

    /**
     * True when Nym stays on `waiting_for_peers` (or dies) for [limitMs].
     * A phase that has started syncing is not a stall.
     */
    private suspend fun nymPeersNeverArrived(limitMs: Long = 25_000L): Boolean {
        val deadline = System.currentTimeMillis() + limitMs
        var peerSince = 0L
        while (System.currentTimeMillis() < deadline) {
            val status = runCatching { darkircStatus() }.getOrDefault("not_running")
            val phase = runCatching { darkircConnectionPhase() }.getOrDefault("stopped")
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
                _diagnosticDetail.value = "Looking for peers…"
                if (System.currentTimeMillis() - peerSince >= limitMs) return true
            }
            delay(1_000L)
        }
        val phase = runCatching { darkircConnectionPhase() }.getOrDefault("waiting_for_peers")
        return phase == "waiting_for_peers" || phase == "starting" || phase == "stopped"
    }

    private suspend fun awaitDaemonNotRunning(timeoutMs: Long = 5_000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            when (darkircStatus()) {
                "not_running", "failed" -> return

                // If the daemon is stuck in 'starting' for the full timeout,
                // break out so the caller can decide to force-proceed.
                else -> delay(200)
            }
        }
        Twig.warn {
            "awaitDaemonNotRunning timed out (status=${darkircStatus()}). " +
                "A start after a stop has been pending replaces a stuck daemon."
        }
    }

    fun stop() {
        // Under the launch lock, so a connect lands wholly before this stop (and is cancelled
        // here) or wholly after it, never with its job dropped half way. stopDarkirc() does not
        // wait for the daemon, so the lock is held only briefly.
        synchronized(connectLaunchLock) {
            chatSessionDirectFallback = false
            connectJob?.cancel()
            connectJob = null
            readJob?.cancel()
            readJob = null
            setConnectionState(DarkfiChatConnectionState.Disconnected)
            _diagnosticDetail.value = null
            _embeddedNodeStatus.value = EmbeddedDarkircNodeStatus.NotUsed
            try {
                stopDarkirc()
            } catch (e: Exception) {
                Twig.error(e) { "Failed to stop darkirc daemon" }
            }
            DarkircDaemonService.stop(app)
        }
    }

    /**
     * Stop the daemon and wait for it to reach `not_running` / `failed` before
     * returning. Use this when you need to immediately restart — plain [stop]
     * is fire-and-forget, which can leave the daemon in `stopping` when
     * [connectOrRetry] runs.
     */
    suspend fun stopAndAwait(timeoutMs: Long = 5_000) {
        stop()
        awaitDaemonNotRunning(timeoutMs)
    }

    private fun ingestIncomingMessage(rawMsg: ChatChannelMessage) {
        // Deduplicate: skip if this event was already delivered
        synchronized(seenEventIds) {
            if (!seenEventIds.add(rawMsg.eventId)) return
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
        val msg =
            if (canonicalChannel != decrypted.channel) {
                decrypted.copy(channel = canonicalChannel)
            } else {
                decrypted
            }
        if (NhCallSignal
                .isCallFrame(msg.text)
        ) {
            // Calls only ride a contact's encrypted DM. A public `#channel` line is
            // unauthenticated (anyone can post it): never ring, never render.
            if (msg.channel.trim().startsWith("#")) return
            val nowUnixS = nowUnixSeconds()
            val iceConfig = preferences.buildCallIceConfig()
            val candidate =
                NhCallSignal.decodeCandidate(
                    msg.text,
                    nowUnixS,
                )
            if (candidate != null) {
                val accepted =
                    com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.applyCandidate(
                        peerLabel = msg.channel,
                        candidate = candidate,
                        isOutgoing = msg.isOutgoing,
                        iceConfig = iceConfig,
                    )
                val shouldForward =
                    accepted ||
                        com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.acceptsRemoteCandidate(
                            peerLabel = msg.channel,
                            candidate = candidate,
                            isOutgoing = msg.isOutgoing,
                            iceConfig = iceConfig,
                        )
                android.util.Log.i(
                    "DarkfiChatCall",
                    "RX cand accepted=$accepted forward=$shouldForward out=${msg.isOutgoing} type=${candidate.candidateType}",
                )
                if (shouldForward) {
                    val extra = rtcMediaBridge.applyRemoteSignal(msg.text)
                    extra.forEach { wire -> sendCallSignal(msg.channel, wire) }
                } else if (!msg.isOutgoing && isCandidateForUnknownCall(msg.channel, candidate.callId)) {
                    // The DAG can hand us a trickled candidate just before its offer.
                    earlyCallCandidates.hold(msg.channel, candidate.callId, msg.text)
                }
                return
            }
            val frame =
                NhCallSignal.decode(
                    msg.text,
                    nowUnixS,
                )
            if (frame != null) {
                val transition =
                    com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.applyIncoming(
                        peerLabel = msg.channel,
                        frame = frame,
                        isOutgoing = msg.isOutgoing,
                        iceConfig = iceConfig,
                    )
                android.util.Log.i(
                    "DarkfiChatCall",
                    "RX frame kind=${frame.kind} callId=${frame.callId} out=${msg.isOutgoing} transition=$transition",
                )
                when (transition) {
                    com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Transition.IncomingOffer -> {
                        endedClearJob?.cancel()
                        com.nighthawkapps.lib.android.sdk.chat.call.NhCallRinger
                            .startRing(frame.video)
                        com.nighthawkapps.lib.android.sdk.chat.call.NhCallForegroundService.start(
                            app,
                            frame.video,
                            ringing = true,
                            incoming = true,
                            peerLabel = msg.channel,
                        )
                        recordSystemMessage(
                            msg.channel,
                            if (frame.video) "Incoming video call" else "Incoming audio call",
                        )
                        val engineSignals =
                            rtcMediaBridge.prepareIncomingOffer(
                                peerLabel = msg.channel,
                                callId = frame.callId,
                                offerWire = msg.text,
                                video = frame.video,
                                iceConfig = iceConfig,
                            )
                        applyEarlyCandidates(msg.channel, frame.callId, iceConfig)
                        if (engineSignals.isNotEmpty()) {
                            engineSignals.forEach { wire -> sendCallSignal(msg.channel, wire) }
                        } else {
                            val ringingFrame =
                                NhCallSignal.Frame(
                                    kind = NhCallSignal.Kind.Ringing,
                                    callId = frame.callId,
                                    unixS = System.currentTimeMillis() / 1000L,
                                    video = frame.video,
                                )
                            NhCallSignal.encode(ringingFrame)?.let { wire ->
                                sendCallSignal(msg.channel, wire)
                            }
                        }
                    }

                    com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Transition.RemoteRinging -> {
                        rtcMediaBridge.applyRemoteSignal(msg.text)
                        recordSystemMessage(msg.channel, "Ringing…")
                    }

                    com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Transition.Answered -> {
                        val negotiatedVideo =
                            com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.snapshot.value
                                ?.videoEnabled
                                ?: frame.video
                        val outgoing =
                            rtcMediaBridge.applyRemoteSignal(
                                wire = msg.text,
                                isAnswer = true,
                                answerHasVideo = frame.video,
                            )
                        outgoing.forEach { wire -> sendCallSignal(msg.channel, wire) }
                        com.nighthawkapps.lib.android.sdk.chat.call.NhCallRinger
                            .stopRing()
                        com.nighthawkapps.lib.android.sdk.chat.call.NhCallForegroundService.start(
                            app,
                            negotiatedVideo,
                            ringing = false,
                            incoming = false,
                            peerLabel = msg.channel,
                        )
                        recordSystemMessage(msg.channel, "Call answered")
                    }

                    com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Transition.EndedByPeer -> {
                        rtcMediaBridge.applyRemoteSignal(msg.text)
                        rtcMediaBridge.stop(emitEndSignal = false)
                        finishCallCleanup()
                        recordSystemMessage(msg.channel, "Call ended")
                    }

                    com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Transition.RejectedByPeer -> {
                        rtcMediaBridge.applyRemoteSignal(msg.text)
                        rtcMediaBridge.stop(emitEndSignal = false)
                        finishCallCleanup()
                        recordSystemMessage(msg.channel, "Call declined")
                    }

                    com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Transition.Ignored -> {
                        Unit
                    }
                }
            }
            if (frame == null) {
                android.util.Log.w(
                    "DarkfiChatCall",
                    "RX call frame dropped (expired or malformed) out=${msg.isOutgoing} kind=${msg.text.trim().drop(
                        NhCallSignal.PREFIX.length
                    ).take(1)}",
                )
            }
            // Never render or persist NHCALL1: lines as chat bubbles (even if expired or malformed).
            return
        }
        var alreadyShown = false
        _messagesByChannel.update { cur ->
            val existing = cur[msg.channel].orEmpty()
            // A resent DM keeps its delivery id, so its echo can arrive after the copy restored
            // from history. Showing it twice would also crash the thread's keyed list.
            alreadyShown = existing.any { it.eventId == msg.eventId }
            if (alreadyShown) return@update cur
            val next = cur.toMutableMap()
            // Drop optimistic local/queued echo once the real EventGraph id arrives.
            next[msg.channel] = pruneOptimisticMatch(existing, msg) + msg
            next
        }
        if (alreadyShown) return
        ChatHistoryStore.append(app, msg)
        ChatMessageNotifier.maybeNotify(
            context = app,
            channel = msg.channel,
            nick = msg.nick,
            preview = msg.text,
            isOutgoing = msg.isOutgoing,
            timestampMs = msg.timestampMs,
            ownNick = preferences.ensureIrcNickname(),
        )
        if (!msg.channel.startsWith("#")) {
            DmConversationStore.touchMessage(
                app,
                msg.channel,
                preview = "${msg.nick}: ${msg.text}",
                atMs = msg.timestampMs,
                incrementUnread = !msg.isOutgoing,
            )
            refreshDmStateFromDisk()
        }
    }

    /**
     * True when no live call owns [callId] and [peerLabel] has not ended it, so a candidate for it
     * may belong to an offer still in flight.
     */
    private fun isCandidateForUnknownCall(
        peerLabel: String,
        callId: String,
    ): Boolean {
        val session = com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession
        if (session.isTerminated(peerLabel, callId)) return false
        val snap = session.snapshot.value
        return snap == null || snap.callId != callId
    }

    /** Applies candidates that arrived before the offer for [callId] from [peerLabel]. */
    private fun applyEarlyCandidates(
        peerLabel: String,
        callId: String,
        iceConfig: com.nighthawkapps.lib.android.sdk.chat.call.NhCallIceConfig,
    ) {
        val held = earlyCallCandidates.take(peerLabel, callId)
        if (held.isEmpty()) return
        val session = com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession
        val nowUnixS = System.currentTimeMillis() / MILLIS_PER_SECOND
        val usable =
            held.filter { wire ->
                val candidate =
                    NhCallSignal
                        .decodeCandidate(wire, nowUnixS)
                candidate != null &&
                    (
                        session.applyCandidate(peerLabel, candidate, isOutgoing = false, iceConfig = iceConfig) ||
                            session.acceptsRemoteCandidate(peerLabel, candidate, isOutgoing = false, iceConfig = iceConfig)
                    )
            }
        usable.forEach { wire ->
            rtcMediaBridge.applyRemoteSignal(wire).forEach { out -> sendCallSignal(peerLabel, out) }
        }
        val applied = usable.size
        android.util.Log.i("DarkfiChatCall", "Applied $applied of ${held.size} early ICE candidate(s)")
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
     * Send an `NHCALL1:` signaling frame over the peer's encrypted DarkIRC DM channel
     * without recording a chat bubble, history line, DM preview, or delayed outbox entry.
     */
    private fun sendCallSignal(
        peerLabel: String,
        wire: String,
    ) {
        val target = resolveContactTarget(peerLabel)
        if (target.isEmpty() || target.startsWith("#")) return
        scope.launch(Dispatchers.IO) {
            callSignalSendMutex.withLock {
                val kindTag = wire.take(CALL_KIND_TAG_LEN)
                val status = runCatching { darkircStatus() }.getOrDefault("not_running")
                val phase = runCatching { darkircConnectionPhase() }.getOrDefault("stopped")
                if (!isReadyForImmediateSend(status, phase)) {
                    pendingCallSignals.enqueue(target, wire)
                    android.util.Log.w("DarkfiChatCall", "TX queued $kindTag offline ($status/$phase)")
                    Twig.warn { "DarkIRC call signal queued until reconnect ($status / $phase)" }
                    _diagnosticDetail.value = "Reconnecting… the call continues when chat is back."
                    maybeNudgeStalledPeers()
                    if (DarkircReconnectPolicy.shouldRequestReconnect(_connectionState.value, status, phase)) {
                        connectOrRetry(allowTransportRestart = true)
                    }
                    return@withLock
                }
                if (!sendCallSignalImmediate(target, wire, kindTag)) {
                    val curStatus = runCatching { darkircStatus() }.getOrDefault("not_running")
                    val curPhase = runCatching { darkircConnectionPhase() }.getOrDefault("stopped")
                    if (!isReadyForImmediateSend(curStatus, curPhase)) {
                        pendingCallSignals.enqueue(target, wire)
                        _diagnosticDetail.value = "Reconnecting… the call continues when chat is back."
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
            _diagnosticDetail.value = "Could not reach your contact. Check your connection and call again."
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
            val status = runCatching { darkircStatus() }.getOrDefault("not_running")
            val phase = runCatching { darkircConnectionPhase() }.getOrDefault("stopped")
            if (!isReadyForImmediateSend(status, phase)) return@withLock
            val activeCallId =
                com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.snapshot.value
                    ?.callId
            val nowUnixS = nowUnixSeconds()
            val items = pendingCallSignals.drainFresh(activeCallId = activeCallId, nowUnixS = nowUnixS)
            for (idx in items.indices) {
                val entry = items[idx]
                val curStatus = runCatching { darkircStatus() }.getOrDefault("not_running")
                val curPhase = runCatching { darkircConnectionPhase() }.getOrDefault("stopped")
                if (!isReadyForImmediateSend(curStatus, curPhase)) {
                    pendingCallSignals.requeueFront(items.subList(idx, items.size))
                    return@withLock
                }
                if (!sendCallSignalImmediate(entry.peerLabel, entry.wire)) {
                    val afterStatus = runCatching { darkircStatus() }.getOrDefault("not_running")
                    val afterPhase = runCatching { darkircConnectionPhase() }.getOrDefault("stopped")
                    if (!isReadyForImmediateSend(afterStatus, afterPhase)) {
                        pendingCallSignals.requeueFront(items.subList(idx, items.size))
                        return@withLock
                    }
                }
            }
        }
    }

    private fun maybeRegatherCallIceOnReconnect() {
        val snap = com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.snapshot.value ?: return
        val activeCall =
            snap.phase == com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Phase.Outgoing ||
                snap.phase == com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Phase.Incoming ||
                snap.phase == com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Phase.Active
        if (!activeCall) return
        val wires = rtcMediaBridge.regatherIce()
        if (wires.isNotEmpty()) {
            android.util.Log.i("DarkfiChatCall", "Re-gathered ${wires.size} ICE candidate(s) on DarkIRC reconnect")
            wires.forEach { wire -> sendCallSignal(snap.peerLabel, wire) }
        }
    }

    fun placeCall(
        peerLabel: String,
        video: Boolean
    ) {
        val target = resolveContactTarget(peerLabel)
        if (target.isEmpty() || target.startsWith("#")) return
        endedClearJob?.cancel()
        val callId = randomCallId()
        val unixS = nowUnixSeconds()
        val iceConfig = preferences.buildCallIceConfig()
        val started = rtcMediaBridge.startOutgoing(target, callId, video, iceConfig)
        val localFp = started?.localDtlsFpHex?.takeIf { it.isNotBlank() } ?: PLACEHOLDER_DTLS_FP
        val localUfrag = started?.localUfrag?.takeIf { it.isNotBlank() } ?: "nh${callId.take(FALLBACK_UFRAG_ID_CHARS)}"
        val wire =
            started?.offerWire
                ?: NhCallSignal.encode(
                    NhCallSignal.Frame(
                        kind = NhCallSignal.Kind.Offer,
                        callId = callId,
                        unixS = unixS,
                        video = video,
                        iceUfrag = localUfrag,
                        dtlsFpHex = localFp,
                    ),
                )
                ?: return
        com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.beginOutgoing(
            peerLabel = target,
            callId = callId,
            video = video,
            localDtlsFpHex = localFp,
            iceConfig = iceConfig,
        )
        recordSystemMessage(target, if (video) "Outgoing video call" else "Outgoing audio call")
        com.nighthawkapps.lib.android.sdk.chat.call.NhCallForegroundService.start(
            app,
            video,
            ringing = true,
            incoming = false,
            peerLabel = target,
        )
        sendCallSignal(target, wire)
    }

    fun answerActiveCall(withVideo: Boolean? = null) {
        val snap =
            com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.snapshot.value ?: return
        if (snap.phase != com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Phase.Incoming) return
        val acceptedVideo = snap.video && (withVideo ?: snap.video)
        com.nighthawkapps.lib.android.sdk.chat.call.NhCallRinger
            .stopRing()
        com.nighthawkapps.lib.android.sdk.chat.call.NhCallForegroundService.start(
            app,
            acceptedVideo,
            ringing = false,
            incoming = false,
            peerLabel = snap.peerLabel,
        )
        val answered = rtcMediaBridge.acceptIncoming(acceptedVideo)
        val localFp = answered?.localDtlsFpHex?.takeIf { it.isNotBlank() } ?: PLACEHOLDER_DTLS_FP
        val localUfrag = answered?.localUfrag?.takeIf { it.isNotBlank() } ?: "nh${snap.callId.take(FALLBACK_UFRAG_ID_CHARS)}"
        val wire =
            answered?.answerWire
                ?: NhCallSignal.encode(
                    NhCallSignal.Frame(
                        kind = NhCallSignal.Kind.Answer,
                        callId = snap.callId,
                        unixS = System.currentTimeMillis() / 1000L,
                        video = acceptedVideo,
                        iceUfrag = localUfrag,
                        dtlsFpHex = localFp,
                    ),
                )
                ?: return
        com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.accept(
            withVideo = acceptedVideo,
            localDtlsFpHex = localFp,
        )
        recordSystemMessage(
            snap.peerLabel,
            if (acceptedVideo) "Accepted video call" else "Accepted audio call",
        )
        sendCallSignal(snap.peerLabel, wire)
    }

    fun declineActiveCall() {
        val snap = com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.snapshot.value
        if (snap == null) {
            // Session already cleared (ended-clear job, process restart): the notification
            // Hang up must still tear down the FGS, ringer, and camera.
            finishCallCleanup()
            return
        }
        if (snap.phase != com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Phase.Incoming) {
            hangupActiveCall()
            return
        }
        val engineWire = rtcMediaBridge.stop(emitEndSignal = true)
        val wire =
            engineWire
                ?: NhCallSignal.encode(
                    NhCallSignal.Frame(
                        kind = NhCallSignal.Kind.Reject,
                        callId = snap.callId,
                        unixS = System.currentTimeMillis() / 1000L,
                        video = snap.video,
                    ),
                )
        wire?.let { sendCallSignal(snap.peerLabel, it) }
        com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession
            .end()
        finishCallCleanup()
        recordSystemMessage(snap.peerLabel, "Call declined")
    }

    fun hangupActiveCall() {
        val snap = com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.snapshot.value
        if (snap == null) {
            // Session already cleared (ended-clear job, process restart): the notification
            // Hang up must still tear down the FGS, ringer, and camera.
            finishCallCleanup()
            return
        }
        val kind =
            if (snap.phase == com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Phase.Incoming) {
                NhCallSignal.Kind.Reject
            } else {
                NhCallSignal.Kind.Hangup
            }
        val engineWire = rtcMediaBridge.stop(emitEndSignal = true)
        val wire =
            engineWire
                ?: NhCallSignal.encode(
                    NhCallSignal.Frame(
                        kind = kind,
                        callId = snap.callId,
                        unixS = System.currentTimeMillis() / 1000L,
                        video = snap.video,
                    ),
                )
        wire?.let { sendCallSignal(snap.peerLabel, it) }
        com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession
            .end()
        finishCallCleanup()
        recordSystemMessage(
            snap.peerLabel,
            if (kind == NhCallSignal.Kind.Reject) "Call declined" else "Call ended",
        )
    }

    fun sendCallIceCandidate(candidate: NhCallSignal.IceCandidate) {
        val snap =
            com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.snapshot.value ?: return
        if (snap.callId != candidate.callId) return
        val iceConfig = preferences.buildCallIceConfig()
        if (!iceConfig.allowsCandidate(candidate.candidateType)) return
        NhCallSignal.encodeCandidate(candidate)?.let { wire ->
            sendCallSignal(snap.peerLabel, wire)
        }
    }

    fun toggleCallMute() {
        com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession
            .toggleMute()
        val muted =
            com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.snapshot.value
                ?.muted ?: false
        rtcMediaBridge.setMuted(muted)
    }

    fun toggleCallVideo() {
        com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession
            .toggleVideo()
        val enabled =
            com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.snapshot.value
                ?.videoEnabled ?: false
        rtcMediaBridge.setVideoEnabled(enabled)
    }

    fun attachRemoteVideoSurface(surface: android.view.Surface?) {
        rtcMediaBridge.attachRemoteSurface(surface)
    }

    fun setUiCameraAttached(attached: Boolean) {
        rtcMediaBridge.setUiCameraAttached(attached)
    }

    fun pushLocalCameraI420Frame(
        i420: ByteArray,
        width: Int,
        height: Int,
        timestampUs: Long
    ) {
        rtcMediaBridge.pushCameraI420Frame(i420, width, height, timestampUs)
    }

    fun clearEndedCall() {
        endedClearJob?.cancel()
        endedClearJob = null
        val snap = com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.snapshot.value ?: return
        if (snap.phase == com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Phase.Ended ||
            snap.phase == com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Phase.Idle
        ) {
            com.nighthawkapps.lib.android.sdk.chat.call.NhCallRinger
                .stopRing()
            com.nighthawkapps.lib.android.sdk.chat.call.NhCallForegroundService
                .stop(app)
            com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession
                .clear()
        }
    }

    private fun randomCallId(): String {
        val bytes = ByteArray(CALL_ID_BYTES)
        java.security.SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun sendToChannel(
        channel: String,
        text: String
    ) {
        val normalized = resolveContactTarget(channel)
        if (normalized.isEmpty()) return
        val body = text.trim().takeIf { it.isNotEmpty() } ?: return

        // Handle all DarkIRC slash commands as per DarkFi manual
        if (body.startsWith("/")) {
            val parts = body.split("\\s+".toRegex(), limit = 2)
            val cmd = parts.firstOrNull()?.lowercase() ?: ""
            val arg = parts.getOrNull(1)?.trim() ?: ""

            when (cmd) {
                "/nick" -> {
                    if (arg.isNotEmpty() && arg.length <= 24) {
                        val sanitized = DarkfiChatPreferences.sanitizeNickname(arg)
                        preferences.ircNickname = sanitized
                        recordSystemMessage(normalized, "Your nickname is now: $sanitized")
                        return
                    }
                    recordSystemMessage(normalized, "Invalid nickname. Usage: /nick <name> (1–24 alphanumeric/underscore characters)")
                    return
                }

                "/join" -> {
                    if (arg.isNotEmpty()) {
                        val targetChan = if (arg.startsWith("#")) arg else "#$arg"
                        _joinedChannels.update { cur ->
                            if (targetChan !in cur) (cur + targetChan).toMutableList() else cur
                        }
                        _selectedChannel.value = targetChan
                        recordSystemMessage(targetChan, "Joined channel: $targetChan")
                        return
                    }
                    recordSystemMessage(normalized, "Usage: /join <#channel>")
                    return
                }

                "/part", "/leave" -> {
                    _joinedChannels.update { cur ->
                        cur.toMutableList().also { it.remove(normalized) }
                    }
                    _messagesByChannel.update { cur ->
                        val next = cur.toMutableMap()
                        next.remove(normalized)
                        next
                    }
                    val remaining = _joinedChannels.value
                    if (remaining.isNotEmpty()) {
                        _selectedChannel.value = remaining.first()
                    }
                    recordSystemMessage(
                        remaining.firstOrNull() ?: normalized,
                        "Left channel: $normalized"
                    )
                    return
                }

                "/clear" -> {
                    _messagesByChannel.update { cur ->
                        val next = cur.toMutableMap()
                        next[normalized] = emptyList()
                        next
                    }
                    return
                }

                "/me" -> {
                    if (arg.isNotEmpty()) {
                        val nick = preferences.ensureIrcNickname()
                        val actionText = "* $nick $arg"
                        val localId = recordLocalOutgoing(normalized, actionText)
                        scope.launch(Dispatchers.IO) {
                            try {
                                sendChatMessage(normalized, nick, actionText)
                            } catch (e: Exception) {
                                retagOutgoing(normalized, localId, "failed")
                                Twig.error(e) { "FFI send failed" }
                            }
                        }
                        return
                    }
                    recordSystemMessage(normalized, "Usage: /me <action>")
                    return
                }

                "/msg" -> {
                    val msgParts = arg.split("\\s+".toRegex(), limit = 2)
                    if (msgParts.size == 2) {
                        val target = resolveContactTarget(msgParts[0].trim())
                        val msgContent = msgParts[1].trim()
                        if (target.isNotEmpty() && msgContent.isNotEmpty()) {
                            scope.launch(ioDispatcher) {
                                try {
                                    val nick = preferences.ensureIrcNickname()
                                    val wireBody =
                                        DarkfiChatCrypto.encryptMessageIfPossible(
                                            app,
                                            target,
                                            msgContent,
                                            delegateWireCryptoToDaemon = true,
                                        )
                                    sendRegisteringContacts(target, nick, wireBody)
                                } catch (e: Exception) {
                                    Twig.error(e) { "FFI send /msg failed" }
                                }
                            }
                            return
                        }
                    }
                    recordSystemMessage(normalized, "Usage: /msg <target> <message>")
                    return
                }

                "/help" -> {
                    val helpText =
                        """
                        Available DarkIRC commands:
                          /nick <name> — Change nickname (1–24 characters)
                          /join <#channel> — Join or switch to channel
                          /part — Leave current channel
                          /clear — Clear messages in current view
                          /me <action> — Send action message (* nick action)
                          /msg <target> <text> — Send message to target
                          /help — Show this help message
                        """.trimIndent()
                    recordSystemMessage(normalized, helpText)
                    return
                }

                else -> {
                    recordSystemMessage(normalized, "Unknown command '$cmd'. Type /help for DarkIRC commands.")
                    return
                }
            }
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
                    _diagnosticDetail.value = "Message not sent. Check your connection, then send it again."
                }
                return@launch
            }

            outgoingQueue.enqueue(
                PendingOutgoingChatRecord(
                    channelNormalized = normalized,
                    textSanitized = body,
                    queuedAtEpochMs = System.currentTimeMillis(),
                ),
            )
            nativeGateway.scheduleReconnectWork(app)

            val nick = preferences.ensureIrcNickname()
            val line =
                ChatChannelMessage(
                    eventId = "queued-${System.nanoTime()}",
                    channel = normalized,
                    nick = nick,
                    text = body,
                    timestampMs = System.currentTimeMillis(),
                    isOutgoing = true,
                )
            _messagesByChannel.update { cur ->
                val next = cur.toMutableMap()
                next[normalized] = next[normalized].orEmpty() + line
                next
            }
        }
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
                DarkircCryptoManager.saveContact(app, config)
                val existingContact = NighthawkContactStore.findByNick(app, label)
                val existingMeta = DmConversationStore.find(app, label, theirPublic)
                val saving =
                    NighthawkContact(
                        id = label.lowercase(java.util.Locale.ROOT),
                        nickname = label,
                        dmPublicKey = theirPublic,
                        walletAddress = existingContact?.walletAddress,
                        nhId = nhId,
                        dmEpoch = dmEpoch,
                        capabilities = capabilities,
                    )
                val identity = resolveDmContactIdentity(saving, existingContact, existingMeta)
                NighthawkContactStore.upsert(
                    app,
                    saving.copy(nhId = identity.nhId, dmEpoch = identity.dmEpoch, capabilities = identity.capabilities),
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

    suspend fun removeDmContact(contactLabel: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val label = contactLabel.trim()
                DarkircCryptoManager.removeContact(app, label)
                NighthawkContactStore.remove(app, label)
                DmConversationStore.remove(app, label)
                _messagesByChannel.update { cur -> cur.filterKeys { !it.equals(label, ignoreCase = true) } }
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
    }
}

private const val OPTIMISTIC_CLOCK_SKEW_BACKWARD_MS = 60_000L
private const val OPTIMISTIC_LOCAL_FORWARD_WINDOW_MS = 300_000L

internal interface DarkircNativeGateway {
    fun status(): String = darkircStatus()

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

    fun cancelReconnectWork(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(OutgoingChatReconnectWorker.UNIQUE_WORK_NAME)
    }

    fun scheduleReconnectWork(context: Context) {
        OutgoingChatReconnectWorker.schedule(context)
    }
}

private object DefaultDarkircNativeGateway : DarkircNativeGateway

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

package com.nighthawkapps.lib.android.sdk.chat

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.AeadConfig
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircContactCryptoConfig
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircCryptoStore
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatReadMark
import com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork
import com.nighthawkapps.lib.uniffi.blackhawk.DarkircEventCallback
import com.nighthawkapps.lib.uniffi.blackhawk.DarkircTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DarkfiChatControllerAuditRegressionTest {
    private val app: Application
        get() = RuntimeEnvironment.getApplication() as Application

    private lateinit var queueFile: File
    private lateinit var secureFile: File
    private lateinit var queueStore: DarkfiChatOutgoingQueueStore

    @Before
    fun setUp() {
        AeadConfig.register()
        val aead =
            KeysetHandle
                .generateNew(KeyTemplates.get("AES256_GCM"))
                .getPrimitive(Aead::class.java)
        ChatHistoryStore.aeadOverride = aead
        File(app.filesDir, "chat_history_v1.enc").delete()

        secureFile = File(app.filesDir, "test_controller_secure_${System.nanoTime()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(produceFile = { secureFile })
        DarkfiChatSecureStore.setDataStoreForTesting(dataStore)
        NighthawkContactStore.invalidate()
        ChatDeliveryStore.resetForTesting(app)
        app
            .getSharedPreferences("darkfi_chat_transport", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()

        queueFile = File.createTempFile("darkfi-controller-q-", ".json")
        queueStore = DarkfiChatOutgoingQueueStore(queueFile)
    }

    @After
    fun tearDown() {
        ChatHistoryStore.aeadOverride = null
        DarkfiChatSecureStore.setDataStoreForTesting(null)
        NighthawkContactStore.invalidate()
        ChatDeliveryStore.resetForTesting(app)
        runCatching { queueFile.delete() }
        runCatching { secureFile.delete() }
        runCatching { File(app.filesDir, "chat_history_v1.enc").delete() }
    }

    private class FakeNativeGateway : DarkircNativeGateway {
        var daemonStatus: String = "running"
        var phase: String = "connected"
        var sendHandler: (channel: String, nick: String, message: String) -> String = { _, _, _ -> "" }
        var resendHandler: (
            channel: String,
            nick: String,
            message: String,
            messageId: String,
        ) -> Unit = { _, _, _, _ -> }
        var retryDelaySecsHandler: (UInt) -> ULong? = { 60uL }
        var syncContactsCalls: Int = 0
        val sentCalls = mutableListOf<Triple<String, String, String>>()
        val resentCalls = mutableListOf<Pair<String, String>>()

        var nymPort: Int? = 9_061
        var statusAfterStart: String = "running"
        val startedTransports = CopyOnWriteArrayList<DarkircTransport>()

        @Volatile
        var callback: DarkircEventCallback? = null

        @Volatile
        var nymConnects = false

        override suspend fun nymSocksPort(context: Context): Int? = if (nymConnects) awaitCancellation() else nymPort

        override fun configure(
            dagsCount: UInt,
            fastMode: Boolean,
        ) = Unit

        override fun start(
            datastorePath: String,
            transport: DarkircTransport,
            socksPort: UShort,
            callback: DarkircEventCallback,
        ) {
            startedTransports += transport
            this.callback = callback
            daemonStatus = statusAfterStart
        }

        @Volatile
        var stops = 0

        @Volatile
        var stopHangs = false

        override fun stop() {
            stops += 1
            if (!stopHangs) daemonStatus = "not_running"
        }

        override fun status(): String = daemonStatus

        override fun connectionPhase(): String = phase

        override fun sendMessage(
            channel: String,
            nick: String,
            message: String,
        ): String {
            sentCalls += Triple(channel, nick, message)
            return sendHandler(channel, nick, message)
        }

        override fun resendMessage(
            channel: String,
            nick: String,
            message: String,
            messageId: String,
        ) {
            resentCalls += channel to messageId
            resendHandler(channel, nick, message, messageId)
        }

        override fun retryDelaySecs(attempt: UInt): ULong? = retryDelaySecsHandler(attempt)

        override fun syncContactsToNative(context: Context) {
            syncContactsCalls += 1
        }

        override fun cancelReconnectWork(context: Context) = Unit

        override fun scheduleReconnectWork(context: Context) = Unit
    }

    private fun TestScope.newController(gateway: FakeNativeGateway): DarkfiChatController {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        return DarkfiChatController(
            scope = backgroundScope,
            appContext = app,
            outgoingQueue = queueStore,
            nativeGateway = gateway,
            ioDispatcher = dispatcher,
        )
    }

    /** Without a tap on "Continue without Nym" no chat server may ever see the phone's own address. */
    @Test
    fun chatConnectsDirectlyOnlyAfterTheUserChoosesIt() {
        val nymTunnelDown = FakeNativeGateway().apply { nymPort = null }
        val nymReachesNobody = FakeNativeGateway().apply { statusAfterStart = "failed" }
        for (gateway in listOf(nymTunnelDown, nymReachesNobody)) {
            gateway.daemonStatus = "not_running"
            gateway.phase = "waiting_for_peers"
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val controller = DarkfiChatController(scope, app, queueStore, gateway)
            try {
                controller.connectOrRetry()
                runBlocking { withTimeout(10_000L) { controller.canContinueWithoutNym.first { it } } }
                assertFalse(DarkircTransport.DIRECT in gateway.startedTransports)

                gateway.statusAfterStart = "running"
                controller.continueWithoutNym()
                val deadline = System.currentTimeMillis() + 10_000L
                while (DarkircTransport.DIRECT !in gateway.startedTransports && System.currentTimeMillis() < deadline) {
                    Thread.sleep(20L)
                }
                assertEquals(DarkircTransport.DIRECT, gateway.startedTransports.last())
                assertFalse(controller.canContinueWithoutNym.value)
            } finally {
                scope.cancel()
            }
        }
    }

    /** "Continue without Nym" is no answer to a question about Tor: a later switch to Tor must not connect directly. */
    @Test
    fun theDirectConnectionChosenOverNymEndsWhenTheUserPicksTor() {
        val gateway = FakeNativeGateway().apply { nymPort = null }
        gateway.daemonStatus = "not_running"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, queueStore, gateway)
        try {
            controller.connectOrRetry()
            runBlocking {
                withTimeout(20_000L) {
                    controller.canContinueWithoutNym.first { it }
                    controller.continueWithoutNym()
                    while (gateway.startedTransports.isEmpty()) delay(20L)
                    assertEquals(listOf(DarkircTransport.DIRECT), gateway.startedTransports.toList())
                    delay(500L)

                    // The daemon dies by itself, so nothing called stop() before the switch.
                    gateway.daemonStatus = "failed"
                    val preferences = DarkfiChatPreferences(app)
                    preferences.useEmbeddedTor = false
                    preferences.socksPort = 1
                    preferences.privacyNetwork = PrivacyNetwork.Tor
                    controller.connectionState.first { it == DarkfiChatConnectionState.Error }
                    controller.restartIfNetworkChanged()

                    val torWasTried = setOf(ChatText.STATUS_WAITING_FOR_TOR, ChatText.STATUS_TOR_UNREACHABLE)
                    while (controller.diagnosticDetail.value !in torWasTried && gateway.startedTransports.size == 1) {
                        delay(20L)
                    }
                }
            }
            assertEquals(listOf(DarkircTransport.DIRECT), gateway.startedTransports.toList())
        } finally {
            scope.cancel()
        }
    }

    /** Settings restarts the daemon with a stop inside. That stop must not cancel the restart. */
    @Test
    fun aRestartStartsTheDaemonAgainAndALaterStopEndsIt() {
        val gateway = FakeNativeGateway().apply { nymPort = 9_061 }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, queueStore, gateway)
        try {
            runBlocking { withTimeout(20_000L) { assertTrue(controller.restartDaemon()) } }
            assertEquals(1, gateway.startedTransports.size)
            controller.stop()
            assertEquals("not_running", gateway.daemonStatus)
        } finally {
            scope.cancel()
        }
    }

    /** The user closes chat while the restart still waits for the old daemon. */
    @Test
    fun aStopDuringARestartLeavesTheDaemonStopped() {
        val gateway = FakeNativeGateway().apply { daemonStatus = "not_running" }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, queueStore, gateway)
        try {
            controller.connectOrRetry()
            val deadline = System.currentTimeMillis() + 10_000L
            while (gateway.startedTransports.isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(20L)
            assertEquals(listOf(DarkircTransport.NYM), gateway.startedTransports.toList())
            Thread.sleep(500L)

            gateway.stopHangs = true
            val stopsBefore = gateway.stops
            DarkfiChatPreferences(app).apply {
                disableDirectConnection = false
                privacyNetwork = PrivacyNetwork.Direct
            }
            controller.restartIfNetworkChanged()
            while (gateway.stops == stopsBefore && System.currentTimeMillis() < deadline) Thread.sleep(20L)
            assertTrue(gateway.stops > stopsBefore)
            controller.stop()
            gateway.stopHangs = false
            gateway.daemonStatus = "not_running"
            Thread.sleep(1_500L)
            assertEquals(listOf(DarkircTransport.NYM), gateway.startedTransports.toList())
        } finally {
            scope.cancel()
        }
    }

    /** Nym can take minutes to connect. Another network chosen in that time counts at once. */
    @Test
    fun aNetworkChosenWhileNymStillConnectsIsUsed() {
        val gateway = FakeNativeGateway().apply { daemonStatus = "not_running" }
        gateway.nymConnects = true
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, queueStore, gateway)
        try {
            controller.connectOrRetry()
            runBlocking {
                withTimeout(10_000L) {
                    controller.diagnosticDetail.first { it == ChatText.STATUS_WAITING_FOR_NYM }
                    DarkfiChatPreferences(app).apply {
                        disableDirectConnection = false
                        privacyNetwork = PrivacyNetwork.Direct
                    }
                    controller.restartIfNetworkChanged()
                    while (gateway.startedTransports.isEmpty()) delay(20L)
                }
            }
            assertEquals(listOf(DarkircTransport.DIRECT), gateway.startedTransports.toList())
        } finally {
            scope.cancel()
        }
    }

    /** Closing chat while it connects is no failure. */
    @Test
    fun aStopWhileNymConnectsShowsNoError() {
        val gateway = FakeNativeGateway().apply { daemonStatus = "not_running" }
        gateway.nymConnects = true
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, queueStore, gateway)
        try {
            controller.connectOrRetry()
            runBlocking {
                withTimeout(10_000L) { controller.diagnosticDetail.first { it == ChatText.STATUS_WAITING_FOR_NYM } }
            }
            controller.stop()
            Thread.sleep(500L)
            assertEquals(DarkfiChatConnectionState.Disconnected, controller.connectionState.value)
            assertEquals(null, controller.diagnosticDetail.value)
        } finally {
            scope.cancel()
        }
    }

    /** The first sync over Nym takes minutes. Each hour of history must show once it is there. */
    @Test
    fun messagesShowWhileTheSyncStillRuns() {
        val gateway = FakeNativeGateway().apply { daemonStatus = "not_running" }
        gateway.phase = "syncing_dag"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, queueStore, gateway)
        try {
            controller.connectOrRetry()
            runBlocking {
                withTimeout(10_000L) {
                    while (gateway.callback == null) delay(20L)
                    gateway.callback?.onMessage("first-hour", "#dev", "alice", "hi", 1_000uL, false)
                    val shown = controller.messagesByChannel.first { it["#dev"].orEmpty().isNotEmpty() }
                    assertEquals(listOf("first-hour"), shown["#dev"].orEmpty().map { it.eventId })
                }
            }
            assertEquals(DarkfiChatConnectionState.Connecting, controller.connectionState.value)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun and02_fastAckDuringImmediateSend_doesNotLeaveRecordStuckAwaitingAck() =
        runTest {
            val gateway = FakeNativeGateway()
            lateinit var controller: DarkfiChatController
            gateway.sendHandler = { _, _, _ ->
                // Simulate fast ACK arriving before sendChatMessage returns to the caller.
                controller.handleDelivered("fast-ack-immediate")
                "fast-ack-immediate"
            }
            controller = newController(gateway)
            runCurrent()

            controller.sendToChannel("alice", "hello fast ack")
            runCurrent()

            assertTrue(ChatDeliveryStore.isDelivered(app, "fast-ack-immediate"))
            assertTrue(queueStore.loadAll().isEmpty())
        }

    @Test
    fun and02_fastAckDuringQueuedDrain_removesRecordInsteadOfRequeueingAwaitingAck() =
        runTest {
            val gateway = FakeNativeGateway()
            lateinit var controller: DarkfiChatController
            gateway.sendHandler = { _, _, _ ->
                controller.handleDelivered("fast-ack-drain")
                "fast-ack-drain"
            }
            controller = newController(gateway)
            runCurrent()

            queueStore.enqueue(
                PendingOutgoingChatRecord(
                    id = "rec-fast-1",
                    channelNormalized = "alice",
                    textSanitized = "queued hello",
                    queuedAtEpochMs = 1_000L,
                ),
            )

            assertTrue(controller.drainOutgoingQueue())
            assertTrue(ChatDeliveryStore.isDelivered(app, "fast-ack-drain"))
            assertTrue(queueStore.loadAll().isEmpty())
        }

    /** The resend ticker, a reconnect and the background worker may all drain at the same moment. */
    @Test
    fun twoDrainsAtOnceSendAQueuedMessageOnce() =
        runTest {
            val gateway = FakeNativeGateway()
            val sending = CountDownLatch(1)
            val release = CountDownLatch(1)
            gateway.sendHandler = { _, _, _ ->
                sending.countDown()
                release.await(5, TimeUnit.SECONDS)
                "sent-once"
            }
            val controller = newController(gateway)
            runCurrent()
            queueStore.enqueue(
                PendingOutgoingChatRecord(
                    id = "rec-once",
                    channelNormalized = "alice",
                    textSanitized = "only once",
                    queuedAtEpochMs = 1_000L,
                ),
            )

            val first = thread { controller.drainOutgoingQueue() }
            assertTrue(sending.await(5, TimeUnit.SECONDS))
            val second = thread { controller.drainOutgoingQueue() }
            second.join(500)
            release.countDown()
            first.join(5_000)
            second.join(5_000)

            assertEquals(1, gateway.sentCalls.size)
            assertEquals("sent-once", queueStore.loadAll().single().deliveryId)
        }

    @Test
    fun and02_resendIfDue_dropsAlreadyDeliveredEntryWithoutResending() =
        runTest {
            val gateway = FakeNativeGateway()
            val controller = newController(gateway)
            runCurrent()

            ChatDeliveryStore.markDelivered(app, "already-delivered-1")
            ChatDeliveryStore.markDelivered(app, "already-delivered-2")
            queueStore.enqueue(
                PendingOutgoingChatRecord(
                    id = "rec-done-due",
                    channelNormalized = "alice",
                    textSanitized = "first",
                    queuedAtEpochMs = 1_000L,
                    delivery = "awaiting_ack",
                    deliveryId = "already-delivered-1",
                    nextAttemptAtMs = 0L,
                ),
            )
            queueStore.enqueue(
                PendingOutgoingChatRecord(
                    id = "rec-done-future",
                    channelNormalized = "alice",
                    textSanitized = "second",
                    queuedAtEpochMs = 1_000L,
                    delivery = "awaiting_ack",
                    deliveryId = "already-delivered-2",
                    nextAttemptAtMs = Long.MAX_VALUE,
                ),
            )

            assertTrue(controller.drainOutgoingQueue())
            assertTrue(gateway.resentCalls.isEmpty())
            assertTrue(queueStore.loadAll().isEmpty())
        }

    @Test
    fun and03_drainOutgoingQueue_perRecordFailureWhileConnected_sendsSubsequentRecords() =
        runTest {
            val gateway = FakeNativeGateway()
            gateway.daemonStatus = "not_running"
            gateway.phase = "stopped"
            val controller = newController(gateway)
            runCurrent()

            // Queue 3 messages while offline so both outgoingQueue and UI lines exist.
            controller.sendToChannel("#dev", "msg-1-bad")
            controller.sendToChannel("#dev", "msg-2-ok")
            controller.sendToChannel("#dev", "msg-3-ok")
            runCurrent()
            assertEquals(3, queueStore.loadAll().size)

            // Reconnect: record #1 fails with a per-record error while daemon stays connected.
            gateway.daemonStatus = "running"
            gateway.phase = "connected"
            gateway.sendHandler = { _, _, body ->
                if (body == "msg-1-bad") {
                    error("per-record send failure")
                }
                ""
            }

            val drained = controller.drainOutgoingQueue()

            assertTrue(drained)
            assertEquals(listOf("msg-1-bad", "msg-2-ok", "msg-3-ok"), gateway.sentCalls.map { it.third })
            val remaining = queueStore.loadAll()
            assertEquals(1, remaining.size)
            assertEquals("msg-1-bad", remaining.single().textSanitized)
            assertEquals("failed", remaining.single().delivery)

            val uiLines = controller.messagesByChannel.value["#dev"].orEmpty()
            assertTrue(uiLines.first { it.text == "msg-1-bad" }.eventId.startsWith("failed-"))
            assertTrue(uiLines.first { it.text == "msg-2-ok" }.eventId.startsWith("local-"))
            assertTrue(uiLines.first { it.text == "msg-3-ok" }.eventId.startsWith("local-"))
        }

    @Test
    fun and03_resendIfDue_failureWhileConnected_doesNotHeadOfLineBlockFollowingResends() =
        runTest {
            val gateway = FakeNativeGateway()
            gateway.resendHandler = { _, _, _, messageId ->
                when (messageId) {
                    "did-missing" -> error("DM contact is not registered: ghost")
                    "did-transient" -> error("transient relay failure")
                    else -> Unit
                }
            }
            val controller = newController(gateway)
            runCurrent()

            val beforeMs = System.currentTimeMillis()
            queueStore.enqueue(
                PendingOutgoingChatRecord(
                    id = "r1",
                    channelNormalized = "ghost",
                    textSanitized = "m1",
                    queuedAtEpochMs = 1_000L,
                    delivery = "awaiting_ack",
                    deliveryId = "did-missing",
                    attempts = 0,
                    nextAttemptAtMs = 0L,
                ),
            )
            queueStore.enqueue(
                PendingOutgoingChatRecord(
                    id = "r2",
                    channelNormalized = "bob",
                    textSanitized = "m2",
                    queuedAtEpochMs = 1_000L,
                    delivery = "awaiting_ack",
                    deliveryId = "did-transient",
                    attempts = 0,
                    nextAttemptAtMs = 0L,
                ),
            )
            queueStore.enqueue(
                PendingOutgoingChatRecord(
                    id = "r3",
                    channelNormalized = "carol",
                    textSanitized = "m3",
                    queuedAtEpochMs = 1_000L,
                    delivery = "awaiting_ack",
                    deliveryId = "did-ok",
                    attempts = 0,
                    nextAttemptAtMs = 0L,
                ),
            )

            assertTrue(controller.drainOutgoingQueue())
            // All 3 records were processed; r3 was NOT blocked by r1 or r2.
            assertTrue(gateway.resentCalls.any { it.second == "did-ok" })

            val byId = queueStore.loadAll().associateBy { it.id }
            assertEquals("failed", byId.getValue("r1").delivery)
            assertEquals("awaiting_ack", byId.getValue("r2").delivery)
            assertEquals(1, byId.getValue("r2").attempts)
            assertTrue(byId.getValue("r2").nextAttemptAtMs >= beforeMs + 60_000L)
            assertEquals("awaiting_ack", byId.getValue("r3").delivery)
            assertEquals(1, byId.getValue("r3").attempts)
        }

    @Test
    fun and03_drainOutgoingQueue_stopsWhenDaemonDisconnects() =
        runTest {
            val gateway = FakeNativeGateway()
            gateway.sendHandler = { _, _, _ ->
                gateway.daemonStatus = "not_running"
                gateway.phase = "stopped"
                error("daemon stopped")
            }
            val controller = newController(gateway)
            runCurrent()

            queueStore.enqueue(
                PendingOutgoingChatRecord(
                    id = "d1",
                    channelNormalized = "#dev",
                    textSanitized = "first",
                    queuedAtEpochMs = 1_000L,
                ),
            )
            queueStore.enqueue(
                PendingOutgoingChatRecord(
                    id = "d2",
                    channelNormalized = "#dev",
                    textSanitized = "second",
                    queuedAtEpochMs = 2_000L,
                ),
            )

            assertFalse(controller.drainOutgoingQueue())
            assertEquals(1, gateway.sentCalls.size)
            val byId = queueStore.loadAll().associateBy { it.id }
            assertEquals("queued", byId.getValue("d1").delivery)
            assertEquals("queued", byId.getValue("d2").delivery)
        }

    @Test
    fun and08_slashMsg_resolvesContactTargetAndUsesSendRegisteringContacts() =
        runTest {
            DarkircCryptoStore.upsertContact(
                app,
                DarkircContactCryptoConfig(
                    nick = "Alice",
                    myDmChachaSecretBase58 = "11111111111111111111111111111111",
                    dmChachaPublicBase58 = "4wBqpZM9xaSheZzJSMawUKKwhdpChKbZ5eu5ky4Vigw",
                ),
            )
            val gateway = FakeNativeGateway()
            var attempts = 0
            gateway.sendHandler = { _, _, _ ->
                attempts += 1
                if (attempts == 1) {
                    error("DM contact is not registered: Alice")
                }
                "did-slash-msg"
            }
            val controller = newController(gateway)
            runCurrent()
            controller.refreshDmStateFromDisk()

            controller.sendToChannel("#nighthawk", "/msg alice secret ping")
            runCurrent()

            assertEquals(1, gateway.syncContactsCalls)
            assertEquals(2, gateway.sentCalls.size)
            assertEquals("Alice", gateway.sentCalls[0].first)
            assertEquals("secret ping", gateway.sentCalls[0].third)
            assertEquals("Alice", gateway.sentCalls[1].first)
            assertEquals("secret ping", gateway.sentCalls[1].third)
        }

    @Test
    fun slashMsg_showsTheMessageAndResendsItUntilItIsAcknowledged() =
        runTest {
            val gateway = FakeNativeGateway()
            gateway.sendHandler = { _, _, _ -> "did-1" }
            val controller = newController(gateway)
            runCurrent()

            controller.sendToChannel("#nighthawk", "/msg bob hello there")
            runCurrent()

            assertEquals(listOf("hello there"), controller.outgoingTexts("bob"))
            assertEquals("did-1", queueStore.loadAll().single().deliveryId)
        }

    @Test
    fun slashMsgAndSlashMe_waitForTheConnectionLikeOtherMessages() =
        runTest {
            val gateway = FakeNativeGateway().apply { phase = "waiting_for_peers" }
            val controller = newController(gateway)
            runCurrent()

            controller.sendToChannel("#nighthawk", "/msg bob hello there")
            controller.sendToChannel("#nighthawk", "/me waves")
            runCurrent()

            assertTrue(gateway.sentCalls.isEmpty())
            val queued = queueStore.loadAll()
            assertEquals(listOf("bob", "#nighthawk"), queued.map { it.channelNormalized })
            assertEquals("hello there", queued[0].textSanitized)
            assertTrue(queued[1].textSanitized.startsWith("* ") && queued[1].textSanitized.endsWith(" waves"))
        }

    @Test
    fun slashMsg_thatCannotBeSentIsMarkedAsFailed() =
        runTest {
            val gateway = FakeNativeGateway()
            gateway.sendHandler = { _, _, _ -> error("no route") }
            val controller = newController(gateway)
            runCurrent()

            controller.sendToChannel("#nighthawk", "/msg bob hello there")
            runCurrent()

            val line =
                controller.messagesByChannel.value["bob"]
                    .orEmpty()
                    .single { it.isOutgoing }
            assertTrue(line.eventId, line.eventId.startsWith("failed-"))
        }

    @Test
    fun slashMsg_doesNotRunItsTextAsACommand() =
        runTest {
            val gateway = FakeNativeGateway()
            val controller = newController(gateway)
            runCurrent()

            controller.sendToChannel("#nighthawk", "/msg bob /clear")
            runCurrent()

            assertEquals("bob" to "/clear", gateway.sentCalls.single().let { it.first to it.third })
        }

    @Test
    fun commandsAnswerInTheChannelAndKeepTheirSyntax() =
        runTest {
            val controller = newController(FakeNativeGateway())
            runCurrent()

            controller.sendToChannel("#nighthawk", "/help")
            controller.sendToChannel("#nighthawk", "/dance")
            controller.sendToChannel("#nighthawk", "/nick bob_1")

            val lines =
                controller.messagesByChannel.value["#nighthawk"]
                    .orEmpty()
                    .map { it.text }
            assertEquals(3, lines.size)
            assertEquals(8, lines[0].lines().size)
            assertTrue(lines[0], lines[0].contains("\n  /msg <target> <text> — "))
            assertTrue(lines[1], lines[1].contains("'/dance'"))
            assertTrue(lines[2], lines[2].endsWith("bob_1"))
        }

    private fun DarkfiChatController.outgoingTexts(channel: String): List<String> =
        messagesByChannel.value[channel]
            .orEmpty()
            .filter { it.isOutgoing }
            .map { it.text }

    @Test
    fun theReadMarkIsThereAfterARestartAndGoesWithTheContact() =
        runTest {
            listOf("a1", "a2").forEachIndexed { at, id ->
                ChatHistoryStore.append(
                    app,
                    ChatChannelMessage(
                        eventId = id,
                        channel = "alice",
                        nick = "alice",
                        text = id,
                        timestampMs = at + 1L,
                    ),
                )
            }
            val controller = newController(FakeNativeGateway())
            runCurrent()
            controller.markThreadRead("alice", "a2")
            controller.markThreadRead("alice", "a1")
            controller.flushReadMarks()
            runCurrent()

            val restarted = newController(FakeNativeGateway())
            runCurrent()
            assertEquals(mapOf("alice" to ChatReadMark("a2", 2L)), restarted.readMarks.value)

            restarted.removeDmContact("Alice").getOrThrow()
            assertTrue(restarted.readMarks.value!!.isEmpty())
            assertTrue(ChatHistoryStore.loadReadMarks(app).isEmpty())
        }

    /** DarkIRC replays its history at every start, also what the thread no longer keeps. */
    @Test
    fun aReplayedMessageOlderThanAFullThreadIsNotShownAsNew() {
        val now = System.currentTimeMillis()
        val kept =
            List(ChatHistoryStore.MAX_PER_THREAD) { at ->
                ChatChannelMessage(
                    eventId = "kept-$at",
                    channel = "#dev",
                    nick = "x",
                    text = "$at",
                    timestampMs = now + at,
                )
            }
        kept.forEach { ChatHistoryStore.append(app, it) }
        val gateway = FakeNativeGateway().apply { daemonStatus = "not_running" }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, queueStore, gateway)
        try {
            runBlocking { withTimeout(10_000L) { controller.readMarks.first { it != null } } }
            controller.connectOrRetry()
            val deadline = System.currentTimeMillis() + 10_000L
            while (gateway.callback == null && System.currentTimeMillis() < deadline) {
                Thread.sleep(20L)
            }
            val daemon = gateway.callback!!
            daemon.onMessage("trimmed", "#dev", "x", "old", (now - 60_000L).toULong(), false)
            daemon.onMessage("missed", "#dev", "x", "new", (now + 60_000L).toULong(), false)

            val shown = controller.messagesByChannel.value.getValue("#dev")
            assertEquals(kept.map { it.eventId } + "missed", shown.map { it.eventId })
        } finally {
            scope.cancel()
        }
    }
}

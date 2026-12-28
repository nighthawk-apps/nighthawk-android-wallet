package com.nighthawkapps.lib.android.sdk.chat

import android.app.Application
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircContactCryptoConfig
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircCryptoStore
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatReadMark
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DarkfiChatControllerAuditRegressionTest {
    private val app: Application
        get() = RuntimeEnvironment.getApplication() as Application

    @get:Rule
    val storage = ChatStorageRule()

    private val queueStore get() = storage.queueStore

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

    /**
     * DarkIRC replays its history at every start, also what the thread no longer keeps. A new message
     * pushes the oldest out, in memory as on disk: anyone can write to a public channel without end.
     */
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
            assertEquals(kept.drop(1).map { it.eventId } + "missed", shown.map { it.eventId })
        } finally {
            scope.cancel()
        }
    }
}

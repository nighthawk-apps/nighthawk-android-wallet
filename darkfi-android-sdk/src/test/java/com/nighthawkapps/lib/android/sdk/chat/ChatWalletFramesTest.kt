package com.nighthawkapps.lib.android.sdk.chat

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ChatWalletFramesTest {
    private val app: Application
        get() = RuntimeEnvironment.getApplication() as Application

    @get:Rule
    val storage = ChatStorageRule()

    private fun TestScope.newController(gateway: FakeNativeGateway): DarkfiChatController =
        DarkfiChatController(
            scope = backgroundScope,
            appContext = app,
            outgoingQueue = storage.queueStore,
            nativeGateway = gateway,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )

    @Test
    fun prefixHelpersAndPaymentSuppressionWork() {
        assertTrue(ChatWalletFrames.isClueKeyFrame("  NHCLUE1:abc"))
        assertTrue(ChatWalletFrames.isPaymentNoticeFrame("NHPAY1:xyz"))
        assertTrue(ChatWalletFrames.isReservedWalletFrame(" NHCLUE1:abc"))
        assertTrue(ChatWalletFrames.isReservedWalletFrame("NHPAY1:xyz"))
        assertFalse(ChatWalletFrames.isReservedWalletFrame("hello world"))
        assertTrue(isOnlyChatPayment("NHPAY1:xyz"))
        assertEquals("1.5 DRK", ChatWalletFrames.formatNoticeAmount(150_000_000L, "token1", "DRK"))
        assertEquals(
            "0.00000001 abcdef12…",
            ChatWalletFrames.formatNoticeAmount(1L, "abcdef1234567890", null),
        )
    }

    @Test
    fun contactSupportsWalletFrames_requiresVerifiedOmr4AndRatchet() {
        val verifiedOmr4 =
            NighthawkContact(
                id = "alice",
                nickname = "Alice",
                dmPublicKey = "k",
                walletAddress = null,
                capabilities = listOf("dm", "dr", "pq", "omr4"),
                signatureVerified = true,
            )
        assertTrue(ChatWalletFrames.contactSupportsWalletFrames(verifiedOmr4, ratchetCapable = true))
        assertFalse(ChatWalletFrames.contactSupportsWalletFrames(verifiedOmr4, ratchetCapable = false))
        assertFalse(
            ChatWalletFrames.contactSupportsWalletFrames(
                verifiedOmr4.copy(signatureVerified = false),
                ratchetCapable = true,
            ),
        )
        assertFalse(
            ChatWalletFrames.contactSupportsWalletFrames(
                verifiedOmr4.copy(capabilities = listOf("dm", "dr", "pq")),
                ratchetCapable = true,
            ),
        )
        assertFalse(ChatWalletFrames.contactSupportsWalletFrames(null, ratchetCapable = true))
    }

    @Test
    fun manualWalletFrameSendsAreRefused() =
        runTest {
            val gateway = FakeNativeGateway()
            val controller = newController(gateway)
            runCurrent()

            controller.sendToChannel("#dev", "NHCLUE1:forged")
            controller.sendToChannel("alice", "  NHPAY1:forged")
            controller.sendToChannel("#dev", "/msg alice NHPAY1:forged")
            runCurrent()

            assertTrue(gateway.sentCalls.isEmpty())
            assertTrue(storage.queueStore.loadAll().isEmpty())
        }

    @Test
    fun clueKeyFramesDropped_noticesDeduplicatedCaseInsensitively_blankEchoNickFilled() {
        val gateway = FakeNativeGateway().apply { daemonStatus = "not_running" }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, storage.queueStore, gateway)
        try {
            controller.ircNickname = "me_nick"
            controller.connectOrRetry()
            val deadline = System.currentTimeMillis() + 10_000L
            while (gateway.callback == null && System.currentTimeMillis() < deadline) {
                Thread.sleep(20L)
            }
            val callback = gateway.callback!!

            callback.onMessage("nhmsg:0000000000000001", "alice", "alice", "NHCLUE1:chunk", 1_000uL, false)
            callback.onMessage("nhmsg:ABCDEF0123456789", "alice", "", "NHPAY1:payload", 2_000uL, true)
            callback.onMessage("nhmsg:abcdef0123456789", "alice", "alice", "NHPAY1:payload", 2_000uL, true)

            val shown = controller.messagesByChannel.value["alice"].orEmpty()
            assertEquals(1, shown.size)
            assertEquals("me_nick", shown.single().nick)
            assertEquals("NHPAY1:payload", shown.single().text)
        } finally {
            scope.cancel()
        }
    }
}

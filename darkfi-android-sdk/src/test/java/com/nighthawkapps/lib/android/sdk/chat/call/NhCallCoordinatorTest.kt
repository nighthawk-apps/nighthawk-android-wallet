package com.nighthawkapps.lib.android.sdk.chat.call

import android.view.Surface
import com.nighthawkapps.lib.android.sdk.chat.ChatText
import com.nighthawkapps.lib.android.sdk.time.nowUnixSeconds
import com.nighthawkapps.lib.uniffi.blackhawk_rtc.RtcCallEndReason
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val ID = "aabbccddeeff0011"
private const val OTHER_ID = "1100ffeeddccbbaa"

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class NhCallCoordinatorTest {
    private val media = FakeMedia()
    private val presence = FakePresence()
    private val sent = mutableListOf<Pair<String, String>>()
    private val recorded = mutableListOf<ChatText>()
    private val details = mutableListOf<ChatText?>()
    private val now = nowUnixSeconds()

    @Before
    fun setUp() {
        NhCallSession.resetForTesting()
        NhCallRinger.resetForTesting()
    }

    @After
    fun tearDown() {
        NhCallSession.resetForTesting()
        NhCallRinger.resetForTesting()
    }

    @Test
    fun anOfferRingsAndAnsweringConnects() =
        runTest {
            val calls = coordinator()
            calls.onFrame("alice", CallFrames.offer(at = now))
            runCurrent()
            assertEquals(NhCallSession.Phase.Incoming, phase())
            assertTrue(NhCallRinger.isRinging)
            assertEquals("incoming alice", presence.shown)

            calls.answer(withVideo = true)
            runCurrent()
            assertEquals(NhCallSession.Phase.Active, phase())
            assertFalse(NhCallRinger.isRinging)
            assertEquals(listOf("prepare $ID", "accept video=true"), media.log)
        }

    @Test
    fun anOfferTheEngineRefusesNeverRings() =
        runTest {
            media.works = false
            val calls = coordinator()
            calls.onFrame("alice", CallFrames.offer(at = now))
            runCurrent()
            assertNull(NhCallSession.snapshot.value)
            assertFalse(NhCallRinger.isRinging)
            assertNull(presence.shown)
            assertEquals(listOf(ChatText.CALL_MISSED_REASON), recorded)
            assertEquals(listOf<ChatText?>(ChatText.CALL_RELAY_MISSING), details)
        }

    @Test
    fun aCallThatCannotStartFailsInsteadOfSendingAFakeOffer() =
        runTest {
            media.works = false
            coordinator().place("alice", video = false)
            runCurrent()
            assertEquals(NhCallSession.Phase.Ended, phase())
            assertTrue(sent.isEmpty())
            assertEquals(ChatText.CALL_RELAY_MISSING, recorded.last())
        }

    @Test
    fun candidatesThatArriveBeforeTheirOfferAreKeptForIt() =
        runTest {
            val calls = coordinator()
            val early = CallFrames.candidate(at = now)
            calls.onFrame("alice", early)
            calls.onFrame("mallory", CallFrames.candidate(at = now, port = 1))
            calls.onFrame("alice", CallFrames.offer(at = now))
            val late = CallFrames.candidate(at = now, port = 2)
            calls.onFrame("alice", late)
            calls.onFrame("mallory", CallFrames.candidate(at = now, port = 3))
            runCurrent()
            assertEquals(listOf("prepare $ID", "signal $early", "signal $late"), media.log)
        }

    @Test
    fun hangingUpWhileTheEngineStillStartsEndsTheCall() =
        runTest {
            val calls = coordinator()
            calls.place("alice", video = false)
            calls.hangUp()
            runCurrent()
            val id = NhCallSession.snapshot.value!!.callId
            assertEquals(listOf("start $id", "stop $id"), media.log)
            assertEquals(listOf("alice" to "goodbye $id"), sent)
            assertNull(presence.shown)
        }

    @Test
    fun theEngineEndingTheCallIsShownOnce() =
        runTest {
            val calls = coordinator()
            calls.onFrame("alice", CallFrames.offer(at = now))
            runCurrent()
            calls.answer()
            media.listener?.onEnded(ID, RtcCallEndReason.VERIFICATION_FAILED)
            media.listener?.onEnded(ID, RtcCallEndReason.PEER_HUNG_UP)
            calls.onFrame("alice", CallFrames.plain("H", at = now))
            runCurrent()
            assertEquals(NhCallSession.Phase.Ended, phase())
            assertEquals(1, recorded.count { it == ChatText.CALL_ENDED || it == ChatText.CALL_TAMPERED })
            assertEquals(ChatText.CALL_TAMPERED, recorded.last())
            assertTrue(sent.isEmpty())

            advanceTimeBy(2_000)
            assertNull(NhCallSession.snapshot.value)
        }

    @Test
    fun theEndOfAnEarlierCallLeavesTheNextOneAlone() =
        runTest {
            val calls = coordinator()
            calls.place("alice", video = false)
            runCurrent()
            val first = NhCallSession.snapshot.value!!.callId
            calls.hangUp()
            calls.place("bob", video = false)
            media.listener?.onEnded(first, RtcCallEndReason.LOCAL)
            advanceTimeBy(2_000)
            assertEquals(NhCallSession.Phase.Outgoing, phase())
            assertEquals("bob", NhCallSession.snapshot.value?.peerLabel)
        }

    /** Hanging up is queued behind the offer that came in just before. */
    @Test
    fun hangingUpNeverEndsTheNextCall() =
        runTest {
            val calls = coordinator()
            calls.place("alice", video = false)
            runCurrent()
            val first = NhCallSession.snapshot.value!!.callId
            calls.onFrame("bob", CallFrames.offer(at = now))
            calls.hangUp()
            runCurrent()
            assertEquals("bob", NhCallSession.snapshot.value?.peerLabel)
            assertEquals(NhCallSession.Phase.Incoming, phase())
            assertTrue(NhCallRinger.isRinging)
            assertEquals(ID, media.running)
            assertEquals(listOf("alice" to "goodbye $first"), sent)
        }

    /** The next offer is queued before the user's tap on the call that just ended. */
    @Test
    fun answeringNeverTakesTheNextCall() =
        runTest {
            val calls = coordinator()
            calls.onFrame("alice", CallFrames.offer(at = now))
            runCurrent()
            calls.onFrame("alice", CallFrames.plain("H", at = now))
            calls.onFrame("bob", CallFrames.offer(at = now, id = OTHER_ID))
            calls.answer()
            runCurrent()
            assertEquals("bob", NhCallSession.snapshot.value?.peerLabel)
            assertEquals(NhCallSession.Phase.Incoming, phase())
            assertEquals(listOf("prepare $ID", "stop $ID", "prepare $OTHER_ID"), media.log)
        }

    @Test
    fun answeringWhileTheEngineIsSetUpStopsTheRinging() =
        runTest {
            val calls = coordinator()
            val early = CallFrames.candidate(at = now)
            calls.onFrame("alice", early)
            media.duringSetup = { calls.answer() }
            calls.onFrame("alice", CallFrames.offer(at = now))
            runCurrent()
            assertEquals(NhCallSession.Phase.Active, phase())
            assertFalse(NhCallRinger.isRinging)
            assertEquals("ours alice", presence.shown)
            assertEquals(listOf("prepare $ID", "signal $early", "accept video=true"), media.log)
        }

    @Test
    fun decliningWhileTheEngineIsSetUpStaysQuiet() =
        runTest {
            val calls = coordinator()
            media.duringSetup = { calls.hangUp() }
            calls.onFrame("alice", CallFrames.offer(at = now))
            runCurrent()
            assertEquals(NhCallSession.Phase.Ended, phase())
            assertFalse(NhCallRinger.isRinging)
            assertNull(presence.shown)
            assertEquals(listOf(ChatText.CALL_DECLINED), recorded)
            assertEquals(listOf("alice" to "goodbye $ID"), sent)
        }

    @Test
    fun aContactWithAnotherVersionLeavesOneNote() =
        runTest {
            val calls = coordinator()
            repeat(2) { calls.onFrame("alice", CallFrames.offerOfOlderApp(at = now)) }
            runCurrent()
            assertEquals(listOf(ChatText.CALL_MISSED_UPDATE_NEEDED), recorded)
            assertNull(NhCallSession.snapshot.value)
            assertTrue(media.log.isEmpty())
        }

    private fun phase() = NhCallSession.snapshot.value?.phase

    private fun TestScope.coordinator() =
        NhCallCoordinator(
            scope = backgroundScope,
            dispatcher = StandardTestDispatcher(testScheduler),
            media = media,
            presence = presence,
            iceConfig = { NhCallIceConfig() },
            sendSignal = { peer, wire -> sent += peer to wire },
            record = { _, text, detail ->
                recorded += text
                details += detail
            },
        )

    private class FakePresence : CallPresence {
        var shown: String? = null

        override fun show(
            peerLabel: String,
            video: Boolean,
            ringing: Boolean,
            incoming: Boolean,
        ) {
            shown = "${if (incoming) "incoming" else "ours"} $peerLabel"
        }

        override fun hide() {
            shown = null
        }
    }

    private class FakeMedia : CallMedia {
        var works = true

        /** Call id and peer of the running engine. */
        var running: String? = null
        private var peer = ""

        /** What the user does while an incoming call is set up. */
        var duringSetup: () -> Unit = {}
        val log = mutableListOf<String>()
        override var listener: CallMedia.Listener? = null

        override fun startOutgoing(
            peerLabel: String,
            callId: String,
            video: Boolean,
            iceConfig: NhCallIceConfig,
        ) = begin(peerLabel, callId, "start $callId")

        override fun prepareIncoming(
            peerLabel: String,
            callId: String,
            offerWire: String,
            iceConfig: NhCallIceConfig,
        ) = begin(peerLabel, callId, "prepare $callId").also { duringSetup() }

        override fun acceptIncoming(
            callId: String,
            video: Boolean,
        ) = callId == running && step("accept video=$video")

        override fun applyAnswer(
            callId: String,
            wire: String,
            video: Boolean,
        ) = callId == running && step("answer video=$video")

        override fun applySignal(wire: String) {
            step("signal $wire")
        }

        override fun setMuted(muted: Boolean) = Unit

        override fun setCameraOn(on: Boolean) = Unit

        override fun regatherIce() = Unit

        override fun stop(
            callId: String,
            sayGoodbye: Boolean,
        ): String? {
            step("stop $callId")
            if (callId != running) return null
            running = null
            return "goodbye $callId".takeIf { sayGoodbye }
        }

        /** Like the bridge: a call that is still up makes way and says goodbye. */
        private fun begin(
            peerLabel: String,
            callId: String,
            what: String,
        ): Boolean {
            running?.let { listener?.onOutgoingSignal(peer, "goodbye $it") }
            peer = peerLabel
            running = callId.takeIf { works }
            return step(what)
        }

        override fun attachRemoteSurface(surface: Surface?) = Unit

        override fun setUiCameraAttached(attached: Boolean) = Unit

        override fun pushCameraFrame(frame: CameraFrame) = Unit

        private fun step(what: String): Boolean {
            log += what
            return works
        }
    }
}

package com.nighthawkapps.lib.android.sdk.chat.call

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val ID = "aabbccddeeff0011"

class NhCallSessionTest {
    @After
    fun tearDown() {
        NhCallSession.resetForTesting()
    }

    @Test
    fun anEndedCallNeverRingsAgain() {
        assertEquals(NhCallSession.Transition.IncomingOffer, receive("alice", NhCallSignal.Kind.Offer))
        assertEquals(NhCallSession.Phase.Active, NhCallSession.accept()?.phase)
        assertEquals(ID, NhCallSession.end()?.callId)

        // DarkIRC replays its history after a restart.
        assertEquals(NhCallSession.Transition.Ignored, receive("alice", NhCallSignal.Kind.Offer))
        assertEquals(NhCallSession.Phase.Ended, current().phase)
        assertNull(NhCallSession.end())
    }

    @Test
    fun videoNeedsBothSides() {
        receive("alice", NhCallSignal.Kind.Offer, video = true)
        val accepted = NhCallSession.accept(withVideo = false)!!
        assertFalse(accepted.video)
        assertFalse(accepted.videoEnabled)
        NhCallSession.end()

        NhCallSession.beginOutgoing("bob", "0123456789abcdef", video = true)
        receive("bob", NhCallSignal.Kind.Answer, "0123456789abcdef", video = false)
        assertFalse(current().video)
        assertFalse(current().videoEnabled)
    }

    @Test
    fun aCameraTurnedOffWhileItRingsStaysOff() {
        NhCallSession.beginOutgoing("bob", ID, video = true)
        assertFalse(NhCallSession.toggleVideo())
        receive("bob", NhCallSignal.Kind.Answer, video = true)
        assertTrue(current().video)
        assertFalse(current().videoEnabled)
    }

    @Test
    fun aSecondCallCannotReplaceTheFirst() {
        assertTrue(NhCallSession.beginOutgoing("alice", ID, video = false))
        assertFalse(NhCallSession.beginOutgoing("bob", "0123456789abcdef", video = false))
        assertEquals(NhCallSession.Transition.Ignored, receive("bob", NhCallSignal.Kind.Offer, "0123456789abcdef"))
        assertEquals("alice", current().peerLabel)
    }

    @Test
    fun liveMediaReachesOnlyTheCallItBelongsTo() {
        NhCallSession.beginOutgoing("bob", ID, video = false)
        val media = NhCallSession.LiveMedia(linked = true, sasCode = "123456", audioRxFrames = 8)
        NhCallSession.updateLiveMedia("0123456789abcdef", media)
        assertFalse(current().mediaLinked)
        NhCallSession.updateLiveMedia(ID, media)
        assertTrue(current().mediaLinked)
        assertEquals("123456", current().sasCode)

        NhCallSession.end()
        assertFalse(current().mediaLinked)
    }

    @Test
    fun framesFromAnotherPeerChangeNothing() {
        NhCallSession.beginOutgoing("alice", ID, video = true)
        val kinds = NhCallSignal.Kind.entries
        kinds.forEach { assertEquals(NhCallSession.Transition.Ignored, receive("mallory", it)) }
        assertEquals(NhCallSession.Phase.Outgoing, current().phase)
        assertFalse(current().peerRinging)
        assertFalse(NhCallSession.ownsCandidate("mallory", ID))
        assertTrue(NhCallSession.ownsCandidate("alice", ID))
        assertFalse(NhCallSession.isTerminated("alice", ID))

        assertEquals(NhCallSession.Transition.RemoteRinging, receive("alice", NhCallSignal.Kind.Ringing))
        assertEquals(NhCallSession.Transition.Answered, receive("alice", NhCallSignal.Kind.Answer))
        assertEquals(NhCallSession.Transition.EndedByPeer, receive("alice", NhCallSignal.Kind.Hangup))
        assertTrue(NhCallSession.isTerminated("alice", ID))
    }

    @Test
    fun aHangupBeforeItsOfferKeepsTheCallFromRinging() {
        listOf(NhCallSignal.Kind.Hangup, NhCallSignal.Kind.Reject).forEachIndexed { index, kind ->
            val callId = "00aa11bb22cc33d$index"
            assertEquals(NhCallSession.Transition.Ignored, receive("alice", kind, callId))
            assertEquals(NhCallSession.Transition.Ignored, receive("alice", NhCallSignal.Kind.Offer, callId))
            assertNull(NhCallSession.snapshot.value)
        }
    }

    @Test
    fun anotherPeerCannotCancelOrForgetACallThatHasNotRungYet() {
        val cancelled = "8796a5b4c3d2e1f0"
        receive("alice", NhCallSignal.Kind.Hangup, cancelled)

        // Mallory names Alice's call, then floods the memory of ended calls.
        receive("mallory", NhCallSignal.Kind.Hangup)
        repeat(NhCallSession.MAX_TERMINATED_CALLS_PER_PEER * 5) {
            receive("mallory", NhCallSignal.Kind.Hangup, "%016x".format(it))
        }
        assertFalse(NhCallSession.isTerminated("mallory", ID))

        assertTrue(NhCallSession.isTerminated("alice", cancelled))
        assertEquals(NhCallSession.Transition.IncomingOffer, receive("alice", NhCallSignal.Kind.Offer))
    }

    private fun current() = NhCallSession.snapshot.value!!

    private fun receive(
        peer: String,
        kind: NhCallSignal.Kind,
        callId: String = ID,
        video: Boolean = false,
    ) = NhCallSession.applyIncoming(peer, NhCallSignal.Frame(kind, callId, 1_700_000_000L, video))
}

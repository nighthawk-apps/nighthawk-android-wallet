package com.nighthawkapps.lib.android.sdk.chat.call

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NhCallSignalTest {
    @Before
    fun setUp() {
        NhCallSession.resetForTesting()
    }

    @Test
    fun goldenOfferMatchesRustVector() {
        val frame =
            NhCallSignal.Frame(
                kind = NhCallSignal.Kind.Offer,
                callId = "aabbccddeeff0011",
                unixS = 1_700_000_000L,
                video = true,
                iceUfrag = "Ab12cd34",
                dtlsFpHex = "ab".repeat(32),
            )
        val wire = NhCallSignal.encode(frame)
        assertEquals(
            "NHCALL1:O|aabbccddeeff0011|1700000000|1|Ab12cd34|" +
                "abababababababababababababababababababababababababababababababab",
            wire,
        )
        assertTrue(wire!!.length < 512)
        assertEquals(frame, NhCallSignal.decode(wire, 1_700_000_010L))
        assertNull(NhCallSignal.decode(wire, 1_700_000_100L))
        // Future clock skew beyond +10s is rejected.
        assertNull(NhCallSignal.decode(wire, 1_699_999_980L))
    }

    @Test
    fun goldenIceCandidateMatchesRustVector() {
        val cand =
            NhCallSignal.IceCandidate(
                callId = "aabbccddeeff0011",
                unixS = 1_700_000_000L,
                candidateType = NhCallSignal.IceCandidateType.Relay,
                transport = NhCallSignal.IceTransport.Udp,
                address = "203.0.113.10",
                port = 3478,
                iceUfrag = "Ab12cd34",
                icePwd = "PwdToken1234567890abcd",
            )
        val wire = NhCallSignal.encodeCandidate(cand)
        assertEquals(
            "NHCALL1:C|aabbccddeeff0011|1700000000|r|u|203.0.113.10|3478|Ab12cd34|PwdToken1234567890abcd",
            wire,
        )
        assertTrue(wire!!.length < 512)
        assertTrue(NhCallSignal.isCallFrame(wire))
        assertEquals(cand, NhCallSignal.decodeCandidate(wire, 1_700_000_010L))
        assertNull(NhCallSignal.decodeCandidate(wire, 1_700_000_200L))
    }

    @Test
    fun sasIsSymmetricAndRejectsZeroPlaceholder() {
        val fpA = "ab".repeat(32)
        val fpB = "cd".repeat(32)
        val ab = NhCallSignal.deriveSas("aabbccddeeff0011", fpA, fpB)
        val ba = NhCallSignal.deriveSas("aabbccddeeff0011", fpB, fpA)
        assertNotNull(ab)
        assertEquals(ab, ba)
        assertEquals(7, ab!!.length)
        assertNull(NhCallSignal.deriveSas("aabbccddeeff0011", "00".repeat(32), fpB))
    }

    @Test
    fun iceConfigDoesNotCountTlsOrTcpOnlyTurnAsRelay() {
        val tlsOnly =
            NhCallIceConfig(
                iceServers =
                    listOf(
                        "turns:turn.nighthawkapps.com:443?transport=tcp",
                        "turn:turn.nighthawkapps.com:3478?transport=tcp",
                    ),
            )
        assertFalse(tlsOnly.hasTurnServer)
        assertEquals(NhCallIceConfig.RELAY_MISSING, tlsOnly.policySummary())

        val udp = tlsOnly.copy(iceServers = tlsOnly.iceServers + "turn:turn.nighthawkapps.com:3478")
        assertTrue(udp.hasTurnServer)
        assertEquals(NhCallIceConfig.RELAYED, udp.policySummary())
    }

    @Test
    fun relayOverPrivacyNetworkCountsOnlyStreamTurnAndForcesRelayOnly() {
        val viaNym =
            NhCallIceConfig(
                icePolicy = NhCallIceConfig.IcePolicy.AllowDirectWithWarning,
                iceServers = listOf("turn:turn.nighthawkapps.com:3478"),
                relaySocksPort = 1080,
            )
        assertTrue(viaNym.requiresTurnRelay)
        assertFalse(viaNym.hasTurnServer)

        val withTls = viaNym.copy(iceServers = viaNym.iceServers + "turns:turn.nighthawkapps.com:443?transport=tcp")
        assertTrue(withTls.hasTurnServer)
        assertEquals(NhCallIceConfig.RELAYED, withTls.policySummary())
    }

    @Test
    fun iceConfigPrefersTurnAndBlocksGoogleStunAndDirectWhenDisabled() {
        val mixed =
            NhCallIceConfig(
                icePolicy = NhCallIceConfig.IcePolicy.AllowDirectWithWarning,
                iceServers =
                    listOf(
                        "stun:stun.l.google.com:19302",
                        "stun:stun.nighthawkapps.com:3478",
                        "turn:turn.nighthawkapps.com:3478?transport=udp",
                        "turns:turn.nighthawkapps.com:443?transport=tcp",
                    ),
                disableDirectConnection = false,
            )
        assertTrue(mixed.prefersTurnRelay)
        assertEquals(
            listOf(
                "turns:turn.nighthawkapps.com:443?transport=tcp",
                "turn:turn.nighthawkapps.com:3478?transport=udp",
                "stun:stun.nighthawkapps.com:3478",
            ),
            mixed.preferredIceServers(),
        )

        val strict = mixed.copy(disableDirectConnection = true)
        assertTrue(strict.requiresTurnRelay)
        assertFalse(strict.allowsCandidate(NhCallSignal.IceCandidateType.Host))
        assertTrue(strict.allowsCandidate(NhCallSignal.IceCandidateType.Relay))
        assertEquals(
            listOf(
                "turns:turn.nighthawkapps.com:443?transport=tcp",
                "turn:turn.nighthawkapps.com:3478?transport=udp",
            ),
            strict.preferredIceServers(),
        )
    }

    @Test
    fun callSessionLifecycleReplayGuardAndCandidateFiltering() {
        val relayOnly =
            NhCallIceConfig(
                icePolicy = NhCallIceConfig.IcePolicy.TurnRelayOnly,
                iceServers = listOf("turns:turn.nighthawkapps.com:443?transport=tcp"),
            )
        val callId = "aabbccddeeff0011"
        val offer =
            NhCallSignal.Frame(
                kind = NhCallSignal.Kind.Offer,
                callId = callId,
                unixS = 1_700_000_000L,
                video = true,
                iceUfrag = "Peer1234",
                dtlsFpHex = "ab".repeat(32),
            )
        // Outgoing echo of offer is ignored.
        assertEquals(
            NhCallSession.Transition.Ignored,
            NhCallSession.applyIncoming("alice", offer, isOutgoing = true, iceConfig = relayOnly),
        )
        // Incoming offer moves to Incoming.
        assertEquals(
            NhCallSession.Transition.IncomingOffer,
            NhCallSession.applyIncoming("alice", offer, isOutgoing = false, iceConfig = relayOnly),
        )
        assertEquals(NhCallSession.Phase.Incoming, NhCallSession.snapshot.value?.phase)

        // Host candidate blocked under TurnRelayOnly; relay candidate accepted.
        val hostCand =
            NhCallSignal.IceCandidate(
                callId = callId,
                unixS = 1_700_000_002L,
                candidateType = NhCallSignal.IceCandidateType.Host,
                transport = NhCallSignal.IceTransport.Udp,
                address = "192.168.1.5",
                port = 50000,
            )
        assertFalse(NhCallSession.applyCandidate("alice", hostCand, isOutgoing = false, iceConfig = relayOnly))
        val relayCand =
            hostCand.copy(
                candidateType = NhCallSignal.IceCandidateType.Relay,
                address = "203.0.113.10",
                port = 3478,
            )
        assertTrue(NhCallSession.applyCandidate("alice", relayCand, isOutgoing = false, iceConfig = relayOnly))
        assertEquals(
            1,
            NhCallSession.snapshot.value
                ?.remoteCandidates
                ?.size
        )

        // Accept audio-only and compute SAS.
        NhCallSession.accept(withVideo = false, localDtlsFpHex = "cd".repeat(32))
        val active = NhCallSession.snapshot.value!!
        assertEquals(NhCallSession.Phase.Active, active.phase)
        assertFalse(active.videoEnabled)
        assertNotNull(active.sasCode)

        // Toggle mute & video.
        NhCallSession.toggleMute()
        assertTrue(NhCallSession.snapshot.value!!.muted)
        NhCallSession.toggleVideo()
        assertTrue(NhCallSession.snapshot.value!!.videoEnabled)

        // End call -> EventGraph replay of the same Offer MUST be ignored!
        NhCallSession.end()
        assertEquals(NhCallSession.Phase.Ended, NhCallSession.snapshot.value?.phase)
        assertTrue(NhCallSession.isTerminated("alice", callId))
        assertEquals(
            NhCallSession.Transition.Ignored,
            NhCallSession.applyIncoming("alice", offer, isOutgoing = false, iceConfig = relayOnly),
        )
        assertEquals(NhCallSession.Phase.Ended, NhCallSession.snapshot.value?.phase)
    }

    @Test
    fun updateLiveMediaTransitionsMediaLinkedAndSas() {
        val callId = "0123456789abcdef"
        NhCallSession.beginOutgoing(
            peerLabel = "bob",
            callId = callId,
            video = true,
            localDtlsFpHex = "00".repeat(32),
        )
        val answer =
            NhCallSignal.Frame(
                kind = NhCallSignal.Kind.Answer,
                callId = callId,
                unixS = 1_700_000_005L,
                video = true,
                iceUfrag = "Bob12345",
                dtlsFpHex = "cd".repeat(32),
            )
        assertEquals(
            NhCallSession.Transition.Answered,
            NhCallSession.applyIncoming("bob", answer, isOutgoing = false),
        )
        assertFalse(NhCallSession.snapshot.value!!.mediaLinked)
        assertNull(NhCallSession.snapshot.value!!.sasCode)

        NhCallSession.updateLiveMedia(
            callId = callId,
            mediaLinked = true,
            localDtlsFpHex = "ab".repeat(32),
            audioTxFrames = 10,
            audioRxFrames = 8,
            videoTxFrames = 3,
            videoRxFrames = 2,
        )
        val linked = NhCallSession.snapshot.value!!
        assertTrue(linked.mediaLinked)
        assertEquals(NhCallSignal.deriveSas(callId, "ab".repeat(32), "cd".repeat(32)), linked.sasCode)
        assertEquals(10L, linked.audioTxFrames)
        assertEquals(8L, linked.audioRxFrames)
    }

    @Test
    fun mismatchedPeerFramesAreIgnoredWithoutTerminatingOrPollutingTerminatedIds() {
        val callId = "aabbccddeeff1122"
        NhCallSession.beginOutgoing(
            peerLabel = "alice",
            callId = callId,
            video = true,
            localDtlsFpHex = "ab".repeat(32),
        )
        val ringing = callFrame(NhCallSignal.Kind.Ringing, callId, 1_700_000_001L)
        val answer =
            callFrame(
                kind = NhCallSignal.Kind.Answer,
                callId = callId,
                unixS = 1_700_000_002L,
                iceUfrag = "Mal12345",
                dtlsFpHex = "cd".repeat(32),
            )
        val hangup = callFrame(NhCallSignal.Kind.Hangup, callId, 1_700_000_003L)
        val reject = callFrame(NhCallSignal.Kind.Reject, callId, 1_700_000_004L)
        val unrelatedHangup = hangup.copy(callId = "deadbeefcafebabe")

        listOf(ringing, answer, hangup, reject, unrelatedHangup).forEach { frame ->
            assertEquals(
                NhCallSession.Transition.Ignored,
                NhCallSession.applyIncoming("mallory", frame, isOutgoing = false),
            )
        }

        val current = NhCallSession.snapshot.value!!
        assertEquals(NhCallSession.Phase.Outgoing, current.phase)
        assertFalse(current.peerRinging)
        // Mallory's frames count against Mallory only.
        assertFalse(NhCallSession.isTerminated("alice", callId))
        assertFalse(NhCallSession.isTerminated("alice", "deadbeefcafebabe"))

        // Matching peer frames still drive transitions and mark callId terminated on Hangup.
        assertEquals(
            NhCallSession.Transition.RemoteRinging,
            NhCallSession.applyIncoming("alice", ringing, isOutgoing = false),
        )
        assertEquals(
            NhCallSession.Transition.Answered,
            NhCallSession.applyIncoming("alice", answer, isOutgoing = false),
        )
        assertEquals(
            NhCallSession.Transition.EndedByPeer,
            NhCallSession.applyIncoming("alice", hangup, isOutgoing = false),
        )
        assertTrue(NhCallSession.isTerminated("alice", callId))
    }

    @Test
    fun hangupOrRejectBeforeItsOfferKeepsTheCallFromRinging() {
        listOf(NhCallSignal.Kind.Hangup, NhCallSignal.Kind.Reject).forEachIndexed { index, kind ->
            val callId = "00aa11bb22cc33d$index"
            val offer = callFrame(NhCallSignal.Kind.Offer, callId, 1_700_000_000L)

            assertEquals(
                NhCallSession.Transition.Ignored,
                NhCallSession.applyIncoming("alice", callFrame(kind, callId, 1_700_000_001L), isOutgoing = false),
            )
            assertEquals(
                NhCallSession.Transition.Ignored,
                NhCallSession.applyIncoming("alice", offer, isOutgoing = false),
            )
            assertNull(NhCallSession.snapshot.value)
        }
    }

    @Test
    fun anotherPeerCannotCancelOrForgetACallThatHasNotRungYet() {
        val callId = "0f1e2d3c4b5a6978"
        val cancelled = "8796a5b4c3d2e1f0"
        val hangup = callFrame(NhCallSignal.Kind.Hangup, callId, 1_700_000_001L)
        NhCallSession.applyIncoming("alice", hangup.copy(callId = cancelled), isOutgoing = false)

        // Mallory names Alice's call, then floods the memory of ended calls.
        NhCallSession.applyIncoming("mallory", hangup, isOutgoing = false)
        repeat(NhCallSession.MAX_TERMINATED_CALLS_PER_PEER * 5) { i ->
            NhCallSession.applyIncoming("mallory", hangup.copy(callId = "%016x".format(i)), isOutgoing = false)
        }
        assertFalse(NhCallSession.isTerminated("mallory", callId))

        assertTrue(NhCallSession.isTerminated("alice", cancelled))
        assertEquals(
            NhCallSession.Transition.IncomingOffer,
            NhCallSession.applyIncoming(
                "alice",
                callFrame(NhCallSignal.Kind.Offer, callId, 1_700_000_002L),
                isOutgoing = false,
            ),
        )
    }

    @Test
    fun remoteCandidatesAreCappedAtMaxRemoteCandidates() {
        val relayOnly =
            NhCallIceConfig(
                icePolicy = NhCallIceConfig.IcePolicy.TurnRelayOnly,
                iceServers = listOf("turns:turn.nighthawkapps.com:443?transport=tcp"),
            )
        val callId = "1122334455667788"
        val offer =
            callFrame(
                kind = NhCallSignal.Kind.Offer,
                callId = callId,
                unixS = 1_700_000_000L,
                video = false,
                iceUfrag = "Peer1234",
                dtlsFpHex = "ab".repeat(32),
            )
        assertEquals(
            NhCallSession.Transition.IncomingOffer,
            NhCallSession.applyIncoming("alice", offer, isOutgoing = false, iceConfig = relayOnly),
        )

        val total = NhCallSession.MAX_REMOTE_CANDIDATES + 20
        val acceptedCount =
            (0 until total).count { i ->
                NhCallSession.applyCandidate(
                    "alice",
                    relayCandidate(callId, i),
                    isOutgoing = false,
                    iceConfig = relayOnly,
                )
            }

        assertEquals(NhCallSession.MAX_REMOTE_CANDIDATES, acceptedCount)
        assertEquals(
            NhCallSession.MAX_REMOTE_CANDIDATES,
            NhCallSession.snapshot.value!!
                .remoteCandidates
                .size,
        )
        // Unseen candidate past the cap is rejected by acceptsRemoteCandidate too; accepted duplicate still allowed.
        val unseen = relayCandidate(callId, 999).copy(address = "198.51.100.99", port = 55_555)
        assertFalse(NhCallSession.acceptsRemoteCandidate("alice", unseen, isOutgoing = false, iceConfig = relayOnly))
        val firstAccepted =
            NhCallSession.snapshot.value!!
                .remoteCandidates
                .first()
        assertTrue(
            NhCallSession.acceptsRemoteCandidate("alice", firstAccepted, isOutgoing = false, iceConfig = relayOnly),
        )
    }

    private fun callFrame(
        kind: NhCallSignal.Kind,
        callId: String,
        unixS: Long,
        video: Boolean = true,
        iceUfrag: String = "",
        dtlsFpHex: String = "",
    ) = NhCallSignal.Frame(
        kind = kind,
        callId = callId,
        unixS = unixS,
        video = video,
        iceUfrag = iceUfrag,
        dtlsFpHex = dtlsFpHex,
    )

    private fun relayCandidate(
        callId: String,
        index: Int,
    ) = NhCallSignal.IceCandidate(
        callId = callId,
        unixS = 1_700_000_002L,
        candidateType = NhCallSignal.IceCandidateType.Relay,
        transport = NhCallSignal.IceTransport.Udp,
        address = "203.0.113.${(index % 200) + 1}",
        port = 40_000 + index,
    )
}

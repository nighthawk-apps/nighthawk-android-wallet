package com.nighthawkapps.lib.android.sdk.chat.call

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingCallSignalQueueTest {
    @After
    fun tearDown() {
        NhCallSession.resetForTesting()
    }

    @Test
    fun enqueueDedupsAndEvictsOldestNonTerminal() {
        val queue = PendingCallSignalQueue(maxSize = 2)
        val nowS = 1_700_000_000L
        val hangup =
            NhCallSignal.encode(
                NhCallSignal.Frame(NhCallSignal.Kind.Hangup, "0011223344556677", nowS, false),
            )!!
        val cand1 =
            NhCallSignal.encodeCandidate(
                NhCallSignal.IceCandidate(
                    callId = "0011223344556677",
                    unixS = nowS,
                    candidateType = NhCallSignal.IceCandidateType.Relay,
                    transport = NhCallSignal.IceTransport.Udp,
                    address = "203.0.113.10",
                    port = 3478,
                    iceUfrag = "ufrag1",
                    icePwd = "abcdefghijklmnop",
                ),
            )!!
        val cand2 =
            NhCallSignal.encodeCandidate(
                NhCallSignal.IceCandidate(
                    callId = "0011223344556677",
                    unixS = nowS,
                    candidateType = NhCallSignal.IceCandidateType.Relay,
                    transport = NhCallSignal.IceTransport.Udp,
                    address = "203.0.113.11",
                    port = 3478,
                    iceUfrag = "ufrag1",
                    icePwd = "abcdefghijklmnop",
                ),
            )!!

        queue.enqueue("alice", hangup)
        queue.enqueue("alice", cand1)
        // Duplicate is ignored
        queue.enqueue("alice", cand1)
        assertEquals(2, queue.size())

        // Adding cand2 evicts cand1 (oldest non-terminal), keeping hangup
        queue.enqueue("alice", cand2)
        assertEquals(2, queue.size())

        val drained = queue.drainFresh(activeCallId = "0011223344556677", nowUnixS = nowS + 5)
        assertEquals(listOf(hangup, cand2), drained.map { it.wire })
        assertTrue(queue.isEmpty())
    }

    @Test
    fun drainFreshDropsExpiredAndStaleNonTerminalWhilePreservingTerminal() {
        val queue = PendingCallSignalQueue()
        val nowS = 1_700_000_000L
        val expiredAnswer =
            NhCallSignal.encode(
                NhCallSignal.Frame(
                    kind = NhCallSignal.Kind.Answer,
                    callId = "aaaaaaaaaaaaaaaa",
                    unixS = nowS - 60,
                    video = false,
                    iceUfrag = "ufrag1",
                    dtlsFpHex = "ab".repeat(32),
                ),
            )!!
        val staleCand =
            NhCallSignal.encodeCandidate(
                NhCallSignal.IceCandidate(
                    callId = "bbbbbbbbbbbbbbbb",
                    unixS = nowS,
                    candidateType = NhCallSignal.IceCandidateType.Relay,
                    transport = NhCallSignal.IceTransport.Udp,
                    address = "203.0.113.10",
                    port = 3478,
                    iceUfrag = "ufrag1",
                    icePwd = "abcdefghijklmnop",
                ),
            )!!
        val staleHangup =
            NhCallSignal.encode(
                NhCallSignal.Frame(NhCallSignal.Kind.Hangup, "bbbbbbbbbbbbbbbb", nowS, false),
            )!!
        val activeCand =
            NhCallSignal.encodeCandidate(
                NhCallSignal.IceCandidate(
                    callId = "cccccccccccccccc",
                    unixS = nowS,
                    candidateType = NhCallSignal.IceCandidateType.Relay,
                    transport = NhCallSignal.IceTransport.Udp,
                    address = "203.0.113.20",
                    port = 3478,
                    iceUfrag = "ufrag2",
                    icePwd = "bcdefghijklmnopq",
                ),
            )!!

        queue.enqueue("alice", expiredAnswer)
        queue.enqueue("alice", staleCand)
        queue.enqueue("alice", staleHangup)
        queue.enqueue("alice", activeCand)

        val drained = queue.drainFresh(activeCallId = "cccccccccccccccc", nowUnixS = nowS + 5)
        assertEquals(listOf(staleHangup, activeCand), drained.map { it.wire })

        queue.requeueFront(listOf(drained.last()))
        assertEquals(1, queue.size())
        val redrained = queue.drainFresh(activeCallId = "cccccccccccccccc", nowUnixS = nowS + 6)
        assertEquals(listOf(activeCand), redrained.map { it.wire })
    }

    @Test
    fun acceptsRemoteCandidateAllowsRegatheredDuplicateWithoutDuplicatingUiList() {
        val cfg = NhCallIceConfig(disableDirectConnection = true)
        NhCallSession.beginOutgoing(
            peerLabel = "alice",
            callId = "0011223344556677",
            video = false,
            localDtlsFpHex = "aa".repeat(32),
            iceConfig = cfg,
        )
        val cand =
            NhCallSignal.IceCandidate(
                callId = "0011223344556677",
                unixS = 1_700_000_000L,
                candidateType = NhCallSignal.IceCandidateType.Relay,
                transport = NhCallSignal.IceTransport.Udp,
                address = "203.0.113.10",
                port = 3478,
                iceUfrag = "ufrag1",
                icePwd = "abcdefghijklmnop",
            )
        assertTrue(NhCallSession.applyCandidate("alice", cand, isOutgoing = false, iceConfig = cfg))
        // Second identical candidate is deduplicated in snapshot list...
        assertFalse(NhCallSession.applyCandidate("alice", cand, isOutgoing = false, iceConfig = cfg))
        // ...but still accepted for forwarding to CallEngine to refresh ICE/TURN.
        assertTrue(NhCallSession.acceptsRemoteCandidate("alice", cand, isOutgoing = false, iceConfig = cfg))
        assertEquals(
            1,
            NhCallSession.snapshot.value
                ?.remoteCandidates
                ?.size
        )
    }
}

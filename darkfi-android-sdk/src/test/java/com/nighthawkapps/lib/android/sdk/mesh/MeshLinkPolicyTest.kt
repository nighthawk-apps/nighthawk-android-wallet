package com.nighthawkapps.lib.android.sdk.mesh

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MeshLinkPolicyTest {
    private fun frame(
        type: Int,
        vararg payload: Int,
    ) = MeshWirePacket(type, 0, 0, 0L, ByteArray(8), ByteArray(8), payload.map { it.toByte() }.toByteArray())

    private val start =
        frame(MeshWireCodec.NH_NOISE_HS, 2, 0x11, *IntArray(32) { 0xaa })
    private val sealed = frame(MeshWireCodec.NH_NOISE_ENC, 0)

    @Test
    fun failedDialsWaitLongerEachTime() {
        val backoff = MeshDialBackoff()
        assertTrue(backoff.allows("a", 0L))
        backoff.failed("a", 0L)
        assertFalse(backoff.allows("a", 4_999L))
        assertTrue(backoff.allows("a", 5_000L))
        backoff.failed("a", 5_000L)
        assertFalse(backoff.allows("a", 14_999L))
        assertTrue(backoff.allows("a", 15_000L))
        backoff.failed("a", 15_000L)
        backoff.succeeded("a")
        assertTrue(backoff.allows("a", 15_000L))
    }

    @Test
    fun aNeighborThatKeepsAskingHasLostItsSession() {
        val watch = MeshSessionWatch()
        assertFalse(watch.lostByPeer("att1", "a", start, 0L))
        // A repeat within the handshake timeout belongs to the same attempt.
        assertFalse(watch.lostByPeer("att1", "a", start, 3_000L))
        assertTrue(watch.lostByPeer("att1", "a", start, 10_000L))
        // An unrelated ATT link cannot trigger teardown for att1's peer.
        assertFalse(watch.lostByPeer("att2", "a", start, 11_000L))
        // A sealed frame proves that the neighbor has a session and blocks hijacks for 8s.
        assertFalse(watch.lostByPeer("att1", "a", sealed, 11_000L))
        assertTrue(watch.recentlyActive("att1", "a", 15_000L))
        assertFalse(watch.lostByPeer("att1", "a", start, 15_000L))
        assertFalse(watch.lostByPeer("att1", "a", start, 30_000L))
        // Short/malformed HS1 payloads are ignored.
        val shortHs = frame(MeshWireCodec.NH_NOISE_HS, 2, 0x11)
        assertFalse(watch.lostByPeer("att1", "a", shortHs, 50_000L))
    }

    /** A phone on another link keeps asking in the name of a neighbor whose own link is in use. */
    @Test
    fun askingInAnotherNameDoesNotEndASessionInUse() {
        val watch = MeshSessionWatch()
        for (second in 0L..60L step 5L) {
            assertFalse(watch.lostByPeer("real", "a", sealed, second * 1_000))
            assertFalse(watch.lostByPeer("spoof", "a", start, second * 1_000 + 1))
        }
    }

    @Test
    fun theSecondHandshakeMessageIsNotAnotherAttempt() {
        val watch = MeshSessionWatch()
        val reply = frame(MeshWireCodec.NH_NOISE_HS, 2, 0x12)
        assertFalse(watch.lostByPeer("att1", "a", reply, 0L))
        assertFalse(watch.lostByPeer("att1", "a", reply, 60_000L))
    }

    @Test
    fun advertisingIsNotRetriedWhenItCannotWork() {
        assertFalse(MeshScanRecovery.shouldRetryAdvertising(1))
        assertFalse(MeshScanRecovery.shouldRetryAdvertising(5))
        assertTrue(MeshScanRecovery.shouldRetryAdvertising(2))
        assertTrue(MeshScanRecovery.shouldRetryAdvertising(4))
    }

    /** Collects backoffs, so that only [MeshChunkWriteQueue.resume] moves the queue. */
    private class Stack {
        val sent = mutableListOf<Int>()
        val backoffs = mutableListOf<() -> Unit>()
        var free = true
        val queue = MeshChunkWriteQueue { _, task -> backoffs += task }

        fun send(
            tag: Int,
            chunks: Int = 1,
            urgent: Boolean = false,
            stream: Int? = null,
        ) = queue.enqueue(
            "a",
            List(chunks) { byteArrayOf(tag.toByte()) },
            write = {
                if (free) {
                    free = false
                    sent += it[0].toInt()
                    ChunkWrite.OK
                } else {
                    ChunkWrite.BUSY
                }
            },
            streamId = stream?.let { byteArrayOf(it.toByte()) },
            urgent = urgent,
        ) { error("no give-up") }

        fun done() {
            free = true
            queue.resume("a")
        }
    }

    @Test
    fun aHandshakePassesTheSyncReplyButNotAHalfSentFrame() {
        val stack = Stack()
        stack.send(1, chunks = 2)
        stack.send(2)
        stack.send(3)
        stack.send(8, urgent = true)
        stack.send(9, urgent = true)
        repeat(6) { stack.done() }
        assertEquals(listOf(1, 1, 8, 9, 2, 3), stack.sent)
    }

    @Test
    fun aFullQueueNeverDropsTheHandshake() {
        val stack = Stack()
        stack.send(1)
        stack.send(2, chunks = 2)
        stack.send(8, urgent = true)
        repeat(MeshChunkWriteQueue.MAX_QUEUED_FRAMES + 10) { stack.send(3, stream = 5) }
        repeat(MeshChunkWriteQueue.MAX_QUEUED_FRAMES + 20) { stack.done() }
        assertTrue(8 in stack.sent)
    }

    @Test
    fun aBackoffThatWasCutShortDoesNotWriteAgain() {
        val stack = Stack()
        stack.send(1, chunks = 3)
        val first = stack.backoffs.single()
        stack.done()
        assertEquals(listOf(1, 1), stack.sent)
        val scheduled = stack.backoffs.size
        first()
        assertEquals(scheduled, stack.backoffs.size)
    }
}

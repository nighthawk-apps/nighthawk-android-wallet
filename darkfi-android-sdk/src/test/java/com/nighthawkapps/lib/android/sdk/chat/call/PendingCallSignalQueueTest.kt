package com.nighthawkapps.lib.android.sdk.chat.call

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val NOW = 1_700_000_000L

class PendingCallSignalQueueTest {
    @Test
    fun enqueueDedupsAndEvictsOldestNonTerminal() {
        val queue = PendingCallSignalQueue(maxSize = 2)
        val hangup = CallFrames.plain("H")
        val first = CallFrames.candidate(port = 1)
        val second = CallFrames.candidate(port = 2)

        queue.enqueue("alice", hangup)
        queue.enqueue("alice", first)
        queue.enqueue("alice", first)
        assertEquals(2, queue.size())

        // The hangup stays; the older candidate makes room.
        queue.enqueue("alice", second)
        val drained = queue.drainFresh(activeCallId = "aabbccddeeff0011", nowUnixS = NOW + 5)
        assertEquals(listOf(hangup, second), drained.map { it.wire })
        assertTrue(queue.isEmpty())
    }

    @Test
    fun drainFreshDropsExpiredAndStaleNonTerminalWhilePreservingTerminal() {
        val queue = PendingCallSignalQueue()
        val staleHangup = CallFrames.plain("H", id = "bbbbbbbbbbbbbbbb")
        val active = CallFrames.candidate(id = "cccccccccccccccc")

        queue.enqueue("alice", CallFrames.answer(id = "cccccccccccccccc", at = NOW - 60))
        queue.enqueue("alice", CallFrames.candidate(id = "bbbbbbbbbbbbbbbb"))
        queue.enqueue("alice", staleHangup)
        queue.enqueue("alice", active)

        val drained = queue.drainFresh(activeCallId = "cccccccccccccccc", nowUnixS = NOW + 5)
        assertEquals(listOf(staleHangup, active), drained.map { it.wire })

        queue.requeueFront(listOf(drained.last()))
        val again = queue.drainFresh(activeCallId = "cccccccccccccccc", nowUnixS = NOW + 6)
        assertEquals(listOf(active), again.map { it.wire })
    }
}

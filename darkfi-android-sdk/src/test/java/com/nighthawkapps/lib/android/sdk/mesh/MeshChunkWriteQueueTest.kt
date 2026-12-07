package com.nighthawkapps.lib.android.sdk.mesh

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MeshChunkWriteQueueTest {
    /** Manual clock: tasks run only when the test advances them. */
    private class FakeScheduler {
        val delays = mutableListOf<Long>()
        private val tasks = ArrayDeque<() -> Unit>()

        fun schedule(
            delayMs: Long,
            task: () -> Unit,
        ) {
            delays += delayMs
            tasks.addLast(task)
        }

        fun runNext(): Boolean {
            val t = tasks.removeFirstOrNull() ?: return false
            t()
            return true
        }

        fun runAll() {
            while (runNext()) Unit
        }
    }

    private fun chunks(vararg tags: Int) = tags.map { byteArrayOf(it.toByte()) }

    private fun tags(written: List<ByteArray>) = written.map { it[0].toInt() and 0xFF }

    @Test
    fun backoffGrowsFrom15To250() {
        val got = (1..8).map { MeshChunkWriteQueue.backoffMs(it) }
        assertEquals(listOf(15L, 30L, 60L, 120L, 240L, 250L, 250L, 250L), got)
    }

    @Test
    fun acceptedChunksGoOutInlineWithoutScheduling() {
        val sched = FakeScheduler()
        val q = MeshChunkWriteQueue(sched::schedule)
        val written = mutableListOf<ByteArray>()
        q.enqueue("a", chunks(1, 2, 3), {
            written += it
            ChunkWrite.OK
        }) { error("no give-up") }
        assertEquals(listOf(1, 2, 3), tags(written))
        assertTrue(sched.delays.isEmpty())
        assertEquals(0, q.pending("a"))
    }

    @Test
    fun busyChunkIsRetriedInPlaceAndOrderIsKept() {
        val sched = FakeScheduler()
        val q = MeshChunkWriteQueue(sched::schedule)
        val written = mutableListOf<ByteArray>()
        var rejectsLeft = 3
        val write: (ByteArray) -> ChunkWrite = { chunk ->
            if (chunk[0].toInt() == 2 && rejectsLeft > 0) {
                rejectsLeft--
                ChunkWrite.BUSY
            } else {
                written += chunk
                ChunkWrite.OK
            }
        }
        q.enqueue("a", chunks(1, 2, 3), write) { error("no give-up") }
        // Second frame queued while the first waits on backoff must not jump ahead.
        q.enqueue("a", chunks(4, 5), write) { error("no give-up") }
        assertEquals(listOf(1), tags(written))
        assertEquals(2, q.pending("a"))
        sched.runAll()
        assertEquals(listOf(1, 2, 3, 4, 5), tags(written))
        assertEquals(listOf(15L, 30L, 60L), sched.delays)
        assertEquals(0, q.pending("a"))
    }

    @Test
    fun givesUpAfterTwentyTriesAndReportsWhetherAnyChunkWasSent() {
        val sched = FakeScheduler()
        val q = MeshChunkWriteQueue(sched::schedule)
        var attempts = 0
        val outcomes = mutableListOf<Boolean>()
        q.enqueue("a", chunks(1, 2), {
            attempts++
            ChunkWrite.BUSY
        }) { outcomes += it }
        sched.runAll()
        assertEquals(MeshChunkWriteQueue.MAX_ATTEMPTS, attempts)
        assertEquals(MeshChunkWriteQueue.MAX_ATTEMPTS - 1, sched.delays.size)
        assertEquals(listOf(false), outcomes)

        attempts = 0
        q.enqueue("b", chunks(1, 2), { c -> if (c[0].toInt() == 1) ChunkWrite.OK else ChunkWrite.BUSY }) {
            outcomes += it
        }
        sched.runAll()
        assertEquals(listOf(false, true), outcomes)
    }

    @Test
    fun missingTargetFallsBackImmediatelyThenContinuesWithNextFrame() {
        val sched = FakeScheduler()
        val q = MeshChunkWriteQueue(sched::schedule)
        val outcomes = mutableListOf<Boolean>()
        val written = mutableListOf<ByteArray>()
        q.enqueue("a", chunks(1), { ChunkWrite.NO_TARGET }) { outcomes += it }
        q.enqueue("a", chunks(2), {
            written += it
            ChunkWrite.OK
        }) { error("no give-up") }
        assertEquals(listOf(false), outcomes)
        assertEquals(listOf(2), tags(written))
        assertTrue(sched.delays.isEmpty())
    }

    @Test
    fun forgetCancelsPendingBackoffAndLinksAreIndependent() {
        val sched = FakeScheduler()
        val q = MeshChunkWriteQueue(sched::schedule)
        val written = mutableListOf<ByteArray>()
        q.enqueue("a", chunks(1), { ChunkWrite.BUSY }) { error("forgotten link must not give up") }
        q.enqueue("b", chunks(9), {
            written += it
            ChunkWrite.OK
        }) { error("no give-up") }
        assertEquals(listOf(9), tags(written))
        q.forget("a")
        assertEquals(0, q.pending("a"))
        sched.runAll()
        // A fresh queue for the same link starts immediately, not behind the stale backoff.
        q.enqueue("a", chunks(7), {
            written += it
            ChunkWrite.OK
        }) { error("no give-up") }
        assertEquals(listOf(9, 7), tags(written))
    }

    @Test
    fun giveUpThatDropsTheLinkStopsTheQueue() {
        val sched = FakeScheduler()
        val q = MeshChunkWriteQueue(sched::schedule)
        var laterWrites = 0
        q.enqueue("a", chunks(1, 2), { c -> if (c[0].toInt() == 1) ChunkWrite.OK else ChunkWrite.NO_TARGET }) {
            q.forget("a")
        }
        assertEquals(0, q.pending("a"))
        q.enqueue("a", chunks(3), {
            laterWrites++
            ChunkWrite.OK
        }) { error("no give-up") }
        assertEquals(1, laterWrites)
    }

    @Test
    fun stalledLinkQueueIsBoundedAndKeepsTheInFlightHead() {
        val sched = FakeScheduler()
        val q = MeshChunkWriteQueue(sched::schedule)
        var head = true
        val written = mutableListOf<ByteArray>()
        q.enqueue("a", chunks(0, 0), { c ->
            if (head) {
                head = false
                written += c
                ChunkWrite.OK
            } else if (written.size == 1 && sched.delays.isEmpty()) {
                ChunkWrite.BUSY
            } else {
                written += c
                ChunkWrite.OK
            }
        }) { error("no give-up") }
        repeat(MeshChunkWriteQueue.MAX_QUEUED_FRAMES + 5) { i ->
            q.enqueue("a", chunks(i + 1), {
                written += it
                ChunkWrite.OK
            }) { error("no give-up") }
        }
        assertEquals(MeshChunkWriteQueue.MAX_QUEUED_FRAMES, q.pending("a"))
        sched.runAll()
        // Head frame completed; the oldest not-yet-started frames were dropped.
        assertEquals(listOf(0, 0), tags(written.take(2)))
        assertEquals(MeshChunkWriteQueue.MAX_QUEUED_FRAMES - 1, written.size - 2)
        assertEquals(MeshChunkWriteQueue.MAX_QUEUED_FRAMES + 5, tags(written).last())
    }
}

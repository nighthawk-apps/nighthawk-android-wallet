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
        // Tags are one byte, so the newest frame's tag wraps.
        assertEquals((MeshChunkWriteQueue.MAX_QUEUED_FRAMES + 5) and 0xFF, tags(written).last())
    }

    @Test
    fun fragmentTrainEvictionIsAtomic() {
        val sched = FakeScheduler()
        val q = MeshChunkWriteQueue(sched::schedule)
        val streamA = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val streamB = byteArrayOf(9, 9, 9, 9, 9, 9, 9, 9)
        var headBlocked = true
        val written = mutableListOf<Int>()
        q.enqueue(
            "a",
            chunks(10),
            write = {
                if (headBlocked) {
                    headBlocked = false
                    ChunkWrite.BUSY
                } else {
                    written += it[0].toInt()
                    ChunkWrite.OK
                }
            },
            streamId = streamA,
        ) { error("no give-up") }
        // Queue 3 fragments of streamB followed by enough frames to overflow.
        repeat(3) { i ->
            q.enqueue("a", chunks(20 + i), {
                written += it[0].toInt()
                ChunkWrite.OK
            }, streamId = streamB) { error("no give-up") }
        }
        // Plain frames share one tag outside 20..22 so a wrapped byte cannot pass for streamB.
        repeat(MeshChunkWriteQueue.MAX_QUEUED_FRAMES - 3) {
            q.enqueue("a", chunks(100), {
                written += it[0].toInt()
                ChunkWrite.OK
            }) { error("no give-up") }
        }
        // Overflow evicts ALL 3 frames of streamB atomically, keeping streamA head intact.
        sched.runAll()
        assertEquals(10, written.first())
        assertEquals(0, written.count { it in 20..22 })
    }

    @Test
    fun permanentFailureOfOneFragmentDropsTheRestOfItsTrain() {
        val sched = FakeScheduler()
        val streamA = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val q2 = MeshChunkWriteQueue(sched::schedule)
        val sent2 = mutableListOf<Int>()
        var failCount = 0
        var firstTry = true
        // The first fragment waits on backoff, so the second is queued behind it, then the
        // first fails for good.
        q2.enqueue("b", chunks(1), {
            if (firstTry) {
                firstTry = false
                ChunkWrite.BUSY
            } else {
                ChunkWrite.NO_TARGET
            }
        }, streamId = streamA) { failCount++ }
        q2.enqueue("b", chunks(2), {
            sent2 += 2
            ChunkWrite.OK
        }, streamId = streamA) { failCount++ }
        q2.enqueue("b", chunks(3), {
            sent2 += 3
            ChunkWrite.OK
        }) { error("no give-up") }
        assertEquals(3, q2.pending("b"))
        sched.runAll()
        assertEquals(1, failCount)
        // The orphan fragment is dropped; the unrelated frame behind it still goes out.
        assertEquals(listOf(3), sent2)
    }

    @Test
    fun aQueueHeldByOneTrainDropsNewFramesInsteadOfGrowing() {
        val sched = FakeScheduler()
        val q = MeshChunkWriteQueue(sched::schedule)
        val stream = byteArrayOf(1, 1, 1, 1, 1, 1, 1, 1)
        var busy = true
        q.enqueue("a", chunks(1), { if (busy) ChunkWrite.BUSY else ChunkWrite.OK }, streamId = stream) {
            error("no give-up")
        }
        repeat(MeshChunkWriteQueue.MAX_QUEUED_FRAMES + 10) { i ->
            q.enqueue("a", chunks(2 + i), { ChunkWrite.OK }, streamId = stream) { error("no give-up") }
        }
        assertEquals(MeshChunkWriteQueue.MAX_QUEUED_FRAMES, q.pending("a"))
        busy = false
        sched.runAll()
        assertEquals(0, q.pending("a"))
    }
}

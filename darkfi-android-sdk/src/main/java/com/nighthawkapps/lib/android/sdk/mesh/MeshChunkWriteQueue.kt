package com.nighthawkapps.lib.android.sdk.mesh

/** Result of one client-route ATT chunk write. */
internal enum class ChunkWrite {
    /** Accepted by the stack. */
    OK,

    /** Rejected (stack busy or transient error). Retry the same chunk. */
    BUSY,

    /** No client GATT/characteristic for this link right now. */
    NO_TARGET,
}

/**
 * Per-link FIFO of framed ATT chunks for the GATT client route.
 *
 * Android rejects a write without response while the previous one is still
 * queued in the stack. Writing chunks back to back and switching the whole
 * frame to the other route on the first rejection left a partial frame on the
 * peer's length-prefixed stream. Instead, retry the same chunk with bounded
 * backoff, as bitchat does: up to [MAX_ATTEMPTS] tries, delay growing from
 * [INITIAL_BACKOFF_MS] to [MAX_BACKOFF_MS]. Frames on one link stay in order.
 *
 * Not thread-safe: [enqueue], [forget], [clear] and every [schedule]d task must
 * run on the same thread (the BLE radio handler).
 */
internal class MeshChunkWriteQueue(
    private val schedule: (delayMs: Long, task: () -> Unit) -> Unit,
) {
    /**
     * A frame that never completed. [sentAny] is true when part of it already
     * reached the peer, so the link's stream is no longer at a frame boundary.
     */
    fun interface GiveUp {
        fun onGiveUp(sentAny: Boolean)
    }

    private class Pending(
        val chunks: List<ByteArray>,
        val write: (ByteArray) -> ChunkWrite,
        val giveUp: GiveUp,
    ) {
        var next = 0
        var failures = 0
    }

    private class LinkQueue {
        val frames = ArrayDeque<Pending>()
        var waiting = false
    }

    private val links = HashMap<String, LinkQueue>()

    /** Frames still queued for [link], including one waiting on backoff. */
    fun pending(link: String): Int = links[link]?.frames?.size ?: 0

    fun enqueue(
        link: String,
        chunks: List<ByteArray>,
        write: (ByteArray) -> ChunkWrite,
        giveUp: GiveUp,
    ) {
        if (chunks.isEmpty()) return
        val q = links.getOrPut(link) { LinkQueue() }
        if (q.frames.size >= MAX_QUEUED_FRAMES) {
            // Bounded memory on a stalled link. Discard the oldest frame that
            // has not started; no route fallback, since the head may be
            // mid-frame on the peer's stream. The engine re-gossips DAG state.
            q.frames.removeAt(if (q.waiting && q.frames.size > 1) 1 else 0)
        }
        q.frames.addLast(Pending(chunks, write, giveUp))
        if (!q.waiting) pump(link, q)
    }

    /** Link went away: drop its queue and any pending backoff. */
    fun forget(link: String) {
        links.remove(link)
    }

    fun clear() {
        links.clear()
    }

    private fun pump(
        link: String,
        q: LinkQueue,
    ) {
        while (links[link] === q) {
            val head = q.frames.firstOrNull()
            if (head == null) {
                links.remove(link)
                return
            }
            if (head.next >= head.chunks.size) {
                q.frames.removeFirst()
                continue
            }
            when (head.write(head.chunks[head.next])) {
                ChunkWrite.OK -> {
                    head.next++
                    head.failures = 0
                }

                ChunkWrite.NO_TARGET -> {
                    finish(q, head)
                }

                ChunkWrite.BUSY -> {
                    head.failures++
                    if (head.failures >= MAX_ATTEMPTS) {
                        finish(q, head)
                    } else {
                        q.waiting = true
                        schedule(backoffMs(head.failures)) {
                            if (links[link] === q) {
                                q.waiting = false
                                pump(link, q)
                            }
                        }
                        return
                    }
                }
            }
        }
    }

    private fun finish(
        q: LinkQueue,
        head: Pending,
    ) {
        q.frames.removeFirst()
        head.giveUp.onGiveUp(head.next > 0)
    }

    companion object {
        const val MAX_ATTEMPTS: Int = 20
        const val INITIAL_BACKOFF_MS: Long = 15
        const val MAX_BACKOFF_MS: Long = 250
        const val MAX_QUEUED_FRAMES: Int = 128

        /** Delay before retry [failures] (1-based): 15, 30, 60, 120, 240, then 250 ms. */
        fun backoffMs(failures: Int): Long {
            val shift = (failures - 1).coerceIn(0, MAX_SHIFT)
            return (INITIAL_BACKOFF_MS shl shift).coerceAtMost(MAX_BACKOFF_MS)
        }

        private const val MAX_SHIFT: Int = 5
    }
}

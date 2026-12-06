package com.nighthawkapps.lib.android.sdk.chat.call

/**
 * Bounded in-memory FIFO queue for `NHCALL1:` signaling frames emitted during a
 * brief DarkIRC disconnect. Never persisted to disk or rendered as chat bubbles.
 */
internal class PendingCallSignalQueue(
    private val maxSize: Int = DEFAULT_MAX_SIZE,
) {
    data class Entry(
        val peerLabel: String,
        val wire: String,
        val callId: String?,
        val isTerminal: Boolean,
        val enqueuedAtMs: Long,
    )

    private val lock = Any()
    private val entries = ArrayDeque<Entry>()

    fun enqueue(
        peerLabel: String,
        wire: String,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val peer = peerLabel.trim()
        val trimmedWire = wire.trim()
        if (peer.isEmpty() || trimmedWire.isEmpty()) return
        val callId = extractCallId(trimmedWire)
        val terminal = isTerminalWire(trimmedWire)
        synchronized(lock) {
            if (entries.any { it.peerLabel == peer && it.wire == trimmedWire }) {
                return
            }
            if (entries.size >= maxSize) {
                val evictIdx = entries.indexOfFirst { !it.isTerminal }
                if (evictIdx >= 0) {
                    entries.removeAt(evictIdx)
                } else {
                    entries.removeFirst()
                }
            }
            entries.addLast(
                Entry(
                    peerLabel = peer,
                    wire = trimmedWire,
                    callId = callId,
                    isTerminal = terminal,
                    enqueuedAtMs = nowMs,
                ),
            )
        }
    }

    fun drainFresh(
        activeCallId: String?,
        nowUnixS: Long,
    ): List<Entry> =
        synchronized(lock) {
            if (entries.isEmpty()) return emptyList()
            val drained = ArrayList<Entry>(entries.size)
            while (entries.isNotEmpty()) {
                val item = entries.removeFirst()
                val stillFresh =
                    NhCallSignal.decode(item.wire, nowUnixS) != null ||
                        NhCallSignal.decodeCandidate(item.wire, nowUnixS) != null
                if (!stillFresh) continue
                val matchesActive =
                    item.isTerminal ||
                        item.callId == null ||
                        activeCallId == null ||
                        item.callId == activeCallId
                if (matchesActive) {
                    drained.add(item)
                }
            }
            drained
        }

    fun requeueFront(remaining: List<Entry>) {
        if (remaining.isEmpty()) return
        synchronized(lock) {
            for (item in remaining.asReversed()) {
                if (entries.any { it.peerLabel == item.peerLabel && it.wire == item.wire }) {
                    continue
                }
                if (entries.size >= maxSize) {
                    val evictIdx = entries.indexOfFirst { !it.isTerminal }
                    if (evictIdx >= 0) {
                        entries.removeAt(evictIdx)
                    } else {
                        entries.removeLast()
                    }
                }
                entries.addFirst(item)
            }
        }
    }

    fun isEmpty(): Boolean = synchronized(lock) { entries.isEmpty() }

    fun size(): Int = synchronized(lock) { entries.size }

    fun clear() {
        synchronized(lock) { entries.clear() }
    }

    companion object {
        const val DEFAULT_MAX_SIZE = 32

        internal fun extractCallId(wire: String): String? {
            if (!wire.startsWith(NhCallSignal.PREFIX)) return null
            val parts = wire.removePrefix(NhCallSignal.PREFIX).split('|')
            return parts.getOrNull(1)?.takeIf { it.isNotEmpty() }
        }

        internal fun isTerminalWire(wire: String): Boolean =
            wire.startsWith("${NhCallSignal.PREFIX}H|") ||
                wire.startsWith("${NhCallSignal.PREFIX}X|")
    }
}

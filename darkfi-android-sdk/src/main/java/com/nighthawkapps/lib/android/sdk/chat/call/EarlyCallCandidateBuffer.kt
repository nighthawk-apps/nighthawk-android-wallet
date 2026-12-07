package com.nighthawkapps.lib.android.sdk.chat.call

/**
 * Holds remote `NHCALL1:C` candidates that arrive before the call they belong to exists.
 *
 * DarkIRC delivers EventGraph events in DAG order, not send order, so a trickled candidate can
 * land a few milliseconds before its offer. Without this buffer the callee drops it and never
 * sees it again. Entries are kept in memory only, per peer and call id, for at most
 * [maxAgeMs], and the buffer is bounded so a peer cannot grow it without limit.
 */
internal class EarlyCallCandidateBuffer(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val maxAgeMs: Long = DEFAULT_MAX_AGE_MS,
) {
    data class Entry(
        val peerLabel: String,
        val callId: String,
        val wire: String,
        val receivedAtMs: Long,
    )

    private val lock = Any()
    private val entries = ArrayDeque<Entry>()

    fun hold(
        peerLabel: String,
        callId: String,
        wire: String,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val peer = peerLabel.trim()
        val trimmed = wire.trim()
        if (peer.isEmpty() || callId.isEmpty() || trimmed.isEmpty()) return
        synchronized(lock) {
            pruneLocked(nowMs)
            if (entries.any { it.peerLabel == peer && it.wire == trimmed }) return
            while (entries.size >= maxEntries) entries.removeFirst()
            entries.addLast(Entry(peer, callId, trimmed, nowMs))
        }
    }

    /** Removes and returns the fresh candidates held for [peerLabel] and [callId], oldest first. */
    fun take(
        peerLabel: String,
        callId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): List<String> =
        synchronized(lock) {
            pruneLocked(nowMs)
            val peer = peerLabel.trim()
            val out = entries.filter { it.peerLabel == peer && it.callId == callId }
            if (out.isNotEmpty()) entries.removeAll { it.peerLabel == peer && it.callId == callId }
            out.map { it.wire }
        }

    fun clear() {
        synchronized(lock) { entries.clear() }
    }

    fun size(): Int = synchronized(lock) { entries.size }

    private fun pruneLocked(nowMs: Long) {
        while (entries.isNotEmpty() && nowMs - entries.first().receivedAtMs > maxAgeMs) {
            entries.removeFirst()
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 32
        const val DEFAULT_MAX_AGE_MS = 60_000L
    }
}

package com.nighthawkapps.lib.android.sdk.mesh

/**
 * Makes a phone whose link failed before it was usable wait before the next dial. Without this,
 * every advertisement of a phone that cannot be used starts another connection.
 * Radio thread only.
 */
internal class MeshDialBackoff {
    private class Entry(
        val failures: Int,
        val untilMs: Long,
    )

    private val entries = HashMap<String, Entry>()

    fun allows(
        id: String,
        nowMs: Long,
    ): Boolean = nowMs >= (entries[id]?.untilMs ?: 0L)

    fun failed(
        id: String,
        nowMs: Long,
    ) {
        entries.values.removeAll { nowMs - it.untilMs >= MAX_MS }
        val failures = (entries[id]?.failures ?: 0) + 1
        val delay = (BASE_MS shl (failures - 1).coerceAtMost(MAX_SHIFT)).coerceAtMost(MAX_MS)
        entries[id] = Entry(failures, nowMs + delay)
    }

    fun succeeded(id: String) {
        entries.remove(id)
    }

    fun clear() {
        entries.clear()
    }

    companion object {
        const val BASE_MS: Long = 5_000L
        const val MAX_MS: Long = 60_000L
        private const val MAX_SHIFT: Int = 4
    }
}

/**
 * Notices a neighbor that lost its session while ours is still up.
 *
 * The engine never lets a handshake replace a ready session, because anyone nearby can send one.
 * So after a one-sided loss the neighbor asks again and again, and is refused each time. A
 * neighbor that asks a second time, at least one handshake timeout later and without a sealed
 * frame in between, has no session with us, and ours can go.
 * Radio thread only.
 */
internal class MeshSessionWatch {
    private val askedAtMs = HashMap<String, Long>()

    /** True when our session with [peer] has to be dropped before [frame] reaches the engine. */
    fun lostByPeer(
        peer: String,
        frame: MeshWirePacket,
        nowMs: Long,
    ): Boolean {
        if (frame.type == MeshWireCodec.NH_NOISE_ENC || frame.type == MeshWireCodec.NH_FRAGMENT) {
            askedAtMs.remove(peer)
        }
        if (!isHandshakeStart(frame)) return false
        val before = askedAtMs[peer]
        if (before != null && nowMs - before < HANDSHAKE_TIMEOUT_MS) return false
        if (askedAtMs.size >= MAX_TRACKED) askedAtMs.clear()
        askedAtMs[peer] = nowMs
        return before != null
    }

    fun forget(peer: String) {
        askedAtMs.remove(peer)
    }

    fun clear() {
        askedAtMs.clear()
    }

    private fun isHandshakeStart(frame: MeshWirePacket): Boolean =
        frame.type == MeshWireCodec.NH_NOISE_HS && frame.payload.getOrNull(HS_STEP_INDEX) == HS1

    companion object {
        /** `HANDSHAKE_TIMEOUT_MS` in `mesh/types.rs`. */
        const val HANDSHAKE_TIMEOUT_MS: Long = 8_000L
        private const val MAX_TRACKED: Int = 64

        /** `[version, step, ...]`, see `mesh/session.rs`. */
        private const val HS_STEP_INDEX: Int = 1
        private const val HS1: Byte = 0x11
    }
}

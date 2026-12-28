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
        nowMs: Long = monotonicMs(),
    ): Boolean = nowMs >= (entries[id]?.untilMs ?: 0L)

    fun failed(
        id: String,
        nowMs: Long = monotonicMs(),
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

/** For waits: the wall clock jumps when the phone corrects its time. */
internal fun monotonicMs(): Long = android.os.SystemClock.elapsedRealtime()

/**
 * Notices a neighbor that lost its session while ours is still up.
 *
 * The engine never lets a handshake replace a ready session, because anyone nearby can send one.
 * So after a one-sided loss the neighbor asks again and again, and is refused each time. A
 * neighbor that asks a second time, at least one handshake timeout later and without a sealed
 * frame in between, has no session with us, and ours can go.
 *
 * Asks count per link, but a sealed frame counts for all links of the neighbor: a phone on another
 * link cannot end a session in use by asking in the neighbor's name.
 * Radio thread only.
 */
internal class MeshSessionWatch {
    private val askedAtMs =
        object : LinkedHashMap<String, Long>(MAX_TRACKED, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > MAX_TRACKED
        }
    private val sealedAtMs =
        object : LinkedHashMap<String, Long>(MAX_TRACKED, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > MAX_TRACKED
        }

    private fun key(
        attPeerId: String,
        peer: String,
    ): String = "$attPeerId:$peer"

    /** True when a sealed frame came over this link within the last [HANDSHAKE_TIMEOUT_MS]. */
    fun recentlyActive(
        attPeerId: String,
        peer: String,
        nowMs: Long = monotonicMs(),
    ): Boolean {
        val last = sealedAtMs[key(attPeerId, peer)] ?: return false
        return nowMs - last in 0 until HANDSHAKE_TIMEOUT_MS
    }

    /** True when our session with [peer] on [attPeerId] has to be dropped before [frame] reaches the engine. */
    fun lostByPeer(
        attPeerId: String,
        peer: String,
        frame: MeshWirePacket,
        nowMs: Long = monotonicMs(),
    ): Boolean {
        val k = key(attPeerId, peer)
        val suffix = ":$peer"
        if (frame.type == MeshWireCodec.NH_NOISE_ENC || frame.type == MeshWireCodec.NH_FRAGMENT) {
            askedAtMs.keys.removeAll { it.endsWith(suffix) }
            sealedAtMs[k] = nowMs
        }
        if (!isHandshakeStart(frame)) return false
        val before = askedAtMs[k]
        val tooSoon = before != null && nowMs - before < HANDSHAKE_TIMEOUT_MS
        val inUse = sealedAtMs.any { (link, at) -> link.endsWith(suffix) && nowMs - at in 0 until HANDSHAKE_TIMEOUT_MS }
        if (tooSoon || inUse) return false
        askedAtMs[k] = nowMs
        return before != null
    }

    fun forgetAtt(attPeerId: String) {
        val prefix = "$attPeerId:"
        askedAtMs.keys.removeAll { it.startsWith(prefix) }
        sealedAtMs.keys.removeAll { it.startsWith(prefix) }
    }

    fun forgetPeer(peer: String) {
        val suffix = ":$peer"
        askedAtMs.keys.removeAll { it.endsWith(suffix) }
        sealedAtMs.keys.removeAll { it.endsWith(suffix) }
    }

    fun clear() {
        askedAtMs.clear()
        sealedAtMs.clear()
    }

    private fun isHandshakeStart(frame: MeshWirePacket): Boolean =
        frame.type == MeshWireCodec.NH_NOISE_HS &&
            frame.payload.size == HS1_PAYLOAD_LEN &&
            frame.payload[0] == HS_VERSION &&
            frame.payload[HS_STEP_INDEX] == HS1

    companion object {
        /** `HANDSHAKE_TIMEOUT_MS` in `mesh/types.rs`. */
        const val HANDSHAKE_TIMEOUT_MS: Long = 8_000L
        private const val MAX_TRACKED: Int = 64

        /** `[version=0x02, step=0x11, ephemeral_pk(32)]`, see `mesh/session.rs`. */
        private const val HS_VERSION: Byte = 0x02
        private const val HS_STEP_INDEX: Int = 1
        private const val HS1: Byte = 0x11
        private const val HS1_PAYLOAD_LEN: Int = 34
    }
}

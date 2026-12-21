package com.nighthawkapps.lib.android.sdk.mesh

/**
 * Connection budget for dual-GATT with RSSI-aware admission, reserved fringe
 * slots, and pending-connect preemption. Keys are opaque radio ids
 * (never log them — they are Bluetooth addresses).
 */
class MeshPeerTable(
    val maxPeers: Int = MeshGattConstants.MAX_CONNECTIONS,
) {
    private val order = ArrayList<MeshPeerSlot>()

    /** Called with the new size after admit/forget/clear changes it. Radio thread. */
    var onSizeChanged: ((Int) -> Unit)? = null

    val size: Int get() = order.size

    fun contains(id: String): Boolean = order.any { it.id == id }

    /** Legacy FIFO-compatible admit (used by tests and server accepts without RSSI). */
    fun admit(
        id: String,
        nowMs: Long,
    ): String? {
        if (contains(id)) return null
        var evicted: String? = null
        if (order.size >= maxPeers) {
            evicted = order.removeAt(0).id
        }
        order.add(MeshPeerSlot(id = id, admittedAtMs = nowMs, rssi = DEFAULT_UNKNOWN_RSSI, pending = false))
        notifySize()
        return evicted
    }

    /**
     * RSSI-aware admission result.
     * - [Admitted] includes optional [evicted] peer id to drop.
     * - [Rejected] means the candidate was too weak or could not preempt any slot.
     */
    sealed interface AdmitResult {
        data class Admitted(
            val evicted: String?,
        ) : AdmitResult

        data object Rejected : AdmitResult
    }

    /**
     * Admits [id] by signal strength (rules adapted from BitChat; Nighthawk wire only):
     * - With a free slot, any peer is admitted: at range a weak link beats none.
     * - When full, a peer below [RSSI_FLOOR_DBM] is refused, and [RESERVED_FRINGE_SLOTS]
     *   fringe (`< -82 dBm`) slots are kept so stronger nearby peers cannot take every slot.
     * - A `pending` (not yet connected) slot is preempted only when [canConnectImmediately]
     *   and it timed out or the newcomer beats it by [RSSI_HYSTERESIS_DBM].
     * [RSSI_INVALID] (`127`, not available) counts as an unknown, mid-range signal.
     */
    fun admitWithRssi(
        id: String,
        rssi: Int,
        nowMs: Long,
        canConnectImmediately: Boolean,
        pending: Boolean = true,
    ): AdmitResult {
        val signal = if (rssi == RSSI_INVALID) DEFAULT_UNKNOWN_RSSI else rssi
        val existing = order.firstOrNull { it.id == id }
        return when {
            existing != null -> {
                existing.rssi = signal
                AdmitResult.Admitted(evicted = null)
            }

            order.size < maxPeers -> {
                order.add(MeshPeerSlot(id = id, admittedAtMs = nowMs, rssi = signal, pending = pending))
                notifySize()
                AdmitResult.Admitted(evicted = null)
            }

            else -> {
                val slot = MeshPeerSlot(id = id, admittedAtMs = nowMs, rssi = signal, pending = pending)
                admitIntoFullTable(slot, canConnectImmediately)
            }
        }
    }

    /** Full table: below the floor is refused; otherwise [MeshPeerEviction] picks a slot or none. */
    private fun admitIntoFullTable(
        slot: MeshPeerSlot,
        canConnectImmediately: Boolean,
    ): AdmitResult {
        val victimIdx =
            if (slot.rssi < RSSI_FLOOR_DBM) {
                null
            } else {
                MeshPeerEviction.select(order, slot.rssi, slot.admittedAtMs, canConnectImmediately)
            }
        if (victimIdx == null) return AdmitResult.Rejected
        val evicted = order.removeAt(victimIdx).id
        order.add(slot)
        notifySize()
        return AdmitResult.Admitted(evicted = evicted)
    }

    /** The GATT link to [id] is up: its slot is no longer a pending connect. */
    fun markConnected(id: String) {
        order.firstOrNull { it.id == id }?.pending = false
    }

    fun updateRssi(
        id: String,
        rssi: Int,
    ) {
        if (rssi == RSSI_INVALID || rssi < RSSI_FLOOR_DBM) return
        order.firstOrNull { it.id == id }?.rssi = rssi
    }

    fun forget(id: String) {
        if (order.removeAll { it.id == id }) notifySize()
    }

    fun clear() {
        if (order.isEmpty()) return
        order.clear()
        notifySize()
    }

    private fun notifySize() {
        onSizeChanged?.invoke(order.size)
    }

    companion object {
        const val RSSI_FLOOR_DBM: Int = -95
        const val RSSI_INVALID: Int = 127
        const val FRINGE_RSSI_THRESHOLD_DBM: Int = -82
        const val RESERVED_FRINGE_SLOTS: Int = 2
        const val RSSI_HYSTERESIS_DBM: Int = 6
        const val PENDING_CONNECT_TIMEOUT_MS: Long = 10_000L
        internal const val DEFAULT_UNKNOWN_RSSI: Int = -70
    }
}

private class MeshPeerSlot(
    val id: String,
    val admittedAtMs: Long,
    var rssi: Int,
    var pending: Boolean,
)

/**
 * Picks which full-table slot a newcomer may take; pure over the slot list. In order: a stalled
 * or clearly weaker pending connect (only when the newcomer can connect now), then a primary slot
 * for a fringe newcomer while fewer than [MeshPeerTable.RESERVED_FRINGE_SLOTS] fringe slots exist,
 * then the weakest connected slot the newcomer beats by [MeshPeerTable.RSSI_HYSTERESIS_DBM].
 */
private object MeshPeerEviction {
    private const val FRINGE_DBM = MeshPeerTable.FRINGE_RSSI_THRESHOLD_DBM
    private const val UNKNOWN_DBM = MeshPeerTable.DEFAULT_UNKNOWN_RSSI
    private const val FRINGE_SLOTS = MeshPeerTable.RESERVED_FRINGE_SLOTS

    fun select(
        order: List<MeshPeerSlot>,
        incomingRssi: Int,
        nowMs: Long,
        canConnectImmediately: Boolean,
    ): Int? {
        val pending = if (canConnectImmediately) pendingVictim(order, incomingRssi, nowMs) else null
        return pending ?: fringeTakesPrimary(order, incomingRssi) ?: weakestBeaten(order, incomingRssi)
    }

    private fun pendingVictim(
        order: List<MeshPeerSlot>,
        incomingRssi: Int,
        nowMs: Long,
    ): Int? {
        val pending = order.indices.filter { order[it].pending }
        val timedOut =
            pending.firstOrNull {
                nowMs - order[it].admittedAtMs >= MeshPeerTable.PENDING_CONNECT_TIMEOUT_MS
            }
        return timedOut ?: beatenBy(order, pending, incomingRssi)
    }

    private fun fringeTakesPrimary(
        order: List<MeshPeerSlot>,
        incomingRssi: Int,
    ): Int? {
        if (!isFringe(incomingRssi)) return null
        if (order.count { isFringe(it.rssi) } >= FRINGE_SLOTS) return null
        val primary = order.indices.filter { !order[it].pending && !isFringe(order[it].rssi) }
        return primary.minByOrNull { order[it].rssi }
    }

    private fun weakestBeaten(
        order: List<MeshPeerSlot>,
        incomingRssi: Int,
    ): Int? {
        val incomingIsFringe = isFringe(incomingRssi)
        val fringeProtected = order.count { isFringe(it.rssi) } <= FRINGE_SLOTS
        val candidates =
            order.indices.filter { idx ->
                val slot = order[idx]
                val protectedFringe = isFringe(slot.rssi) && fringeProtected
                !slot.pending && (!protectedFringe || incomingIsFringe)
            }
        return beatenBy(order, candidates, incomingRssi)
    }

    private fun beatenBy(
        order: List<MeshPeerSlot>,
        indices: List<Int>,
        incomingRssi: Int,
    ): Int? {
        val weakest = indices.minByOrNull { order[it].rssi } ?: return null
        return weakest.takeIf { incomingRssi >= order[it].rssi + MeshPeerTable.RSSI_HYSTERESIS_DBM }
    }

    private fun isFringe(rssi: Int): Boolean = rssi < FRINGE_DBM && rssi != UNKNOWN_DBM
}

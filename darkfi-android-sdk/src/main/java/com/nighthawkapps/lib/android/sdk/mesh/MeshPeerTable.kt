package com.nighthawkapps.lib.android.sdk.mesh

/**
 * Connection budget for dual-GATT. Keys are opaque radio ids
 * (never log them — they are Bluetooth addresses).
 */
class MeshPeerTable(
    val maxPeers: Int = MeshGattConstants.MAX_CONNECTIONS,
) {
    private data class Slot(
        val id: String,
        val admittedAtMs: Long,
    )

    private val order = ArrayList<Slot>()

    /** Called with the new size after admit/forget/clear changes it. Radio thread. */
    var onSizeChanged: ((Int) -> Unit)? = null

    val size: Int get() = order.size

    fun contains(id: String): Boolean = order.any { it.id == id }

    /** @return evicted id if the table was full, or null. */
    fun admit(
        id: String,
        nowMs: Long,
    ): String? {
        if (contains(id)) return null
        var evicted: String? = null
        if (order.size >= maxPeers) {
            evicted = order.removeAt(0).id
        }
        order.add(Slot(id, nowMs))
        notifySize()
        return evicted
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
}

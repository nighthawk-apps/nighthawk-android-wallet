package com.nighthawkapps.lib.android.sdk.mesh

/**
 * One mesh identity can show up on a new Bluetooth address while the old
 * connection is still up. Keep the address that just spoke. Cancelling the
 * new one and keeping the stale address reconnects in a loop.
 *
 * That holds for two links in the same direction only. Two phones that find
 * each other dial each other, and each can hear the other's dial first. If a
 * link retired its counterpart in the other direction, both phones could close
 * both links and start over without end (BitChat's redundant-link rule).
 */
object MeshRedundantLink {
    fun radioToRetire(
        boundRadio: String?,
        speakingRadio: String,
        sameDirection: Boolean,
    ): String? = if (sameDirection && boundRadio != null && boundRadio != speakingRadio) boundRadio else null
}

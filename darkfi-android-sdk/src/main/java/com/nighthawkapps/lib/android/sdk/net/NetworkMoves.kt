package com.nighthawkapps.lib.android.sdk.net

/**
 * Tells a move to another network from the callbacks that are none.
 *
 * Android names the current network as soon as a callback is registered. Taken for a change, that drops
 * the Nym tunnel, which takes about ten seconds to replace and cuts chat off meanwhile.
 */
internal class NetworkMoves<N : Any> {
    private var current: N? = null
    private var wasLost = false

    /** The device now uses [network]. True when it used another one, or none, since the last call. */
    @Synchronized
    fun onAvailable(network: N): Boolean {
        val moved = current != null && (wasLost || current != network)
        current = network
        wasLost = false
        return moved
    }

    /** No network is left. There is nothing to dial, so the move counts once the next one is there. */
    @Synchronized
    fun onLost() {
        wasLost = true
    }
}

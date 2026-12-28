package com.nighthawkapps.lib.android.sdk.net

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkMovesTest {
    private val moves = NetworkMoves<String>()

    @Test
    fun theNetworkTheAppStartedOnIsNoMove() {
        assertFalse(moves.onAvailable("wifi"))
        assertFalse(moves.onAvailable("wifi"))
    }

    @Test
    fun anotherNetworkIsAMove() {
        moves.onAvailable("wifi")
        assertTrue(moves.onAvailable("mobile"))
        assertFalse(moves.onAvailable("mobile"))
        assertTrue(moves.onAvailable("wifi"))
    }

    @Test
    fun theSameNetworkAfterAGapIsAMove() {
        moves.onAvailable("wifi")
        moves.onLost()
        assertTrue(moves.onAvailable("wifi"))
    }

    @Test
    fun anAppThatStartsOfflineHasNoTunnelToDrop() {
        moves.onLost()
        assertFalse(moves.onAvailable("wifi"))
    }
}

package com.nighthawkapps.lib.android.ui.screen.home.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HdReceiveLookaheadTest {
    private val primary = "drk_primary_receive"
    private val extras = (1..5).map { "drk_hd_extra_$it" }

    /** Restore can still find five extra HD addresses past the default deposit address. */
    @Test
    fun canDeriveNewAddress_allowsFiveExtraAddresses() {
        assertEquals(5, HdReceiveLookahead.WINDOW)
        assertTrue(HdReceiveLookahead.canDeriveNewAddress(listOf(primary), primary))

        var listed = listOf(primary)
        for (index in 1..4) {
            listed = listed + "drk_hd_extra_$index"
            assertTrue(
                "HD extra $index is still inside the restore lookahead window",
                HdReceiveLookahead.canDeriveNewAddress(listed, primary),
            )
        }

        listed = listed + extras[4]
        assertEquals(5, HdReceiveLookahead.extraHdAddresses(listed, primary).size)
        assertFalse(
            "A sixth extra HD address would sit past HD_LOOKAHEAD and be unrecoverable",
            HdReceiveLookahead.canDeriveNewAddress(listed, primary),
        )
    }

    /** Once the window is full, reuse cycles inside the five extra addresses and wraps. */
    @Test
    fun reuseAddress_cyclesAndWrapsInsideTheFiveAddressWindow() {
        val listed = listOf(primary) + extras
        assertEquals(
            extras[1],
            HdReceiveLookahead.reuseAddress(listed, primary, extras[0]),
        )
        assertEquals(
            extras[0],
            HdReceiveLookahead.reuseAddress(listed, primary, extras[4]),
        )
        assertEquals(
            extras[0],
            HdReceiveLookahead.reuseAddress(listed, primary, primary),
        )
    }

    /** A leftover sixth extra address is never reused; the recoverable window stays at five. */
    @Test
    fun reuseAddress_neverReturnsAnIndexPastTheWindow() {
        val listed = listOf(primary) + extras + "drk_hd_extra_6"
        assertFalse(HdReceiveLookahead.canDeriveNewAddress(listed, primary))
        val reused = HdReceiveLookahead.reuseAddress(listed, primary, extras[4])
        assertEquals(extras[0], reused)
        assertTrue(
            HdReceiveLookahead
                .extraHdAddresses(listed, primary)
                .take(HdReceiveLookahead.WINDOW)
                .contains(reused),
        )
    }

    /** generateOrReuse derives while the window has room and stops deriving once it is full. */
    @Test
    fun generateOrReuse_capsDerivationAndReusesInsideTheWindow() {
        var deriveCount = 0
        var listed = listOf(primary)
        var current = primary
        repeat(5) { index ->
            val result =
                HdReceiveLookahead.generateOrReuse(
                    listed = listed,
                    primary = primary,
                    current = current,
                    deriveNewAddress = {
                        deriveCount += 1
                        "drk_hd_extra_${index + 1}"
                    },
                )
            assertEquals("drk_hd_extra_${index + 1}", result?.address)
            assertEquals(false, result?.reusedDueToLimit)
            listed = listed + result!!.address
            current = result.address
        }
        assertEquals(5, deriveCount)

        val reused =
            HdReceiveLookahead.generateOrReuse(
                listed = listed,
                primary = primary,
                current = current,
                deriveNewAddress = {
                    deriveCount += 1
                    "drk_hd_extra_6"
                },
            )
        assertEquals(5, deriveCount)
        assertEquals(extras[0], reused?.address)
        assertEquals(true, reused?.reusedDueToLimit)
    }
}

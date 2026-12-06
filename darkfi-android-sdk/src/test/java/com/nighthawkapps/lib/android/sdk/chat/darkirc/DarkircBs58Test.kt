package com.nighthawkapps.lib.android.sdk.chat.darkirc

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkircBs58Test {
    @Test
    fun decode32_allZeroBytes() {
        val decoded = DarkircBs58.decode32OrNull("11111111111111111111111111111111")
        assertNotNull(decoded)
        assertTrue(decoded.size == 32)
        assertTrue(decoded.all { it == 0.toByte() })
    }

    @Test
    fun rejectsWrongLength() {
        assertNull(DarkircBs58.decode32OrNull("1111"))
        assertFalse(DarkircBs58.isValidSecret32("not-base58!"))
    }

    @Test
    fun decode32_preservesBigEndianOrderAnd44CharKeys() {
        val unitKey = DarkircBs58.decode32OrNull("11111111111111111111111111111112")
        assertNotNull(unitKey)
        assertTrue(unitKey.size == 32)
        assertTrue(unitKey.dropLast(1).all { it == 0.toByte() })
        assertTrue(unitKey.last() == 1.toByte())

        val rustGoldenDmPub = "Edhj23NJGsp7VhWuBWvhr28ALakgFoeyDvPFS4MsyHR6"
        assertTrue(DarkircBs58.isValidSecret32(rustGoldenDmPub))
        val decoded = DarkircBs58.decode32OrNull(rustGoldenDmPub)
        assertNotNull(decoded)
        assertTrue(decoded.size == 32)
    }
}

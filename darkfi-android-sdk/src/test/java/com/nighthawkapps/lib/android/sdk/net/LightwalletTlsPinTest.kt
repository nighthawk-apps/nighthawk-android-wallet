package com.nighthawkapps.lib.android.sdk.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LightwalletTlsPinTest {
    @Test
    fun parseHexPin_accepts64Hex() {
        val hex = "a".repeat(64)
        val bytes = LightwalletTlsPin.parseHexPin(hex)!!
        assertEquals(32, bytes.size)
        assertEquals(0xAAu.toUByte(), bytes[0])
    }

    @Test
    fun parseHexPin_stripsColonsAndPrefix() {
        val hex = "0x" + (0 until 32).joinToString(":") { "bb" }
        val bytes = LightwalletTlsPin.parseHexPin(hex)!!
        assertEquals(32, bytes.size)
        assertEquals(0xBBu.toUByte(), bytes[0])
    }

    @Test
    fun parseHexPin_rejectsBadLength() {
        assertNull(LightwalletTlsPin.parseHexPin("abcd"))
        assertNull(LightwalletTlsPin.parseHexPin(null))
        assertNull(LightwalletTlsPin.parseHexPin(""))
        assertNull(LightwalletTlsPin.parseHexPin("zz".repeat(32)))
    }

    @Test
    fun parseHexPin_acceptsLiveAndPreviousPinsAndDistinguishesWrongPin() {
        val live =
            LightwalletTlsPin.parseHexPin(
                "83d425ec954124cfc9e52e4d81068f63a696c817e591cae7361ef8d07f3513b1",
            )!!
        val previous =
            LightwalletTlsPin.parseHexPin(
                "929013608829dd48731021e49e08c09dfe8dbfed1d9022a14d4548799b6b2ff2",
            )!!
        val wrong = LightwalletTlsPin.parseHexPin("00".repeat(32))!!
        assertEquals(32, live.size)
        assertEquals(32, previous.size)
        assertEquals(64, (live + previous).size)
        assert(live != previous)
        assert(live != wrong)
    }
}

package com.nighthawkapps.lib.android.sdk.chat.call

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NhCallSignalTest {
    @Test
    fun goldenOfferMatchesRustVector() {
        val frame = NhCallSignal.Frame(
            kind = NhCallSignal.Kind.Offer,
            callId = "aabbccddeeff0011",
            unixS = 1_700_000_000L,
            video = true,
            iceUfrag = "Ab12cd34",
            dtlsFpHex = "ab".repeat(32),
        )
        val wire = NhCallSignal.encode(frame)
        assertEquals(
            "NHCALL1:O|aabbccddeeff0011|1700000000|1|Ab12cd34|abababababababababababababababababababababababababababababababab",
            wire,
        )
        assertEquals(frame, NhCallSignal.decode(wire!!, 1_700_000_010L))
        assertNull(NhCallSignal.decode(wire, 1_700_000_100L))
    }
}

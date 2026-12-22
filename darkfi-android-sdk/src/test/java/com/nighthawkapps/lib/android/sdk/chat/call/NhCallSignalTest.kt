package com.nighthawkapps.lib.android.sdk.chat.call

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val ID = "aabbccddeeff0011"
private const val NOW = 1_700_000_000L

/** The media part of the golden frames in blackhawk-rtc's `signaling.rs`. */
private val MEDIA = "Ab12cd34|PwdToken1234567890abcd|${"ab".repeat(32)}"

/** One frame of each kind, as the call engine writes them. */
internal object CallFrames {
    fun offer(
        id: String = ID,
        at: Long = NOW,
        video: Boolean = true,
    ) = "NHCALL2:O|$id|$at|${if (video) 1 else 0}|$MEDIA|${"cd".repeat(32)}"

    fun answer(
        id: String = ID,
        at: Long = NOW,
        video: Boolean = true,
    ) = "NHCALL2:A|$id|$at|${if (video) 1 else 0}|$MEDIA|000102030405060708090a0b0c0d0e0f"

    fun candidate(
        id: String = ID,
        at: Long = NOW,
        port: Int = 3478,
    ) = "NHCALL2:C|$id|$at|r|203.0.113.10|$port"

    fun offerOfOlderApp(at: Long = NOW) = "NHCALL1:O|$ID|$at|1|Ab12cd34|${"ab".repeat(32)}"

    /** Ringing, hangup or reject. */
    fun plain(
        letter: String,
        id: String = ID,
        at: Long = NOW,
    ) = "NHCALL2:$letter|$id|$at"
}

class NhCallSignalTest {
    @Test
    fun readsTheHeaderOfEveryKind() {
        val expected =
            mapOf(
                CallFrames.offer() to NhCallSignal.Frame(NhCallSignal.Kind.Offer, ID, NOW, video = true),
                CallFrames.answer(video = false) to NhCallSignal.Frame(NhCallSignal.Kind.Answer, ID, NOW),
                CallFrames.plain("R") to NhCallSignal.Frame(NhCallSignal.Kind.Ringing, ID, NOW),
                CallFrames.plain("H") to NhCallSignal.Frame(NhCallSignal.Kind.Hangup, ID, NOW),
                CallFrames.plain("X") to NhCallSignal.Frame(NhCallSignal.Kind.Reject, ID, NOW),
                CallFrames.candidate() to NhCallSignal.Frame(NhCallSignal.Kind.Candidate, ID, NOW),
            )
        expected.forEach { (wire, frame) -> assertEquals(wire, frame, NhCallSignal.decode(wire, NOW)) }
    }

    @Test
    fun framesExpireAsInTheEngine() {
        val lifetimes =
            mapOf(
                CallFrames.offer() to 45L,
                CallFrames.answer() to 30L,
                CallFrames.plain("R") to 120L,
                CallFrames.plain("H") to 120L,
                CallFrames.plain("X") to 120L,
                CallFrames.candidate() to 120L,
            )
        lifetimes.forEach { (wire, seconds) ->
            assertNotNull(wire, NhCallSignal.decode(wire, NOW + seconds))
            assertNull(wire, NhCallSignal.decode(wire, NOW + seconds + 1))
            assertNotNull(wire, NhCallSignal.decode(wire, NOW - 10))
            assertNull(wire, NhCallSignal.decode(wire, NOW - 11))
        }
    }

    @Test
    fun malformedFramesAreRefusedButNeverShownAsChat() {
        val broken =
            listOf(
                "NHCALL2:",
                "NHCALL2:Z|$ID|$NOW",
                "NHCALL2:H",
                "NHCALL2:H|$ID",
                "NHCALL2:H|$ID|$NOW|extra",
                "NHCALL2:H|$ID|soon",
                "NHCALL2:H|AABBCCDDEEFF0011|$NOW",
                "NHCALL2:H|aabb|$NOW",
                "NHCALL2:O|$ID|$NOW|1",
                CallFrames.offer().replace("|1|", "|yes|"),
                "NHCALL2:H|$ID|+$NOW",
                // now - this overflows to a time that looks fresh.
                "NHCALL2:H|$ID|${NOW + Long.MIN_VALUE + 1}",
            )
        broken.forEach { wire ->
            assertNull(wire, NhCallSignal.decode(wire, NOW))
            assertTrue(wire, NhCallSignal.isCallFrame(wire))
        }
        listOf("", "NHCALL", "NHCALL: later?", "NHCALLx:O", "Did you get my NHCALL2: message?").forEach {
            assertFalse(it, NhCallSignal.isCallFrame(it))
        }
    }

    @Test
    fun framesOfOtherVersionsAreHiddenAndNeverUsed() {
        val offer = CallFrames.offerOfOlderApp()
        assertNull(NhCallSignal.decode(offer, NOW))
        assertTrue(NhCallSignal.isCallFrame(offer))
        assertTrue(NhCallSignal.isCallFrame("NHCALL1:C|$ID|$NOW|r|u|203.0.113.10|3478|-|-"))
        assertTrue(NhCallSignal.isCallFrame("NHCALL12:H|$ID|$NOW"))

        assertEquals(ID, NhCallSignal.callIdOfForeignOffer(offer, NOW))
        assertNull(NhCallSignal.callIdOfForeignOffer(offer, NOW + 46))
        assertNull(NhCallSignal.callIdOfForeignOffer(CallFrames.offer(), NOW))
        assertNull(NhCallSignal.callIdOfForeignOffer("NHCALL1:H|$ID|$NOW|0|-|-", NOW))
    }
}

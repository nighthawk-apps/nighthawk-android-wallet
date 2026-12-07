package com.nighthawkapps.lib.android.sdk.wallet

import org.junit.Assert.assertEquals
import org.junit.Test

class WalletBirthdayTest {
    @Test
    fun checkpointBirthday_isLastThousandStrictlyBehindTip() {
        assertEquals(15_000L, checkpointBirthday(15_234L))
        assertEquals(14_000L, checkpointBirthday(15_000L))
        assertEquals(1_000L, checkpointBirthday(1_001L))
        assertEquals(0L, checkpointBirthday(1_000L))
        assertEquals(0L, checkpointBirthday(999L))
        assertEquals(0L, checkpointBirthday(1L))
        assertEquals(0L, checkpointBirthday(0L))
    }

    @Test
    fun checkpointBirthday_handlesMaxU32Tip() {
        assertEquals(4_294_967_000L, checkpointBirthday(UInt.MAX_VALUE.toLong()))
    }

    @Test(expected = IllegalArgumentException::class)
    fun checkpointBirthday_rejectsNegativeTip() {
        checkpointBirthday(-1L)
    }
}

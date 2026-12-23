package com.nighthawkapps.lib.android.ui.common

import com.nighthawkapps.lib.android.sdk.wallet.DarkfiAmountParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TypedDecimalTest {
    private fun atomic(
        typed: String,
        separator: Char,
    ) = DarkfiAmountParser.parseDisplayAmountToAtomic(typed.typedDecimal(separator))

    @Test
    fun theSeparatorOfThePhoneAndADotBothWork() {
        assertEquals(725_000_000L, atomic("7,25", ','))
        assertEquals(725_000_000L, atomic("7.25", ','))
        assertEquals(725_000_000L, atomic("7.25", '.'))
    }

    @Test
    fun aThousandsSeparatorIsRefused() {
        assertNull(atomic("1,000", '.'))
        assertNull(atomic("1.000,5", ','))
    }
}

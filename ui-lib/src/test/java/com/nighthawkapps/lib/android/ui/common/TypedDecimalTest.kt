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
    fun theSeparatorOfThePhoneWorks() {
        assertEquals(725_000_000L, atomic("7,25", ','))
        assertEquals(150_000_000L, atomic("1,5", ','))
        assertEquals(100_050_000L, atomic("1,0005", ','))
        assertEquals(725_000_000L, atomic("7.25", '.'))
    }

    @Test
    fun aThousandsSeparatorOrWrongDecimalSeparatorIsRefused() {
        assertNull(atomic("1,000", '.'))
        assertNull(atomic("1.000", ','))
        assertNull(atomic("7.25", ','))
        assertNull(atomic("1.000,5", ','))
    }
}

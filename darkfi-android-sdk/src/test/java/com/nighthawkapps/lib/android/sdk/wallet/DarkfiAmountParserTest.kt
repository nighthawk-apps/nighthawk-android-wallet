package com.nighthawkapps.lib.android.sdk.wallet

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DarkfiAmountParserTest {
    @Test
    fun parses_decimal_amounts() {
        assertEquals("1.5", DarkfiAmountParser.parseDisplayAmountToDrkString("1.5"))
        assertEquals("0.00000001", DarkfiAmountParser.parseDisplayAmountToDrkString("0.00000001"))
    }

    @Test
    fun parses_atomic_units() {
        assertEquals(150_000_000L, DarkfiAmountParser.parseDisplayAmountToAtomic("1.5"))
        assertEquals(1L, DarkfiAmountParser.parseDisplayAmountToAtomic("0.00000001"))
    }

    @Test
    fun rejects_an_amount_finer_than_the_smallest_unit() {
        assertNull(DarkfiAmountParser.parseDisplayAmountToDrkString("1.123456789"))
        assertNull(DarkfiAmountParser.parseDisplayAmountToAtomic("0.000000019"))
        assertEquals("1.12345678", DarkfiAmountParser.parseDisplayAmountToDrkString("1.123456780"))
    }

    @Test
    fun rejects_invalid_amounts() {
        assertNull(DarkfiAmountParser.parseDisplayAmountToDrkString(""))
        assertNull(DarkfiAmountParser.parseDisplayAmountToDrkString("abc"))
        assertNull(DarkfiAmountParser.parseDisplayAmountToDrkString("0"))
        assertNull(DarkfiAmountParser.parseDisplayAmountToDrkString("-1"))
    }

    /** `1e999999999` is a few characters long and asks for a number with a billion digits. */
    @Test
    fun rejects_an_exponent_or_a_sign_before_any_arithmetic() {
        listOf("1e2", "1E+2", "+1", "1e999999999", "1e-999999999", "1".repeat(1_000_000)).forEach { text ->
            assertNull(DarkfiAmountParser.parseDisplayAmountToDrkString(text), text.take(20))
            assertNull(DarkfiAmountParser.parseDisplayAmountToAtomic(text), text.take(20))
        }
    }

    @Test
    fun accepts_what_a_keypad_types() {
        assertEquals("7", DarkfiAmountParser.parseDisplayAmountToDrkString("7."))
        assertEquals("0.5", DarkfiAmountParser.parseDisplayAmountToDrkString(".5"))
        assertEquals("100", DarkfiAmountParser.parseDisplayAmountToDrkString("100.00"))
        assertEquals("7.25", DarkfiAmountParser.parseDisplayAmountToDrkString("\u0667.\u0662\u0665"))
    }

    @Test
    fun rejects_an_amount_that_no_balance_can_hold() {
        assertNull(DarkfiAmountParser.parseDisplayAmountToDrkString("99999999999999999"))
    }
}

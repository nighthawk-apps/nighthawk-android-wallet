@file:Suppress("ReturnCount")

package com.nighthawkapps.lib.android.sdk.wallet

import java.math.BigDecimal

/** Parses UI DRK amounts into the decimal strings consumed by upstream `drk.transfer`. */
object DarkfiAmountParser {
    const val DRK_DECIMALS = 8

    /** 21 million DRK. */
    const val MAX_SUPPLY_ATOMIC = 21_000_000L * 100_000_000L
    private const val MAX_AMOUNT_LENGTH = 64

    /**
     * Converts a user-entered amount (e.g. `1.5`) into a `drk`-compatible decimal string.
     * Returns null when the input is empty, non-numeric, not positive, or finer than the
     * smallest unit: a payment must be the amount that was typed, not a shortened one.
     */
    fun parseDisplayAmountToDrkString(display: String): String? {
        val atomic = parseDisplayAmountToAtomic(display) ?: return null
        return BigDecimal(atomic).movePointLeft(DRK_DECIMALS).stripTrailingZeros().toPlainString()
    }

    /**
     * Smallest-unit DRK. Only digits and a dot get as far as [BigDecimal]: `1e999999999` in a payment
     * link would otherwise be written out with all its zeros.
     */
    fun parseDisplayAmountToAtomic(display: String): Long? {
        val trimmed = display.trim()
        if (trimmed.length > MAX_AMOUNT_LENGTH || !trimmed.all { it.isDigit() || it == '.' }) return null
        return runCatching { BigDecimal(trimmed).movePointRight(DRK_DECIMALS).longValueExact() }
            .getOrNull()
            ?.takeIf { it > 0 }
    }
}

/** Whether [confirmedBalanceAtomic] covers [amountAtomic] plus [feeAtomic]. */
fun hasSufficientBalanceForTransfer(
    confirmedBalanceAtomic: Long,
    amountAtomic: Long,
    feeAtomic: Long,
): Boolean {
    val required = amountAtomic + feeAtomic
    return required >= 0 && confirmedBalanceAtomic >= required
}

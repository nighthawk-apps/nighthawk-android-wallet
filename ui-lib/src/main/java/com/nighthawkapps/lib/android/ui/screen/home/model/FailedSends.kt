package com.nighthawkapps.lib.android.ui.screen.home.model

import com.nighthawkapps.lib.android.sdk.wallet.DarkfiTransactionOverview

private const val MAX_SEEN = 200

/**
 * The next failed send to tell the user about, oldest first.
 *
 * @param transactions the history, newest first
 * @param seen the stored list of those the user was told about
 */
internal fun nextFailedSend(
    transactions: List<DarkfiTransactionOverview>,
    seen: String,
): DarkfiTransactionOverview? {
    val told = seen.split(',').toSet()
    return transactions.lastOrNull { it.isFailed && it.rawId !in told }
}

/** [seen] with [rawId] added. */
internal fun withSeenFailedSend(
    seen: String,
    rawId: String,
): String = (seen.split(',').filter { it.isNotEmpty() && it != rawId } + rawId).takeLast(MAX_SEEN).joinToString(",")

package com.nighthawkapps.lib.android.sdk.wallet

/**
 * Whether the network may have the transaction although the send failed. Blackhawk ends such an error
 * with this advice (`MAY_STILL_LAND` in its `transactions.rs`). To send it again could pay twice.
 */
fun mayStillLand(errorMessage: String?): Boolean = errorMessage.orEmpty().contains("may still go through")

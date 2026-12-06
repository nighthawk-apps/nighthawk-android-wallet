package com.nighthawkapps.lib.android.sdk.chat

/** One-shot `nighthawk://card` or `nighthawk://contact` URI from an OS deep link. */
object PendingContactCard {
    @Volatile
    var raw: String? = null
}

package com.nighthawkapps.lib.android.ui.screen.wallet.model

/** Primary wallet-home actions, left to right: Send, Receive, Request. */
internal enum class WalletHomeAction {
    SEND,
    RECEIVE,
    REQUEST,
    ;

    companion object {
        val ORDER: List<WalletHomeAction> = listOf(SEND, RECEIVE, REQUEST)
    }
}

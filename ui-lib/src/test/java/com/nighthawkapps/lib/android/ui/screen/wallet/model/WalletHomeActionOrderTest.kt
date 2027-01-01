package com.nighthawkapps.lib.android.ui.screen.wallet.model

import org.junit.Assert.assertEquals
import org.junit.Test

class WalletHomeActionOrderTest {
    @Test
    fun walletHomeActionsAreSendReceiveRequest() {
        assertEquals(
            listOf(
                WalletHomeAction.SEND,
                WalletHomeAction.RECEIVE,
                WalletHomeAction.REQUEST,
            ),
            WalletHomeAction.ORDER,
        )
    }
}

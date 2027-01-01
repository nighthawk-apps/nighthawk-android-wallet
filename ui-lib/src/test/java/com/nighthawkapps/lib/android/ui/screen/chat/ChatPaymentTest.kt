package com.nighthawkapps.lib.android.ui.screen.chat

import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSyncStatus
import com.nighthawkapps.lib.android.ui.fixture.WalletSnapshotFixture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatPaymentTest {
    @Test
    fun receipt_suppressedForOmr4WalletFrameContacts() {
        val payment =
            ChatPayment(
                address = "drk1recipient",
                contact = "Alice",
                supportsWalletFrames = true,
            )
        assertTrue(payment.matchesTransfer(recipient = "drk1recipient", isDrk = true))
        assertFalse(payment.matchesTransfer(recipient = "drk1other", isDrk = true))
        assertFalse(payment.matchesTransfer(recipient = "drk1recipient", isDrk = false))
        assertNull(
            payment.receipt(
                recipient = "drk1recipient",
                amount = "1.0",
                memo = null,
                isDrk = true,
                txId = "tx1",
            ),
        )
    }

    @Test
    fun receipt_returnedForLegacyContacts() {
        val payment =
            ChatPayment(
                address = "drk1recipient",
                contact = "Bob",
                supportsWalletFrames = false,
            )
        val receipt =
            payment.receipt(
                recipient = "drk1recipient",
                amount = "2.5",
                memo = "hi",
                isDrk = true,
                txId = "tx2",
            )
        assertNotNull(receipt)
        assertEquals("tx2", receipt?.txId)
        assertEquals("2.5", receipt?.amount)
        assertEquals("drk1recipient", receipt?.address)
        assertEquals("hi", receipt?.memo)
    }

    @Test
    fun walletSnapshot_detectsOverflowAtBlockZeroAndHalts() {
        val overflowAtZero =
            WalletSnapshotFixture
                .new(
                    status = DarkfiSyncStatus.ERROR,
                ).copy(
                    fallbackReason = "OMR_WINDOW_OVERFLOW",
                    omrOverflowHeight = 0L,
                )
        assertTrue(overflowAtZero.isOmrWindowOverflow)
        assertTrue(overflowAtZero.isOmrHalted)
        assertEquals(0L, overflowAtZero.omrOverflowHeight)

        val reorg =
            WalletSnapshotFixture
                .new(
                    status = DarkfiSyncStatus.ERROR,
                ).copy(fallbackReason = "Reorg")
        assertFalse(reorg.isOmrHalted)
        assertFalse(reorg.isOmrWindowOverflow)

        val none =
            WalletSnapshotFixture
                .new(
                    status = DarkfiSyncStatus.ERROR,
                ).copy(fallbackReason = "NONE")
        assertFalse(none.isOmrHalted)
    }
}

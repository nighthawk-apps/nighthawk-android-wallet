package com.nighthawkapps.lib.android.ui.screen.chat

import com.nighthawkapps.lib.android.sdk.chat.ChatReceiptPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatPaymentTest {
    private val payment = ChatPayment(address = "theirAddress", contact = "bob")

    private fun receipt(
        recipient: String = "theirAddress",
        isDrk: Boolean = true
    ) = payment.receipt(recipient, amount = "3", memo = "coffee", isDrk = isDrk, txId = "tx")

    @Test
    fun the_receipt_says_what_was_really_sent() {
        val receipt = checkNotNull(receipt())
        assertEquals(ChatReceiptPhase.Broadcasted, receipt.phase)
        assertEquals("3", receipt.amount)
        assertEquals("theirAddress", receipt.address)
        assertEquals("coffee", receipt.memo)
        assertEquals("tx", receipt.txId)
    }

    @Test
    fun another_payment_gives_no_receipt() {
        assertNull(receipt(recipient = "someoneElse"))
        assertNull(receipt(isDrk = false))
    }
}

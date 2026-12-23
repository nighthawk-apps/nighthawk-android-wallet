package com.nighthawkapps.lib.android.ui.screen.chat

import com.nighthawkapps.lib.android.sdk.chat.ChatReceipt
import com.nighthawkapps.lib.android.sdk.chat.ChatReceiptPhase
import java.util.UUID

/** Set while Send is open for a private chat: who gets a receipt, and for which address. */
data class ChatPayment(
    val address: String,
    val contact: String,
) {
    /** What was really sent. Null when it went to another recipient or in another token. */
    fun receipt(
        recipient: String,
        amount: String,
        memo: String?,
        isDrk: Boolean,
        txId: String,
    ): ChatReceipt? {
        if (!isDrk || recipient.trim() != address) return null
        return ChatReceipt(
            id = UUID.randomUUID().toString(),
            phase = ChatReceiptPhase.Broadcasted,
            amount = amount,
            address = address,
            memo = memo,
            txId = txId,
        )
    }
}

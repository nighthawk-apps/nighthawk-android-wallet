package com.nighthawkapps.lib.android.ui.screen.chat

import com.nighthawkapps.lib.android.sdk.chat.ChatReceipt
import com.nighthawkapps.lib.android.sdk.chat.ChatReceiptPhase
import java.util.UUID

/** Set while Send is open for a private chat: who gets a payment notice or legacy receipt. */
data class ChatPayment(
    val address: String,
    val contact: String,
    val supportsWalletFrames: Boolean = false,
) {
    /** True when this transfer pays the exact DRK request that opened Send from chat. */
    fun matchesTransfer(
        recipient: String,
        isDrk: Boolean,
    ): Boolean = isDrk && recipient.trim() == address

    /** Legacy `nh-receipt:v1` payload for non-`omr4` contacts; null for `omr4` or mismatched transfers. */
    fun receipt(
        recipient: String,
        amount: String,
        memo: String?,
        isDrk: Boolean,
        txId: String,
    ): ChatReceipt? {
        if (supportsWalletFrames || !matchesTransfer(recipient = recipient, isDrk = isDrk)) return null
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

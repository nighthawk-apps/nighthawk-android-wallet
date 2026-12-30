package com.nighthawkapps.lib.android.sdk.wallet

import com.nighthawkapps.lib.uniffi.blackhawk.PaymentNotice
import com.nighthawkapps.lib.uniffi.blackhawk.PaymentNoticeStatus

/** Prefix used by `blackhawk` for history rows discovered only via an `NHPAY1:` chat notice. */
const val NOTICE_TX_PREFIX: String = "notice:"

/** True when [rawId] is a local payment-notice row id rather than an on-chain DarkFi tx hash. */
fun isNoticeTransactionId(rawId: String): Boolean = rawId.trim().startsWith(NOTICE_TX_PREFIX)

/** Local verification state of an `NHPAY1:` payment notice. */
enum class DarkfiPaymentNoticeStatus {
    SENT,
    PENDING,
    MAYBE_MISSED,
    VERIFIED,
    EXPIRED;

    companion object {
        fun fromRust(status: PaymentNoticeStatus): DarkfiPaymentNoticeStatus =
            when (status.name.uppercase().replace("_", "")) {
                "SENT" -> SENT
                "PENDING" -> PENDING
                "MAYBEMISSED" -> MAYBE_MISSED
                "VERIFIED" -> VERIFIED
                "EXPIRED" -> EXPIRED
                else -> EXPIRED
            }
    }
}

/**
 * Decoded `NHPAY1:` payment notice resolved purely against local wallet state.
 * [claimedTxHash] is an unverified sender claim and must never be shown as verified.
 */
data class DarkfiPaymentNotice(
    val isOutgoing: Boolean,
    val valueAtomic: Long,
    val tokenId: String,
    val tokenLabel: String?,
    val recipientAddress: String,
    val claimedTxHash: String,
    val status: DarkfiPaymentNoticeStatus,
    val verifiedHeight: Long?,
) {
    companion object {
        fun fromRust(notice: PaymentNotice): DarkfiPaymentNotice =
            DarkfiPaymentNotice(
                isOutgoing = notice.isOutgoing,
                valueAtomic = notice.valueAtomic.coerceAtMost(Long.MAX_VALUE.toULong()).toLong(),
                tokenId = notice.tokenId,
                tokenLabel = notice.tokenLabel,
                recipientAddress = notice.recipientAddress,
                claimedTxHash = notice.claimedTxHash,
                status = DarkfiPaymentNoticeStatus.fromRust(notice.status),
                verifiedHeight = notice.verifiedHeight?.toLong(),
            )
    }
}

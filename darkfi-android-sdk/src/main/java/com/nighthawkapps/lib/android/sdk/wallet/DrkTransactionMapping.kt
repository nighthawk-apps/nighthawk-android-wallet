package com.nighthawkapps.lib.android.sdk.wallet

import com.nighthawkapps.lib.uniffi.blackhawk.DrkTransactionRecord
import java.util.concurrent.TimeUnit

internal object DrkTransactionMapping {
    private val MAX_SECONDS = TimeUnit.MILLISECONDS.toSeconds(Long.MAX_VALUE)

    fun overview(record: DrkTransactionRecord): DarkfiTransactionOverview =
        DarkfiTransactionOverview(
            rawId = record.txHash,
            minedHeight = record.blockHeight.takeIf { it >= 0L },
            timestampEpochMillis =
                record.timestampUnix
                    ?.takeIf { it <= MAX_SECONDS.toULong() }
                    ?.let { TimeUnit.SECONDS.toMillis(it.toLong()) },
            totalFeeAtomic = record.feeAtomic,
            isSentTransaction = record.isSent,
            netValueAtomic = record.netValueAtomic,
            contractSummary = record.contractSummary,
            recipientAddress = record.recipientAddress,
            syncMethod = DarkfiSyncMethod.fromRust(record.syncMethod),
            // "Reverted" is not it: after a reorg the next blocks hold the payment again.
            isFailed = record.status == "Failed",
        )

    fun overviews(records: List<DrkTransactionRecord>): List<DarkfiTransactionOverview> = records.map(::overview)
}

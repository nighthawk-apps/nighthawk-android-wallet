package com.nighthawkapps.lib.android.sdk.wallet

import com.nighthawkapps.lib.uniffi.blackhawk.DrkTransactionRecord
import com.nighthawkapps.lib.uniffi.blackhawk.SyncMethod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DrkTransactionMappingTest {
    @Test
    fun maps_mined_and_pending_rows() {
        val pending =
            DrkTransactionMapping.overview(
                DrkTransactionRecord(
                    txHash = "abc",
                    status = "Broadcasted",
                    blockHeight = -1L,
                    timestampUnix = null,
                    feeAtomic = 0L,
                    isSent = true,
                    netValueAtomic = 0L,
                    contractSummary = "Money: Transfer",
                    recipientAddress = "drk1recipient",
                    syncMethod = SyncMethod.UNKNOWN,
                ),
            )
        assertEquals("abc", pending.rawId)
        assertNull(pending.minedHeight)
        assertNull(pending.timestampEpochMillis)
        assertEquals(true, pending.isSentTransaction)

        val mined =
            DrkTransactionMapping.overview(
                DrkTransactionRecord(
                    txHash = "def",
                    status = "Confirmed",
                    blockHeight = 42L,
                    timestampUnix = 1_766_000_000uL,
                    feeAtomic = 5L,
                    isSent = false,
                    netValueAtomic = 100L,
                    contractSummary = "Money: Transfer",
                    recipientAddress = null,
                    syncMethod = SyncMethod.UNIF_OMR,
                ),
            )
        assertEquals(42L, mined.minedHeight)
        assertEquals(1_766_000_000_000L, mined.timestampEpochMillis)
        assertEquals(5L, mined.totalFeeAtomic)
        assertEquals(100L, mined.netValueAtomic)
        assertEquals("Money: Transfer", mined.contractSummary)
        assertEquals("drk1recipient", pending.recipientAddress)
    }

    @Test
    fun only_a_lost_send_is_failed() {
        val failed =
            listOf("PendingBroadcast", "Broadcasted", "Reverted", "Confirmed", "Failed").filter { status ->
                DrkTransactionMapping
                    .overview(
                        DrkTransactionRecord(
                            txHash = "abc",
                            status = status,
                            blockHeight = -1L,
                            timestampUnix = null,
                            feeAtomic = 0L,
                            isSent = true,
                            netValueAtomic = 0L,
                            contractSummary = "Money: Transfer",
                            recipientAddress = null,
                            syncMethod = SyncMethod.UNKNOWN,
                        ),
                    ).isFailed
            }
        assertEquals(listOf("Failed"), failed)
    }
}

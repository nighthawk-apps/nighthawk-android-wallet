package com.nighthawkapps.lib.android.ui.screen.home.model

import com.nighthawkapps.lib.android.sdk.wallet.DarkfiClueKeyStatus
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiPercent
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiProcessorInfo
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSyncMethod
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSyncStatus
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSyncType
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiWalletError

data class WalletSnapshot(
    val status: DarkfiSyncStatus,
    val processorInfo: DarkfiProcessorInfo,
    val confirmedBalanceAtomic: Long,
    val progress: DarkfiPercent,
    val walletError: DarkfiWalletError?,
    /** Current sync state phase — OMR, trial decryption, fallback, etc. */
    val syncType: DarkfiSyncType = DarkfiSyncType.IDLE,
    /** Canonical retrieval method live on the wire (UnifOMR v4 or trial decryption). */
    val syncMethod: DarkfiSyncMethod = DarkfiSyncMethod.UNKNOWN,
    /** Human-readable sync status for the home screen (e.g. "Syncing block 42 of 1000"). */
    val syncStatusMessage: String = "",
    /** Human-readable sync type label for the home screen (e.g. "OMR", "Trial decryption"). */
    val syncTypeMessage: String = "",
    /** Whether OMR is available on the connected lightwallet server. */
    val omrAvailable: Boolean = false,
    /** Reason UnifOMR v4 halted. */
    val fallbackReason: String = "",
    /** User-facing message explaining the halt. Empty when running normally. */
    val fallbackUserMessage: String = "",
    /** First block that UnifOMR v4 could not read on `OmrWindowOverflow` (may be `0L`). */
    val omrOverflowHeight: Long? = null,
    /** Whether senders can find this wallet's clue keys on the server. */
    val clueKeyStatus: DarkfiClueKeyStatus = DarkfiClueKeyStatus.UNKNOWN,
) {
    val isSendEnabled: Boolean get() = confirmedBalanceAtomic > 0L

    val isOmrWindowOverflow: Boolean
        get() = fallbackReason.replace("_", "").equals("OmrWindowOverflow", ignoreCase = true)

    val isOmrHalted: Boolean
        get() =
            status == DarkfiSyncStatus.ERROR &&
                fallbackReason.isNotBlank() &&
                !fallbackReason.equals("None", ignoreCase = true) &&
                !fallbackReason.equals("Reorg", ignoreCase = true)
}

fun WalletSnapshot.canSpend(amountAtomic: Long): Boolean = spendableBalanceAtomic() >= amountAtomic

fun WalletSnapshot.totalBalanceAtomic(): Long = confirmedBalanceAtomic

fun WalletSnapshot.spendableBalanceAtomic(): Long = confirmedBalanceAtomic

fun WalletSnapshot.pendingBalanceAtomic(): Long = 0L

fun WalletSnapshot.hasPendingBalance(): Boolean = pendingBalanceAtomic() > 0L

@Suppress("unused")
fun WalletSnapshot.changePendingBalance(): Long = 0L

@Suppress("unused")
fun WalletSnapshot.valuePendingBalance(): Long = 0L

fun WalletSnapshot.hasChangePending(): Boolean = false

fun WalletSnapshot.hasValuePending(): Boolean = false

package com.nighthawkapps.lib.android.ui.screen.home.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.AlertDialog
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.WalletRecovery

/**
 * Explains that the wallet cannot be opened, and asks a second time before [onConfirm]. Closing
 * it changes nothing, and it comes back when the app is unlocked or started again.
 */
@Composable
internal fun WalletRecoveryDialog(
    state: WalletRecovery.State,
    onConfirm: () -> Unit,
) {
    var isDismissed by remember { mutableStateOf(false) }
    var isConfirming by remember { mutableStateOf(false) }
    val isShown = state == WalletRecovery.State.Offered || state == WalletRecovery.State.Failed
    if (!isShown || isDismissed) return

    if (isConfirming) {
        AlertDialog(
            title = stringResource(R.string.wallet_recovery_confirm_title),
            desc = stringResource(R.string.wallet_recovery_confirm_body),
            confirmText = stringResource(R.string.wallet_recovery_confirm),
            dismissText = stringResource(R.string.ns_cancel),
            onConfirm = {
                isConfirming = false
                onConfirm()
            },
            onDismiss = { isConfirming = false },
        )
    } else {
        val isFailed = state == WalletRecovery.State.Failed
        AlertDialog(
            title = stringResource(R.string.wallet_recovery_title),
            desc = stringResource(if (isFailed) R.string.wallet_recovery_failed else R.string.wallet_recovery_body),
            confirmText = stringResource(R.string.wallet_recovery_continue),
            dismissText = stringResource(R.string.ns_close),
            onConfirm = { isConfirming = true },
            onDismiss = { isDismissed = true },
        )
    }
}

package com.nighthawkapps.lib.android.ui.screen.home.view

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiTransactionOverview
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.AlertDialog

/** Tells the user that a send never reached a block. */
@Composable
internal fun FailedSendDialog(
    transaction: DarkfiTransactionOverview,
    onDismiss: () -> Unit,
) {
    // A vote or another DAO transaction is no payment.
    val isPayment = transaction.contractSummary.contains("Transfer")
    AlertDialog(
        title = stringResource(if (isPayment) R.string.ns_chat_receipt_failed else R.string.ns_dao_failed_title),
        desc =
            listOfNotNull(
                stringResource(R.string.ns_dao_failed_hint),
                transaction.recipientAddress?.takeIf { it.isNotBlank() },
            ).joinToString("\n\n"),
        confirmText = stringResource(R.string.ns_close),
        dismissText = "",
        onConfirm = onDismiss,
        onDismiss = onDismiss,
    )
}

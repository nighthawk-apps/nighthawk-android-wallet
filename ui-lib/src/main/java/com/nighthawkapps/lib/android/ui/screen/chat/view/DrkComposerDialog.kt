package com.nighthawkapps.lib.android.ui.screen.chat.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.global.DeepLinkUtil
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiPaymentMemo
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.typedDecimal

/**
 * Ask for DRK in the chat, or pay some. A button works only when a payment link can be made from
 * what is typed, so a mistyped amount cannot turn into a request without one.
 */
@Composable
internal fun DrkComposerDialog(
    receiveAddress: String,
    payToAddress: String,
    onRequest: (uri: String) -> Unit,
    onSend: (DrkPayment, uri: String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var amount by remember { mutableStateOf("") }
    var memo by remember { mutableStateOf("") }
    var address by remember(payToAddress) { mutableStateOf(payToAddress) }
    val isMemoTooLong = DarkfiPaymentMemo.utf8Size(memo.trim()) > DarkfiPaymentMemo.MAX_BYTES

    fun link(
        to: String,
        text: String?
    ) = if (isMemoTooLong) null else DeepLinkUtil.buildPaymentRequestUri(to, amount, text)

    @Composable
    fun SendButton(
        label: Int,
        defaultMemo: String?
    ) {
        val payment = DrkPayment(address.trim(), amount.trim(), memo.trim().ifBlank { defaultMemo })
        val uri = link(payment.address, payment.memo)
        TextButton(onClick = { uri?.let { onSend(payment, it) } }, enabled = uri != null) {
            Text(stringResource(label))
        }
    }

    AlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ns_chat_send_drk)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it.typedDecimal() },
                    label = { Text(stringResource(R.string.ns_request_amount_hint)) },
                    isError = amount.isNotBlank() && link(receiveAddress, null) == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = memo,
                    onValueChange = { memo = it },
                    label = { Text(stringResource(R.string.ns_request_memo_hint)) },
                    isError = isMemoTooLong,
                    singleLine = true,
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(stringResource(R.string.ns_chat_drk_address)) },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            val uri = link(receiveAddress, memo)
            TextButton(onClick = { uri?.let(onRequest) }, enabled = uri != null) {
                Text(stringResource(R.string.ns_chat_attach_request))
            }
            SendButton(R.string.ns_chat_send, defaultMemo = null)
            SendButton(R.string.ns_chat_tip, defaultMemo = "Tip")
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.ns_cancel))
            }
        },
    )
}

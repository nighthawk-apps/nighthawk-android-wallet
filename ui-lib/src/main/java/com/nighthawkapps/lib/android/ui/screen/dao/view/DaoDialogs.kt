package com.nighthawkapps.lib.android.ui.screen.dao.view

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.SecureScreen
import com.nighthawkapps.lib.android.ui.design.component.AlertDialog
import com.nighthawkapps.lib.android.ui.design.component.BodySmall
import com.nighthawkapps.lib.android.ui.design.component.OutlinedTextField
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.screen.dao.model.positiveDaoAmount
import com.nighthawkapps.lib.android.ui.screen.receive.util.AndroidQrCodeImageGenerator
import com.nighthawkapps.lib.android.ui.screen.receive.util.JvmQrCodeGenerator

@Composable
private fun DaoField(
    value: String,
    onValue: (String) -> Unit,
    label: String,
    numeric: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun ImportDaoDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var toml by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ns_dao_import)) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                DaoField(name, { name = it }, stringResource(R.string.ns_dao_name))
                OutlinedTextField(
                    value = toml,
                    onValueChange = { toml = it },
                    label = { Text(stringResource(R.string.ns_dao_import_toml)) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                )
                Spacer(modifier = Modifier.height(8.dp))
                DaoHint(stringResource(R.string.ns_dao_import_hint))
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(name, toml) },
                enabled = name.isNotBlank() && toml.isNotBlank() && !busy,
            ) { Text(stringResource(R.string.ns_dao_import)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ns_dao_cancel)) } },
    )
}

/** New governance token: short name, first supply, and who receives it. */
@Composable
internal fun CreateTokenDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String?, String, String) -> Unit,
) {
    var alias by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var recipient by remember { mutableStateOf("") }
    val ready = alias.trim().length <= MAX_ALIAS && positiveDaoAmount(amount) != null && recipient.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ns_dao_create_token)) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                DaoField(alias, { alias = it.uppercase() }, stringResource(R.string.ns_dao_token_alias))
                DaoField(amount, { amount = it }, stringResource(R.string.ns_dao_amount), numeric = true)
                DaoField(recipient, { recipient = it }, stringResource(R.string.ns_dao_recipient))
                Spacer(modifier = Modifier.height(8.dp))
                DaoHint(stringResource(R.string.ns_dao_issue_hint))
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(alias.trim().ifEmpty { null }, amount, recipient) },
                enabled = ready && !busy,
            ) { Text(stringResource(R.string.ns_dao_create_token)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ns_dao_cancel)) } },
    )
}

@Composable
internal fun IssueMoreDialog(
    tokenLabel: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, String) -> Unit,
) {
    var amount by remember { mutableStateOf("") }
    var recipient by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${stringResource(R.string.ns_dao_issue_more)} · $tokenLabel") },
        text = {
            Column {
                DaoField(amount, { amount = it }, stringResource(R.string.ns_dao_amount), numeric = true)
                DaoField(recipient, { recipient = it }, stringResource(R.string.ns_dao_recipient))
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(amount, recipient) },
                enabled = positiveDaoAmount(amount) != null && recipient.isNotBlank() && !busy,
            ) { Text(stringResource(R.string.ns_dao_issue_more)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ns_dao_cancel)) } },
    )
}

@Composable
internal fun FreezeSupplyDialog(
    tokenLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ns_dao_freeze_title)) },
        text = { Text(stringResource(R.string.ns_dao_freeze_message, tokenLabel)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.ns_dao_freeze_supply), color = WalletTheme.colors.dangerous)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ns_dao_cancel)) } },
    )
}

@Composable
internal fun RoleExportDialog(
    payload: String,
    onDismiss: () -> Unit,
) {
    SecureScreen()
    val qr =
        remember(payload) {
            runCatching {
                AndroidQrCodeImageGenerator.generate(
                    JvmQrCodeGenerator.generate(payload, ROLE_QR_SIZE),
                    ROLE_QR_SIZE,
                )
            }.getOrNull()
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ns_dao_role_export_title)) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (qr != null) {
                    Image(
                        bitmap = qr,
                        contentDescription = stringResource(R.string.ns_dao_role_qr),
                        modifier = Modifier.size(ROLE_QR_SIZE.dp),
                    )
                } else {
                    Text(stringResource(R.string.ns_dao_qr_failed))
                }
                Spacer(modifier = Modifier.height(8.dp))
                DaoHint(stringResource(R.string.ns_dao_role_export_hint))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ns_dao_close)) }
        },
    )
}

private const val ROLE_QR_SIZE = 240
private const val MAX_ALIAS = 5

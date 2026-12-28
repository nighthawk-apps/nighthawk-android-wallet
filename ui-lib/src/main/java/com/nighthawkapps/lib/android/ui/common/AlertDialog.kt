package com.nighthawkapps.lib.android.ui.common

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.nighthawkapps.lib.android.ui.design.component.AlertDialog
import com.nighthawkapps.lib.android.ui.design.component.Body
import com.nighthawkapps.lib.android.ui.design.component.BodyMedium
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme

@Preview
@Composable
fun AlertDialogPreview() {
    WalletTheme(darkTheme = false) {
        Surface {
            AlertDialog(title = "Dialog Title", desc = "Description for Dialog", confirmText = "OK", dismissText = "Cancel")
        }
    }
}

@Composable
fun AlertDialog(
    title: String,
    desc: String,
    confirmText: String,
    dismissText: String,
    onConfirm: () -> Unit = {},
    onDismiss: () -> Unit = {},
    // Back and outside taps act like the dismiss button.
    onDismissRequest: () -> Unit = onDismiss,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Body(text = title, color = MaterialTheme.colorScheme.onBackground)
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm
            ) {
                Text(confirmText)
            }
        },
        dismissButton = {
            if (dismissText.isNotBlank()) {
                TextButton(
                    onClick = onDismiss
                ) {
                    Text(dismissText)
                }
            }
        },
        text = {
            // With large text a long description pushed the buttons off the screen.
            BodyMedium(
                text = desc,
                modifier = Modifier.verticalScroll(rememberScrollState()),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    )
}

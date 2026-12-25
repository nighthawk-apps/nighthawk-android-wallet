package com.nighthawkapps.lib.android.ui.pdf

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.customColors
import com.nighthawkapps.lib.android.ui.design.component.Body
import com.nighthawkapps.lib.android.ui.design.component.BodyMedium
import com.nighthawkapps.lib.android.ui.design.component.OutlinedButton
import com.nighthawkapps.lib.android.ui.design.component.OutlinedTextField
import com.nighthawkapps.lib.android.ui.design.component.PrimaryButton
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.sketchBox
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme

@Preview
@Composable
fun EncryptedPdfDialogPreview() {
    WalletTheme(darkTheme = false) {
        Surface {
            EncryptedPdfDialog(onDismissRequest = {}) {}
        }
    }
}

@Composable
fun EncryptedPdfDialog(
    onDismissRequest: () -> Unit,
    onExportPdf: (password: String) -> Unit
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties =
            DialogProperties(
                dismissOnClickOutside = false,
                securePolicy = SecureFlagPolicy.SecureOn
            )
    ) {
        val sketch = LocalSketch.current
        val ground = MaterialTheme.colorScheme.background
        Box {
            Column(
                modifier =
                    Modifier
                        .requiredWidth(LocalConfiguration.current.screenWidthDp.dp * 0.96f)
                        .then(
                            if (sketch == null) {
                                Modifier.background(color = ground)
                            } else {
                                Modifier.sketchBox(
                                    sketch = sketch,
                                    line = MaterialTheme.colorScheme.outline,
                                    under = ground,
                                    corner = 14.dp,
                                )
                            },
                        ).padding(16.dp),
                verticalArrangement = Arrangement.Center
            ) {
                var password by remember { mutableStateOf("") }
                var passwordVisible by remember { mutableStateOf(false) }
                Body(text = stringResource(id = R.string.ns_export_as_pdf))
                Spacer(modifier = Modifier.height(8.dp))
                BodyMedium(text = stringResource(id = R.string.ns_pdf_dialog_sub_heading))
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                    label = {
                        BodyMedium(text = stringResource(id = R.string.ns_please_enter_password))
                    },
                    colors = TextFieldDefaults.customColors(),
                    keyboardOptions =
                        KeyboardOptions.Default.copy(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false,
                        ),
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        val image =
                            if (passwordVisible) {
                                Icons.Filled.Visibility
                            } else {
                                Icons.Filled.VisibilityOff
                            }

                        val descriptionRes =
                            if (passwordVisible) R.string.ns_password_hide else R.string.ns_password_show
                        val description = stringResource(descriptionRes)

                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(imageVector = image, description)
                        }
                    }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { onDismissRequest.invoke() },
                        modifier =
                            Modifier
                                .sizeIn(
                                    minWidth = dimensionResource(id = R.dimen.button_min_width),
                                    minHeight = dimensionResource(id = R.dimen.button_height)
                                ),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(width = 1.dp, color = MaterialTheme.colorScheme.primary)
                    ) {
                        BodyMedium(text = stringResource(id = R.string.ns_cancel).uppercase())
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    PrimaryButton(
                        onClick = { onExportPdf(password) },
                        text = stringResource(id = R.string.ns_export_pdf).uppercase(),
                        modifier =
                            Modifier
                                .sizeIn(
                                    minWidth = dimensionResource(id = R.dimen.button_min_width),
                                    minHeight = dimensionResource(id = R.dimen.button_height)
                                ),
                        enabled = password.isNotBlank()
                    )
                }
            }
        }
    }
}

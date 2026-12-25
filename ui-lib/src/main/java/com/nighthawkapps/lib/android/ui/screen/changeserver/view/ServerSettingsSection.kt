@file:Suppress("MaxLineLength")

package com.nighthawkapps.lib.android.ui.screen.changeserver.view

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.global.AppDaemonCoordinator
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiEndpoint
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiNetwork
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.daemon.DarkfiRestartConnectionDialog
import com.nighthawkapps.lib.android.ui.design.component.BodyMedium
import com.nighthawkapps.lib.android.ui.design.component.MaxWidthHorizontalDivider
import com.nighthawkapps.lib.android.ui.design.component.OutlinedTextField
import com.nighthawkapps.lib.android.ui.design.component.PrimaryButton
import com.nighthawkapps.lib.android.ui.design.component.RadioButton
import com.nighthawkapps.lib.android.ui.design.component.Switch
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.screen.changeserver.model.CUSTOM_DARKFI_ENDPOINT_LABEL
import com.nighthawkapps.lib.android.ui.screen.changeserver.model.DarkfiEndpointCatalog
import com.nighthawkapps.lib.android.ui.screen.changeserver.model.DarkfiEndpointPreset
import com.nighthawkapps.lib.android.ui.screen.changeserver.model.validateDarkfiRpcHostPort
import kotlinx.collections.immutable.ImmutableList

@Preview
@Composable
private fun ServerSettingsSectionPreview() {
    WalletTheme(darkTheme = false) {
        Surface {
            ServerSettingsSection(
                presetOptionList = DarkfiEndpointCatalog.presets(DarkfiNetwork.Testnet),
                selectedPreset = DarkfiEndpointCatalog.defaultPreset(DarkfiNetwork.Testnet),
                onPresetSelect = {},
            )
        }
    }
}

/** Network → Server: the lightwalletd endpoint the wallet syncs from. */
@Composable
internal fun ServerSettingsSection(
    presetOptionList: ImmutableList<DarkfiEndpointPreset>,
    selectedPreset: DarkfiEndpointPreset?,
    onPresetSelect: (DarkfiEndpointPreset?) -> Unit,
) {
    val localPresetSelected = remember(selectedPreset) { mutableStateOf(selectedPreset) }
    val isCustomOptionSelected by remember(localPresetSelected) {
        derivedStateOf {
            localPresetSelected.value?.label == CUSTOM_DARKFI_ENDPOINT_LABEL
        }
    }
    var customDraft by remember(isCustomOptionSelected) {
        mutableStateOf(
            if (isCustomOptionSelected) CustomServerDraft.from(localPresetSelected.value) else CustomServerDraft(),
        )
    }
    var presetToConfirm by remember { mutableStateOf<DarkfiEndpointPreset?>(null) }
    var showCustomError by remember(customDraft, isCustomOptionSelected) { mutableStateOf(false) }

    Twig.info {
        "selectedPreset=$selectedPreset local=${localPresetSelected.value} custom=$isCustomOptionSelected"
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        ServerSectionHeading()
        presetOptionList.forEach { preset ->
            ServerOptionRow(
                label = preset.label,
                selected = localPresetSelected.value == preset,
                onClick = { localPresetSelected.value = preset },
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        MaxWidthHorizontalDivider()
        Spacer(modifier = Modifier.height(12.dp))
        ServerOptionRow(
            label = CUSTOM_DARKFI_ENDPOINT_LABEL,
            selected = isCustomOptionSelected,
            onClick = { localPresetSelected.value = DarkfiEndpointCatalog.incompleteCustom() },
        )
        AnimatedVisibility(visible = isCustomOptionSelected) {
            CustomServerFields(
                draft = customDraft,
                isInvalid = showCustomError,
                onDraftChange = { customDraft = it },
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        PrimaryButton(
            onClick = {
                presetToConfirm = presetToSave(base = localPresetSelected.value, draft = customDraft)
                showCustomError = isCustomOptionSelected && presetToConfirm == null
            },
            text = stringResource(id = R.string.ns_network_server_save),
            modifier = Modifier.fillMaxWidth(),
        )
        presetToConfirm?.let { preset ->
            DarkfiRestartConnectionDialog(
                onConfirm = {
                    presetToConfirm = null
                    localPresetSelected.value = preset
                    onPresetSelect(preset)
                    AppDaemonCoordinator.get().restartConnection()
                },
                onDismiss = { presetToConfirm = null },
            )
        }
    }
}

private const val HOST_FIELD_WEIGHT = 0.6f
private const val PORT_FIELD_WEIGHT = 0.4f

/** Host, port, and TLS typed for a custom server, before they are saved. */
private data class CustomServerDraft(
    val host: String = "",
    val port: String = "",
    val useTls: Boolean = true,
) {
    companion object {
        fun from(preset: DarkfiEndpointPreset?): CustomServerDraft =
            if (preset == null || preset.isIncompleteCustom) {
                CustomServerDraft()
            } else {
                CustomServerDraft(
                    host = preset.endpoint.host,
                    port = preset.endpoint.port.toString(),
                    useTls = preset.endpoint.isTls,
                )
            }
    }
}

/** The preset to save: the selected one, or the custom endpoint when its host and port are valid. */
private fun presetToSave(
    base: DarkfiEndpointPreset?,
    draft: CustomServerDraft,
): DarkfiEndpointPreset? {
    if (base?.label != CUSTOM_DARKFI_ENDPOINT_LABEL) return base
    return if (validateDarkfiRpcHostPort(draft.host, draft.port)) {
        DarkfiEndpointPreset(
            label = CUSTOM_DARKFI_ENDPOINT_LABEL,
            endpoint = DarkfiEndpoint(host = draft.host.trim(), port = draft.port.toInt(), isTls = draft.useTls),
        )
    } else {
        null
    }
}

@Composable
private fun ServerSectionHeading() {
    Column {
        Text(
            text = stringResource(id = R.string.ns_network_server_section),
            style = MaterialTheme.typography.titleSmall,
        )
        Spacer(modifier = Modifier.height(4.dp))
        BodyMedium(
            text = stringResource(id = R.string.ns_change_server_body),
            color = WalletTheme.colors.secondaryTitleText,
        )
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun ServerOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
                .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(modifier = Modifier.width(12.dp))
        BodyMedium(text = label)
    }
}

@Composable
private fun CustomServerFields(
    draft: CustomServerDraft,
    isInvalid: Boolean,
    onDraftChange: (CustomServerDraft) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            OutlinedTextField(
                value = draft.host,
                onValueChange = { onDraftChange(draft.copy(host = it)) },
                placeholder = {
                    BodyMedium(
                        text = stringResource(id = R.string.ns_host),
                        color = WalletTheme.colors.secondaryTitleText,
                    )
                },
                isError = isInvalid,
                keyboardOptions =
                    KeyboardOptions.Default.copy(
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next,
                    ),
                singleLine = true,
                modifier = Modifier.weight(HOST_FIELD_WEIGHT),
            )
            Spacer(modifier = Modifier.width(10.dp))
            OutlinedTextField(
                value = draft.port,
                onValueChange = { onDraftChange(draft.copy(port = it)) },
                placeholder = {
                    BodyMedium(
                        text = stringResource(id = R.string.ns_port),
                        color = WalletTheme.colors.secondaryTitleText,
                    )
                },
                keyboardOptions =
                    KeyboardOptions.Default.copy(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                isError = isInvalid,
                singleLine = true,
                modifier = Modifier.weight(PORT_FIELD_WEIGHT),
            )
        }
        if (isInvalid) {
            Spacer(modifier = Modifier.height(4.dp))
            BodyMedium(
                text = stringResource(id = R.string.ns_network_server_invalid),
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BodyMedium(text = stringResource(id = R.string.ns_use_tls))
            Switch(checked = draft.useTls, onCheckedChange = { onDraftChange(draft.copy(useTls = it)) })
        }
    }
}

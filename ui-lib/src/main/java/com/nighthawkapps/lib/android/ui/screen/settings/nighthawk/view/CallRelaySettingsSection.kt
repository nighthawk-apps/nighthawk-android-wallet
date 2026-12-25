package com.nighthawkapps.lib.android.ui.screen.settings.nighthawk.view

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatPreferences
import com.nighthawkapps.lib.android.sdk.chat.call.NhCallIceConfig
import com.nighthawkapps.lib.android.sdk.chat.call.NhCallIceConfig.RelayCoverage
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.component.BodyMedium
import com.nighthawkapps.lib.android.ui.design.component.OutlinedTextField
import com.nighthawkapps.lib.android.ui.design.component.PrimaryButton
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme

/**
 * Settings → Network: optional TURN relay for 1:1 calls. Saved to [DarkfiChatPreferences.rtcIceServers], which every
 * call reads when it starts.
 */
@Composable
internal fun CallRelaySettingsSection(
    chatPrefs: DarkfiChatPreferences,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var saved by remember { mutableStateOf(chatPrefs.rtcIceServers) }
    var draft by remember { mutableStateOf(saved.joinToString("\n")) }
    val entries = NhCallIceConfig.parseServerList(draft)
    val valid = entries.all(NhCallIceConfig::isSupportedServerUri)
    val status =
        if (valid) {
            coverageText(NhCallIceConfig.relayCoverage(entries))
        } else {
            R.string.ns_chat_call_relay_invalid
        }

    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.ns_chat_call_relay_section),
            style = MaterialTheme.typography.titleSmall,
        )
        Spacer(modifier = Modifier.height(4.dp))
        BodyMedium(
            text = stringResource(R.string.ns_chat_call_relay_desc),
            color = WalletTheme.colors.secondaryTitleText,
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            label = { Text(stringResource(R.string.ns_chat_call_relay_field)) },
            placeholder = { Text(stringResource(R.string.ns_chat_call_relay_placeholder)) },
            modifier = Modifier.fillMaxWidth(),
            isError = !valid,
            maxLines = 4,
            keyboardOptions =
                KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    autoCorrectEnabled = false,
                ),
            supportingText = { Text(text = stringResource(status)) },
        )
        Spacer(modifier = Modifier.height(8.dp))
        PrimaryButton(
            enabled = valid && entries != saved,
            onClick = {
                chatPrefs.rtcIceServers = entries
                saved = entries
                draft = entries.joinToString("\n")
                val done =
                    if (entries.isEmpty()) {
                        R.string.ns_chat_call_relay_cleared
                    } else {
                        R.string.ns_chat_call_relay_saved
                    }
                Toast.makeText(context, done, Toast.LENGTH_SHORT).show()
            },
            text = stringResource(R.string.ns_chat_call_relay_save),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun coverageText(coverage: RelayCoverage): Int =
    when (coverage) {
        RelayCoverage.None -> R.string.ns_chat_call_relay_none
        RelayCoverage.StunOnly -> R.string.ns_chat_call_relay_stun_only
        RelayCoverage.DirectOnly -> R.string.ns_chat_call_relay_direct_only
        RelayCoverage.PrivacyNetworkOnly -> R.string.ns_chat_call_relay_network_only
        RelayCoverage.Both -> R.string.ns_chat_call_relay_both
    }

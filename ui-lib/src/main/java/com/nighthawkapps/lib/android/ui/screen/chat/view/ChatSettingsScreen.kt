package com.nighthawkapps.lib.android.ui.screen.chat.view

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatController
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatDefaults
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatIdentity
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatPreferences
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircCryptoManager
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircDaemonService
import com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.SecureScreen
import com.nighthawkapps.lib.android.ui.common.setSensitivePlainText
import com.nighthawkapps.lib.android.ui.design.component.NighthawkTopBar
import com.nighthawkapps.lib.android.ui.design.component.NighthawkTopBarLeading
import com.nighthawkapps.lib.android.ui.design.component.OutlinedTextField
import com.nighthawkapps.lib.android.ui.design.component.PrimaryButton
import com.nighthawkapps.lib.android.ui.design.component.Switch
import com.nighthawkapps.lib.android.ui.design.component.TitleMedium
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ChatSettingsScreen(
    controller: DarkfiChatController,
    identity: DarkfiChatIdentity,
    onBack: () -> Unit,
) {
    SecureScreen()

    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val appContext = context.applicationContext
    val chatPrefs = remember { DarkfiChatPreferences(appContext) }
    var embeddedDarkirc by remember { mutableStateOf(chatPrefs.runEmbeddedDarkirc) }
    var dagsCountText by remember { mutableStateOf(chatPrefs.darkircDagsCount.toString()) }
    var darkircFastMode by remember { mutableStateOf(chatPrefs.darkircFastMode) }

    var nhid by remember { mutableStateOf<String?>(null) }
    var isWalletBacked by remember { mutableStateOf(false) }
    var fallbackDmPublicKey by remember { mutableStateOf<String?>(null) }
    var ircNick by remember { mutableStateOf(controller.ircNickname.ifBlank { "" }) }

    LaunchedEffect(Unit) {
        val loaded =
            withContext(Dispatchers.IO) {
                if (!identity.hasIdentity()) {
                    identity.ensureLocalUnbackedIdentity()
                }
                controller.refreshChatIdentity(identity)
                val dmPub = DarkircCryptoManager.loadShareKeypair(appContext)?.myDmChachaPublicBase58
                Triple(
                    identity.nhid(),
                    identity.isWalletBacked(),
                    dmPub,
                )
            }
        nhid = loaded.first
        isWalletBacked = loaded.second
        fallbackDmPublicKey = loaded.third
        if (ircNick.isBlank() && controller.ircNickname.isNotBlank()) {
            ircNick = controller.ircNickname
        }
    }

    fun persistDarkircRuntime(restartNode: Boolean) {
        val count =
            dagsCountText.toIntOrNull()?.coerceIn(
                DarkfiChatDefaults.MIN_DAGS_COUNT,
                DarkfiChatDefaults.MAX_DAGS_COUNT,
            ) ?: DarkfiChatDefaults.DEFAULT_DAGS_COUNT
        dagsCountText = count.toString()
        chatPrefs.darkircDagsCount = count
        chatPrefs.darkircFastMode = darkircFastMode
        scope.launch {
            controller.configureAndMaybeRestart(
                dagsCount = count,
                fastMode = darkircFastMode,
                restart = restartNode && embeddedDarkirc,
            )
        }
    }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(dimensionResource(id = R.dimen.screen_standard_margin)),
    ) {
        NighthawkTopBar(
            onLeadingClick = onBack,
            leading = NighthawkTopBarLeading.Back,
            title = stringResource(R.string.ns_chat_settings_screen_title),
            leadingContentDescription = stringResource(R.string.receive_back_content_description),
        )
        Spacer(modifier = Modifier.height(16.dp))
        TitleMedium(
            text = stringResource(R.string.ns_chat_nhid_section_title),
            modifier = Modifier.padding(bottom = 4.dp),
        )
        Text(
            text = stringResource(R.string.ns_chat_nhid_section_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = ircNick,
            onValueChange = {
                ircNick = it
                controller.ircNickname = it
            },
            label = { Text(stringResource(R.string.ns_chat_irc_nick)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = nhid.orEmpty(),
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.ns_chat_nhid_label)) },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.ns_chat_nhid_placeholder)) },
            supportingText = {
                Text(
                    text =
                        stringResource(
                            if (isWalletBacked) {
                                R.string.ns_chat_nhid_status_wallet
                            } else {
                                R.string.ns_chat_nhid_status_local
                            },
                        ),
                )
            },
        )

        Spacer(modifier = Modifier.height(12.dp))

        PrimaryButton(
            enabled = !nhid.isNullOrBlank(),
            onClick = {
                nhid?.let { clip ->
                    scope.launch {
                        clipboard.setSensitivePlainText(context, clip)
                    }
                    Toast.makeText(context, R.string.ns_copied, Toast.LENGTH_SHORT).show()
                }
            },
            text = stringResource(R.string.ns_chat_nhid_copy),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(8.dp))

        val shareCardTitle = stringResource(R.string.ns_chat_nhid_share_card)
        val contactCardUri =
            remember(nhid, ircNick, fallbackDmPublicKey) {
                identity.exportContactCard(
                    nick = ircNick.ifBlank { null },
                    dmPublicKeyFallback = fallbackDmPublicKey,
                )
            }

        PrimaryButton(
            enabled = !contactCardUri.isNullOrBlank(),
            onClick = {
                val card = contactCardUri
                if (card.isNullOrBlank()) {
                    Toast.makeText(context, R.string.ns_chat_nhid_card_unavailable, Toast.LENGTH_SHORT).show()
                    return@PrimaryButton
                }
                val share =
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, card)
                    }
                context.startActivity(Intent.createChooser(share, shareCardTitle))
            },
            text = shareCardTitle,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(24.dp))
        TitleMedium(text = stringResource(R.string.ns_chat_transport_section_title))

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text =
                stringResource(
                    when (chatPrefs.privacyNetwork) {
                        PrivacyNetwork.Nym -> R.string.ns_chat_transport_nym
                        PrivacyNetwork.Tor -> R.string.ns_chat_transport_tor
                        PrivacyNetwork.Direct -> R.string.ns_chat_transport_direct
                    },
                ),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = stringResource(R.string.ns_chat_tor_toggle_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(16.dp))
        var allowFud by remember { mutableStateOf(chatPrefs.allowFudTransfers) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.ns_chat_fud_toggle),
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = allowFud,
                onCheckedChange = { on ->
                    allowFud = on
                    chatPrefs.allowFudTransfers = on
                },
            )
        }
        Text(
            text = stringResource(R.string.ns_chat_fud_toggle_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.ns_chat_embedded_darkirc),
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = embeddedDarkirc,
                onCheckedChange = { on ->
                    embeddedDarkirc = on
                    chatPrefs.runEmbeddedDarkirc = on
                    if (on) {
                        chatPrefs.ircServerHost = "127.0.0.1"
                        controller.connectOrRetry()
                    } else {
                        DarkircDaemonService.stop(appContext)
                        controller.stop()
                    }
                },
            )
        }
        Text(
            text = stringResource(R.string.ns_chat_embedded_darkirc_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (embeddedDarkirc) {
            Spacer(modifier = Modifier.height(12.dp))
            TitleMedium(text = stringResource(R.string.ns_chat_darkirc_runtime_section))
            Text(
                text = stringResource(R.string.ns_chat_darkirc_dags_count_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = dagsCountText,
                onValueChange = { raw ->
                    if (raw.all { it.isDigit() } && raw.length <= 2) {
                        dagsCountText = raw
                    }
                },
                label = { Text(stringResource(R.string.ns_chat_darkirc_dags_count)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                keyboardActions =
                    KeyboardActions(
                        onDone = { persistDarkircRuntime(restartNode = true) },
                    ),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.ns_chat_darkirc_fast_mod),
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = darkircFastMode,
                    onCheckedChange = { on ->
                        darkircFastMode = on
                        persistDarkircRuntime(restartNode = true)
                    },
                )
            }
            Text(
                text = stringResource(R.string.ns_chat_darkirc_fast_mod_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            PrimaryButton(
                onClick = {
                    val count =
                        dagsCountText.toIntOrNull()?.coerceIn(
                            DarkfiChatDefaults.MIN_DAGS_COUNT,
                            DarkfiChatDefaults.MAX_DAGS_COUNT,
                        ) ?: DarkfiChatDefaults.DEFAULT_DAGS_COUNT
                    dagsCountText = count.toString()
                    chatPrefs.darkircDagsCount = count
                    chatPrefs.darkircFastMode = darkircFastMode
                    scope.launch {
                        val ok =
                            controller.configureAndMaybeRestart(
                                dagsCount = count,
                                fastMode = darkircFastMode,
                                restart = true,
                            )
                        val msg =
                            if (ok) {
                                R.string.ns_chat_embedded_darkirc_restart_ok
                            } else {
                                R.string.ns_chat_embedded_darkirc_restart_failed
                            }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                },
                text = stringResource(R.string.ns_chat_embedded_darkirc_restart),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        MeshSettingsSection(showOemCopy = true)

        Spacer(modifier = Modifier.height(24.dp))
        ChatE2eCryptoSettings(
            embeddedDarkircEnabled = embeddedDarkirc,
            onAddContact = { nick, cardOrKey, mySecret ->
                controller.addDmContactFromCard(nick, cardOrKey, mySecret).isSuccess
            },
            onApplied = {
                scope.launch(Dispatchers.IO) {
                    controller.refreshDmStateFromDisk()
                    controller.connectOrRetry()
                }
            },
        )

        Spacer(modifier = Modifier.height(16.dp))

        PrimaryButton(
            onClick = { controller.connectOrRetry() },
            text = stringResource(R.string.ns_chat_apply_reconnect),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(24.dp))
    }
}

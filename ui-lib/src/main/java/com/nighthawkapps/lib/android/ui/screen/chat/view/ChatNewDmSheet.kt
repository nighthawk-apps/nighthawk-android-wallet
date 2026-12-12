package com.nighthawkapps.lib.android.ui.screen.chat.view

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatController
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatIdentity
import com.nighthawkapps.lib.android.sdk.chat.NhidBridge
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircCryptoManager
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircDmPubkeyParser
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.SecureScreen
import com.nighthawkapps.lib.android.ui.common.pastePlainText
import com.nighthawkapps.lib.android.ui.common.setSensitivePlainText
import com.nighthawkapps.lib.android.ui.design.theme.StatusInk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatNewDmSheet(
    controller: DarkfiChatController,
    initialPeerPublicKey: String?,
    onDismiss: () -> Unit,
    onStarted: (contactLabel: String) -> Unit,
) {
    SecureScreen()

    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val appContext = context.applicationContext
    val hasBinary = remember { DarkircCryptoManager.hasBundledDarkirc(appContext) }
    val chatIdentity = remember { DarkfiChatIdentity(appContext) }

    val initialCard =
        remember(initialPeerPublicKey) {
            initialPeerPublicKey?.let { DarkircDmPubkeyParser.parseCard(it) }
        }
    var label by remember(initialPeerPublicKey) { mutableStateOf(initialCard?.nick.orEmpty()) }
    var theirInput by remember(initialPeerPublicKey) {
        mutableStateOf(initialPeerPublicKey.orEmpty())
    }
    var myPublic by remember { mutableStateOf("") }
    var mySecret by remember { mutableStateOf("") }
    var myNhid by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showPasteConfirm by remember { mutableStateOf(false) }

    // Auto-prepare our Nighthawk identity & DM share keypair so "My Nighthawk Card"
    // is ready immediately on first open without an extra button tap.
    LaunchedEffect(Unit) {
        val prepared =
            withContext(Dispatchers.IO) {
                if (!chatIdentity.hasIdentity()) {
                    chatIdentity.ensureLocalUnbackedIdentity()
                }
                controller.refreshChatIdentity(chatIdentity)
                val kp =
                    if (hasBinary) {
                        controller.generateEphemeralDmShareKeypair()
                    } else {
                        DarkircCryptoManager.loadShareKeypair(appContext)
                    }
                Triple(
                    kp?.myDmChachaPublicBase58.orEmpty(),
                    kp?.myDmChachaSecretBase58.orEmpty(),
                    chatIdentity.nhid(),
                )
            }
        if (myPublic.isBlank()) {
            myPublic = prepared.first
            mySecret = prepared.second
        }
        myNhid = prepared.third
    }

    val parsedCard =
        remember(theirInput) {
            if (theirInput.isBlank()) null else DarkircDmPubkeyParser.parseCard(theirInput)
        }
    val cardError =
        remember(theirInput) {
            if (theirInput.isBlank()) null else NhidBridge.diagnoseCardError(theirInput)
        }
    val peerNhId = parsedCard?.nhId
    val resolvedPeerKey = parsedCard?.publicKeyBase58?.takeIf { it.isNotBlank() }
    val canStart =
        !busy &&
            hasBinary &&
            label.trim().isNotEmpty() &&
            !label.trim().startsWith("#") &&
            resolvedPeerKey != null &&
            cardError == null

    if (showPasteConfirm) {
        AlertDialog(
            onDismissRequest = { showPasteConfirm = false },
            title = { Text(stringResource(R.string.ns_chat_dm_paste_pubkey_title)) },
            text = { Text(stringResource(R.string.ns_chat_dm_paste_pubkey_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPasteConfirm = false
                        scope.launch {
                            val clip = clipboard.pastePlainText().orEmpty().trim()
                            if (clip.isEmpty()) return@launch
                            theirInput = clip
                            DarkircDmPubkeyParser.parseCard(clip)?.let { card ->
                                val parsedNick = card.nick
                                if (label.isBlank() && !parsedNick.isNullOrBlank()) {
                                    label = parsedNick
                                }
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.ns_chat_dm_paste_clipboard))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteConfirm = false }) {
                    Text(stringResource(R.string.ns_cancel))
                }
            },
        )
    }

    val sheetContainerColor = MaterialTheme.colorScheme.surface
    val sheetContentColor = contentColorFor(sheetContainerColor)
    val isLightSurface = StatusInk.lightSurface(sheetContainerColor)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetContainerColor,
        contentColor = sheetContentColor,
    ) {
        Column(
            modifier =
                Modifier
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .padding(bottom = 32.dp),
        ) {
            Text(
                text = stringResource(R.string.ns_chat_new_dm),
                style = MaterialTheme.typography.titleMedium,
            )
            if (!hasBinary) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.ns_chat_dm_requires_embedded),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = theirInput,
                onValueChange = { raw ->
                    theirInput = raw
                    val parsed = DarkircDmPubkeyParser.parseCard(raw)
                    val parsedNick = parsed?.nick
                    if (label.isBlank() && !parsedNick.isNullOrBlank()) {
                        label = parsedNick
                    }
                },
                label = { Text(stringResource(R.string.ns_chat_dm_peer_public_or_card)) },
                isError = cardError != null,
                supportingText = {
                    when {
                        cardError != null -> {
                            Text(
                                text = cardError,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }

                        parsedCard != null && resolvedPeerKey != null -> {
                            val statusText =
                                if (parsedCard.signatureVerified) {
                                    stringResource(R.string.ns_chat_card_verified)
                                } else {
                                    stringResource(R.string.ns_chat_card_dm_key)
                                }
                            Text(
                                text = "$statusText · ${resolvedPeerKey.take(10)}…${resolvedPeerKey.takeLast(6)}",
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        else -> {
                            Text(stringResource(R.string.ns_chat_card_paste_hint))
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
                maxLines = 3,
                enabled = !busy,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { showPasteConfirm = true },
                    enabled = !busy,
                ) {
                    Text(stringResource(R.string.ns_chat_dm_paste_clipboard))
                }
                if (theirInput.isNotBlank()) {
                    TextButton(
                        onClick = { theirInput = "" },
                        enabled = !busy,
                    ) {
                        Text(stringResource(R.string.ns_chat_card_clear))
                    }
                }
            }

            if (parsedCard != null && resolvedPeerKey != null) {
                val badgeTint =
                    if (parsedCard.signatureVerified) {
                        StatusInk.success(isLightSurface)
                    } else {
                        StatusInk.warning(isLightSurface)
                    }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = contentColorFor(MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector =
                                    if (parsedCard.signatureVerified) {
                                        Icons.Filled.CheckCircle
                                    } else {
                                        Icons.Filled.Warning
                                    },
                                contentDescription = null,
                                tint = badgeTint,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text =
                                    if (parsedCard.signatureVerified) {
                                        stringResource(R.string.ns_chat_card_signature_verified)
                                    } else {
                                        stringResource(R.string.ns_chat_card_unsigned)
                                    },
                                style = MaterialTheme.typography.labelMedium,
                                color = badgeTint,
                            )
                        }
                        formatShortNhid(peerNhId)?.let { shortId ->
                            Text(
                                text = "${stringResource(R.string.ns_chat_nhid_label)}: $shortId",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (parsedCard.capabilities.isNotEmpty()) {
                            Text(
                                text =
                                    stringResource(
                                        R.string.ns_chat_card_capabilities,
                                        parsedCard.capabilities.joinToString(" · "),
                                    ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text(stringResource(R.string.ns_chat_dm_contact_label)) },
                supportingText = { Text(stringResource(R.string.ns_chat_dm_contact_label_hint)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !busy,
            )

            Spacer(modifier = Modifier.height(12.dp))
            Button(
                enabled = canStart,
                onClick = {
                    val peerKey = resolvedPeerKey ?: return@Button
                    val card = parsedCard
                    busy = true
                    scope.launch {
                        val result =
                            controller.addDmContact(
                                contactLabel = label.trim(),
                                theirPublicBase58 = peerKey,
                                generateMySecret = mySecret.isBlank(),
                                mySecretBase58 = mySecret.ifBlank { null },
                                pqPublicB64 = card.pqPublicB64,
                                nhId = card.nhId,
                                dmEpoch = card.dmEpoch,
                                capabilities = card.capabilities,
                            )
                        busy = false
                        withContext(Dispatchers.Main) {
                            if (result.isSuccess) {
                                Toast
                                    .makeText(
                                        context,
                                        R.string.ns_chat_dm_added_ok,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                onStarted(label.trim())
                                onDismiss()
                            } else {
                                Toast
                                    .makeText(
                                        context,
                                        R.string.ns_chat_dm_added_failed,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.ns_chat_dm_start))
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(12.dp))

            val myPublicLabel = stringResource(R.string.ns_chat_dm_my_public)
            val shareCardTitle = stringResource(R.string.ns_chat_nhid_share_card)
            val myCard =
                remember(myPublic, myNhid, controller.ircNickname) {
                    if (myPublic.isBlank() && myNhid.isNullOrBlank()) {
                        null
                    } else {
                        chatIdentity.exportContactCard(
                            nick = controller.ircNickname.ifBlank { null },
                            dmPublicKeyFallback = myPublic.ifBlank { null },
                        ) ?: NhidBridge.formatContactCard(
                            dmPublicKeyBase58 = myPublic.ifBlank { null },
                            nick = controller.ircNickname.ifBlank { null },
                        )
                    }
                }

            Text(
                text = stringResource(R.string.ns_chat_card_mine),
                style = MaterialTheme.typography.titleSmall,
            )
            formatShortNhid(myNhid)?.let { shortLocal ->
                Text(
                    text = shortLocal,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            if (!myCard.isNullOrBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = contentColorFor(MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = myCard,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(10.dp),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                clipboard.setSensitivePlainText(
                                    context = context,
                                    text = myCard,
                                    label = myPublicLabel,
                                )
                            }
                            Toast.makeText(context, R.string.ns_copied, Toast.LENGTH_SHORT).show()
                        },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = sheetContentColor),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(stringResource(R.string.ns_chat_card_copy))
                    }
                    OutlinedButton(
                        onClick = {
                            val share =
                                Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, myCard)
                                }
                            context.startActivity(Intent.createChooser(share, shareCardTitle))
                        },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = sheetContentColor),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(stringResource(R.string.ns_chat_card_share))
                    }
                }
            } else {
                TextButton(
                    onClick = {
                        scope.launch {
                            val kp =
                                withContext(Dispatchers.IO) {
                                    controller.generateEphemeralDmShareKeypair()
                                }
                            if (kp != null) {
                                myPublic = kp.myDmChachaPublicBase58
                                mySecret = kp.myDmChachaSecretBase58
                            }
                        }
                    },
                    enabled = !busy && hasBinary,
                ) {
                    Text(stringResource(R.string.ns_chat_dm_generate_keys))
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

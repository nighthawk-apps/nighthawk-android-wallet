package com.nighthawkapps.lib.android.ui.screen.chat.view

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatIdentity
import com.nighthawkapps.lib.android.sdk.chat.NhidBridge
import com.nighthawkapps.lib.android.sdk.chat.NighthawkContactStore
import com.nighthawkapps.lib.android.sdk.chat.NighthawkContacts
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircCryptoManager
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.component.AlertDialog
import com.nighthawkapps.lib.android.ui.design.component.NighthawkCard
import com.nighthawkapps.lib.android.ui.design.component.OutlinedTextField
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.theme.StatusInk

@Composable
internal fun DmConversationHeader(
    contactLabel: String,
    displayName: String,
    peerNhId: String?,
    peerPublicKeyBase58: String?,
    localNhId: String?,
    localNick: String,
    localDisplayName: String,
    showBack: Boolean,
    onBack: () -> Unit,
    onLocalDisplayNameChange: (String) -> Unit,
    onDeleteThread: () -> Unit,
    modifier: Modifier = Modifier,
    isOnline: Boolean = true,
    onAudioCall: () -> Unit = {},
    onVideoCall: () -> Unit = {},
    canShareClueKey: Boolean = false,
    onShareClueKey: () -> Unit = {},
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    var showContactInfo by remember { mutableStateOf(false) }
    var showShareClueKeyConfirm by remember { mutableStateOf(false) }

    val shortNhid = remember(peerNhId) { formatShortNhid(peerNhId) }
    val e2eLabel = stringResource(R.string.ns_chat_dm_header_e2e)
    val subtitleText =
        if (shortNhid != null) {
            "$shortNhid · $e2eLabel"
        } else {
            e2eLabel
        }

    val scheme = MaterialTheme.colorScheme
    val headerBg = if (LocalSketch.current == null) scheme.surfaceVariant else scheme.surface
    val headerFg = contentColorFor(headerBg)

    NighthawkCard(
        modifier = modifier.fillMaxWidth(),
        color = headerBg,
        contentColor = headerFg,
        border = MaterialTheme.colorScheme.outlineVariant,
        corner = 10.dp,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBack) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.ns_chat_dm_header_back),
                        tint = headerFg,
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(8.dp))
            }
            DmAvatarCircle(displayName = displayName, sizeDp = 36)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = headerFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = StatusInk.on(MaterialTheme.colorScheme.surface).success,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val callIconTint =
                if (isOnline) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                }
            IconButton(onClick = onAudioCall) {
                Icon(
                    imageVector = Icons.Filled.Phone,
                    contentDescription = stringResource(R.string.ns_chat_dm_call_audio_cd),
                    tint = callIconTint,
                )
            }
            IconButton(onClick = onVideoCall) {
                Icon(
                    imageVector = Icons.Filled.Videocam,
                    contentDescription = stringResource(R.string.ns_chat_dm_call_video_cd),
                    tint = callIconTint,
                )
            }
            IconButton(onClick = { showContactInfo = true }) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = stringResource(R.string.ns_chat_dm_info_cd),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showContactInfo) {
        val contact = remember(contactLabel) { NighthawkContactStore.findByNick(appContext, contactLabel) }
        val resolvedPeerNhId = peerNhId ?: contact?.nhId
        val resolvedPeerKey = peerPublicKeyBase58 ?: contact?.dmPublicKey
        val safetyNumber =
            remember(localNhId, resolvedPeerNhId, resolvedPeerKey, contact?.walletAddress) {
                when {
                    !localNhId.isNullOrBlank() && !resolvedPeerNhId.isNullOrBlank() -> {
                        NhidBridge.safetyNumberForNhids(localNhId, resolvedPeerNhId)
                    }

                    !resolvedPeerKey.isNullOrBlank() -> {
                        NighthawkContacts.safetyNumber(resolvedPeerKey, contact?.walletAddress)
                    }

                    else -> {
                        null
                    }
                }
            }
        val shareCard =
            remember(localNick) {
                val identity = DarkfiChatIdentity(appContext)
                val dmPub = DarkircCryptoManager.loadShareKeypair(appContext)?.myDmChachaPublicBase58
                identity.exportContactCard(
                    nick = localNick.ifBlank { null },
                    dmPublicKeyFallback = dmPub,
                )
            }
        val shareTitle = stringResource(R.string.ns_chat_dm_info_share_card)

        AlertDialog(
            onDismissRequest = { showContactInfo = false },
            title = { Text(stringResource(R.string.ns_chat_dm_info_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = localDisplayName,
                        onValueChange = onLocalDisplayNameChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.ns_chat_local_display_name)) },
                        placeholder = { Text(stringResource(R.string.ns_chat_local_display_name_hint)) },
                        singleLine = true,
                    )
                    if (!resolvedPeerNhId.isNullOrBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.ns_chat_dm_info_nhid),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = resolvedPeerNhId,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.ns_chat_dm_info_safety_number),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = safetyNumber ?: stringResource(R.string.ns_chat_dm_info_unknown_safety),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = if (safetyNumber != null) FontFamily.Monospace else FontFamily.Default,
                        )
                    }
                    if (!shareCard.isNullOrBlank()) {
                        TextButton(
                            onClick = {
                                val intent =
                                    Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareCard)
                                    }
                                context.startActivity(Intent.createChooser(intent, shareTitle))
                            },
                        ) {
                            Text(shareTitle)
                        }
                    }
                    if (canShareClueKey) {
                        TextButton(
                            onClick = {
                                showContactInfo = false
                                showShareClueKeyConfirm = true
                            },
                        ) {
                            Text(stringResource(R.string.chat_share_clue_key))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showContactInfo = false }) {
                    Text(stringResource(R.string.ns_done))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showContactInfo = false
                        onDeleteThread()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.ns_chat_dm_info_delete_thread))
                }
            },
        )
    }

    if (showShareClueKeyConfirm) {
        AlertDialog(
            onDismissRequest = { showShareClueKeyConfirm = false },
            title = { Text(stringResource(R.string.chat_share_clue_key)) },
            text = { Text(stringResource(R.string.chat_share_clue_key_note)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showShareClueKeyConfirm = false
                        onShareClueKey()
                    },
                ) {
                    Text(stringResource(R.string.chat_share_clue_key))
                }
            },
            dismissButton = {
                TextButton(onClick = { showShareClueKeyConfirm = false }) {
                    Text(stringResource(R.string.ns_cancel))
                }
            },
        )
    }
}

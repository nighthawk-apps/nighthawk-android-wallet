package com.nighthawkapps.lib.android.ui.screen.chat.view

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.sdk.chat.ChatChannelMessage
import com.nighthawkapps.lib.android.sdk.chat.dm.DmConversationMeta
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatChrome
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatTimeline
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.component.PrimaryButton
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.sketchRing
import com.nighthawkapps.lib.android.ui.design.theme.NickInk
import com.nighthawkapps.lib.android.ui.screen.chat.ChatThreadDisplayNames
import com.nighthawkapps.lib.android.ui.sketch.EmptyChatArt

private const val SHORT_NHID_MAX = 16
private const val SHORT_NHID_HEAD = 10
private const val SHORT_NHID_TAIL = 4
private const val EMPTY_ART_WIDTH = 0.8f

internal fun formatShortNhid(nhId: String?): String? {
    val trimmed = nhId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (trimmed.length <= SHORT_NHID_MAX) return trimmed
    return "${trimmed.take(SHORT_NHID_HEAD)}…${trimmed.takeLast(SHORT_NHID_TAIL)}"
}

@Composable
internal fun DmAvatarCircle(
    displayName: String,
    modifier: Modifier = Modifier,
    sizeDp: Int = 40,
) {
    val initial =
        displayName
            .trim()
            .firstOrNull()
            ?.uppercaseChar()
            ?.toString()
            ?: "?"
    val sketch = LocalSketch.current
    val inks = NickInk.current()
    val textColor =
        inks?.get(ChatChrome.peerNickIndex(displayName) % inks.size)
            ?: Color(ChatChrome.peerNickArgb(displayName, dark = true))
    val look =
        if (sketch == null) {
            Modifier.clip(CircleShape).background(textColor.copy(alpha = 0.22f))
        } else {
            Modifier.sketchRing(sketch, textColor)
        }
    Box(
        modifier = modifier.size(sizeDp.dp).then(look),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
        )
    }
}

@Composable
internal fun DmConversationList(
    dmLabels: List<String>,
    dmConversations: List<DmConversationMeta>,
    messages: Map<String, List<ChatChannelMessage>>,
    threadDisplayNames: Map<String, String>,
    selectedLabel: String?,
    onSelect: (String) -> Unit,
    onNewDm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (dmLabels.isEmpty()) {
        Column(
            modifier =
                modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val sketch = LocalSketch.current
            if (sketch != null && !sketch.plain) {
                EmptyChatArt(sketch, Modifier.fillMaxWidth(EMPTY_ART_WIDTH).weight(1f, fill = false))
            } else {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp),
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.ns_chat_dm_list_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(16.dp))
            PrimaryButton(
                onClick = onNewDm,
                text = stringResource(R.string.ns_chat_dm_empty_new_button),
            )
        }
        return
    }

    val sortedLabels =
        remember(dmLabels, dmConversations, messages, threadDisplayNames) {
            dmLabels.sortedWith(
                compareByDescending<String> { label ->
                    val meta = dmConversations.find { it.contactLabel == label }
                    val lastMsgTs = messages[label]?.lastOrNull()?.timestampMs ?: 0L
                    maxOf(meta?.lastMessageAtMs ?: 0L, lastMsgTs)
                }.thenBy { label ->
                    ChatThreadDisplayNames.display(threadDisplayNames, label).lowercase()
                },
            )
        }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(items = sortedLabels, key = { it }) { label ->
            val meta = dmConversations.find { it.contactLabel == label }
            val lastMessage = messages[label]?.lastOrNull()
            val displayName = ChatThreadDisplayNames.display(threadDisplayNames, label)
            val paymentNoticeFallback = stringResource(R.string.chat_payment_notice_incoming)
            val preview =
                meta?.lastMessagePreview?.takeIf { it.isNotBlank() }
                    ?: lastMessage?.let {
                        if (com.nighthawkapps.lib.android.sdk.chat.ChatWalletFrames
                                .isPaymentNoticeFrame(it.text)
                        ) {
                            "${it.nick}: $paymentNoticeFallback"
                        } else {
                            "${it.nick}: ${it.text}"
                        }
                    }
            val timestampMs =
                maxOf(meta?.lastMessageAtMs ?: 0L, lastMessage?.timestampMs ?: 0L)
            val shortTime =
                if (timestampMs > 0L) ChatTimeline.gutterTime(timestampMs) else null
            val unreadCount = meta?.unreadCount ?: 0
            val shortId = formatShortNhid(meta?.nhId)
            val isSelected = label == selectedLabel

            Surface(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelect(label) },
                color =
                    if (LocalSketch.current != null) {
                        with(MaterialTheme.colorScheme) { if (isSelected) primaryContainer else surface }
                    } else if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                    },
                shape = RoundedCornerShape(10.dp),
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DmAvatarCircle(displayName = displayName)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (shortTime != null) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = shortTime,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (shortId != null) {
                            Text(
                                text = shortId,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = preview ?: stringResource(R.string.ns_chat_dm_header_e2e),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (unreadCount > 0) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier =
                                        Modifier
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

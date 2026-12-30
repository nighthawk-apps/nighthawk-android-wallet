package com.nighthawkapps.lib.android.ui.screen.chat.view

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.sdk.chat.ChatWalletFrames
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiPaymentNotice
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiPaymentNoticeStatus
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.sketchBox
import com.nighthawkapps.lib.android.ui.design.theme.StatusInk
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme

/**
 * Renders an `NHPAY1:` payment notice resolved purely against local wallet state.
 * Raw frame bytes are never displayed, and [DarkfiPaymentNotice.claimedTxHash] stays
 * collapsed and explicitly marked unverified.
 */
@Composable
internal fun ChatPaymentNoticeCard(
    rawMessage: String,
    syncRefreshKey: Any,
    isReorging: Boolean,
    resolveNotice: suspend (String) -> DarkfiPaymentNotice?,
    onRescan: () -> Unit,
) {
    var notice by remember(rawMessage) { mutableStateOf<DarkfiPaymentNotice?>(null) }
    var loaded by remember(rawMessage) { mutableStateOf(false) }
    var showClaimedTx by remember(rawMessage) { mutableStateOf(false) }
    val latestResolveNotice by rememberUpdatedState(resolveNotice)

    LaunchedEffect(rawMessage, syncRefreshKey, isReorging) {
        val current = notice
        val terminal =
            loaded &&
                (
                    current?.status == DarkfiPaymentNoticeStatus.VERIFIED ||
                        current?.status == DarkfiPaymentNoticeStatus.EXPIRED
                )
        if (terminal && !isReorging) return@LaunchedEffect
        notice = latestResolveNotice(rawMessage)
        loaded = true
    }

    val sketch = LocalSketch.current
    val mutedColor = WalletTheme.colors.secondaryTitleText
    val inks = StatusInk.on(MaterialTheme.colorScheme.surfaceVariant)
    val cardModifier =
        Modifier
            .padding(top = 6.dp)
            .fillMaxWidth()
            .then(
                if (sketch == null) {
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                } else {
                    Modifier.sketchBox(
                        sketch,
                        line = MaterialTheme.colorScheme.primary,
                        under = MaterialTheme.colorScheme.background,
                    )
                },
            ).padding(10.dp)

    val resolved = notice
    if (resolved == null) {
        Column(modifier = cardModifier) {
            Text(
                text =
                    stringResource(
                        if (loaded) {
                            R.string.chat_payment_notice_unreadable
                        } else {
                            R.string.chat_payment_notice_incoming
                        }
                    ),
                style = MaterialTheme.typography.labelMedium,
                color = mutedColor,
            )
        }
        return
    }

    val titleRes =
        if (resolved.isOutgoing) {
            R.string.chat_payment_notice_outgoing
        } else {
            R.string.chat_payment_notice_incoming
        }
    val statusText =
        when (resolved.status) {
            DarkfiPaymentNoticeStatus.SENT -> {
                stringResource(R.string.chat_payment_notice_sent)
            }

            DarkfiPaymentNoticeStatus.PENDING -> {
                stringResource(R.string.chat_payment_notice_pending)
            }

            DarkfiPaymentNoticeStatus.MAYBE_MISSED -> {
                stringResource(R.string.chat_payment_notice_maybe_missed)
            }

            DarkfiPaymentNoticeStatus.VERIFIED -> {
                stringResource(
                    R.string.chat_payment_notice_verified,
                    (resolved.verifiedHeight ?: 0L).toString(),
                )
            }

            DarkfiPaymentNoticeStatus.EXPIRED -> {
                stringResource(R.string.chat_payment_notice_expired)
            }
        }
    val statusColor =
        when (resolved.status) {
            DarkfiPaymentNoticeStatus.VERIFIED -> inks.success
            DarkfiPaymentNoticeStatus.MAYBE_MISSED -> inks.warning
            DarkfiPaymentNoticeStatus.EXPIRED -> MaterialTheme.colorScheme.error
            DarkfiPaymentNoticeStatus.SENT, DarkfiPaymentNoticeStatus.PENDING -> mutedColor
        }

    Column(
        modifier = cardModifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text =
                ChatWalletFrames.formatNoticeAmount(
                    valueAtomic = resolved.valueAtomic,
                    tokenId = resolved.tokenId,
                    tokenLabel = resolved.tokenLabel,
                ),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = statusText,
            style = MaterialTheme.typography.labelSmall,
            color = statusColor,
        )
        if (resolved.status == DarkfiPaymentNoticeStatus.MAYBE_MISSED) {
            TextButton(
                onClick = onRescan,
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    text = stringResource(R.string.ns_rescan_wallet),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        if (resolved.claimedTxHash.isNotBlank()) {
            TextButton(
                onClick = { showClaimedTx = !showClaimedTx },
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    text = stringResource(R.string.chat_payment_notice_claimed_tx),
                    style = MaterialTheme.typography.labelSmall,
                    color = mutedColor,
                )
            }
            if (showClaimedTx) {
                Text(
                    text = resolved.claimedTxHash,
                    style = WalletTheme.typography.chatMeta,
                    color = mutedColor,
                )
            }
        }
    }
}

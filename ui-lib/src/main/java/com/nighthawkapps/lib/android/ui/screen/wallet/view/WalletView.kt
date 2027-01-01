@file:Suppress("LongMethod", "LongParameterList")

package com.nighthawkapps.lib.android.ui.screen.wallet.view

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.sdk.daemon.DarkfiDaemonStatus
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiClueKeyStatus
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSyncMethod
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSyncStatus
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiTokenBalance
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiTransactionOverview
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.DisableScreenTimeout
import com.nighthawkapps.lib.android.ui.daemon.DarkfiDaemonStatusIndicator
import com.nighthawkapps.lib.android.ui.design.component.BalanceText
import com.nighthawkapps.lib.android.ui.design.component.BodyMedium
import com.nighthawkapps.lib.android.ui.design.component.BodySmall
import com.nighthawkapps.lib.android.ui.design.component.Card
import com.nighthawkapps.lib.android.ui.design.component.FittedLabel
import com.nighthawkapps.lib.android.ui.design.component.FlowSyncWave
import com.nighthawkapps.lib.android.ui.design.component.SecondaryButton
import com.nighthawkapps.lib.android.ui.design.component.StatusDot
import com.nighthawkapps.lib.android.ui.design.component.TitleMedium
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.SketchFill
import com.nighthawkapps.lib.android.ui.design.sketch.sketchBox
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.fixture.WalletSnapshotFixture
import com.nighthawkapps.lib.android.ui.screen.fiatcurrency.model.FiatCurrency
import com.nighthawkapps.lib.android.ui.screen.fiatcurrency.model.FiatCurrencyUiState
import com.nighthawkapps.lib.android.ui.screen.home.model.WalletDisplayValues
import com.nighthawkapps.lib.android.ui.screen.home.model.WalletSnapshot
import com.nighthawkapps.lib.android.ui.screen.home.model.spendableBalanceAtomic
import com.nighthawkapps.lib.android.ui.screen.transactionhistory.view.TransactionOverviewHistoryRow
import com.nighthawkapps.lib.android.ui.screen.wallet.WalletTag
import com.nighthawkapps.lib.android.ui.screen.wallet.model.BalanceDisplayValues
import com.nighthawkapps.lib.android.ui.screen.wallet.model.BalanceUIModel
import com.nighthawkapps.lib.android.ui.screen.wallet.model.BalanceViewType
import com.nighthawkapps.lib.android.ui.screen.wallet.model.WalletHomeAction
import com.nighthawkapps.lib.android.ui.sketch.ShowSketchScene
import com.nighthawkapps.lib.android.ui.sketch.SketchScene
import com.nighthawkapps.lib.android.ui.sketch.sketchIcon
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

@Preview
@Composable
fun WalletPreview() {
    WalletTheme(darkTheme = false) {
        Surface {
            WalletView(
                walletSnapshot = WalletSnapshotFixture.new(),
                transactionSnapshot = persistentListOf(),
                isKeepScreenOnWhileSyncing = true,
                isFiatCurrencyPreferred = true,
                fiatCurrencyUiState = FiatCurrencyUiState(FiatCurrency.USD, 25.8),
                onAddressQrCodes = {},
                onTransactionDetail = {},
                onViewTransactionHistory = {},
                onLongItemClick = {},
                onFlipCurrency = {},
                onScanToSend = {},
                onSendMoney = {},
                onReceiveMoney = {},
                onRequestMoney = {},
                showTestnetBadge = true,
            )
        }
    }
}

@Preview(device = Devices.NEXUS_6)
@Composable
fun BalanceViewPreview() {
    WalletTheme(darkTheme = false) {
        Surface {
            BalanceView(
                balanceDisplayValues =
                    BalanceDisplayValues(
                        R.drawable.ic_icon_total,
                        "Total Balance",
                        BalanceUIModel(
                            "124.25",
                            "DRK",
                            "125",
                            "USD"
                        ),
                        "expecting (+1 DRK)"
                    ),
                showFlipCurrencyIcon = true,
                onFlipCurrency = {}
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WalletView(
    walletSnapshot: WalletSnapshot,
    transactionSnapshot: ImmutableList<DarkfiTransactionOverview>,
    isKeepScreenOnWhileSyncing: Boolean?,
    isFiatCurrencyPreferred: Boolean,
    fiatCurrencyUiState: FiatCurrencyUiState,
    onAddressQrCodes: () -> Unit,
    onTransactionDetail: (String) -> Unit,
    onViewTransactionHistory: () -> Unit,
    onLongItemClick: (DarkfiTransactionOverview) -> Unit,
    onFlipCurrency: (isFiatCurrencyPreferredOverNative: Boolean) -> Unit,
    onScanToSend: () -> Unit,
    daemonStatus: DarkfiDaemonStatus = DarkfiDaemonStatus.Unknown,
    onDaemonStatusClick: () -> Unit = {},
    tokenBalances: List<DarkfiTokenBalance> = emptyList(),
    onTokenClick: (String) -> Unit = {},
    meshOn: Boolean = false,
    onSendMoney: () -> Unit = {},
    onReceiveMoney: () -> Unit = {},
    onRequestMoney: () -> Unit = {},
    sendDisabled: Boolean = false,
    onSwitchToTrialDecryption: () -> Unit = {},
    showTestnetBadge: Boolean = false,
) {
    ShowSketchScene(SketchScene.FAINT_STREET)
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(
                    start = dimensionResource(id = R.dimen.screen_standard_margin),
                    end = dimensionResource(id = R.dimen.screen_standard_margin),
                    top = dimensionResource(id = R.dimen.screen_standard_margin),
                    bottom = 10.dp
                )
    ) {
        var isBalancePrivateMode by remember { mutableStateOf(true) }
        WalletHomeHeader(showTestnetBadge = showTestnetBadge)
        // Reorg recovery banner — shown when chain reorganization is detected
        androidx.compose.animation.AnimatedVisibility(
            visible = daemonStatus == DarkfiDaemonStatus.ReorgRecovery,
        ) {
            Card(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                colors =
                    androidx.compose.material3.CardDefaults.cardColors(
                        containerColor = WalletTheme.colors.callout,
                    ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.Text(
                        text = stringResource(R.string.daemon_status_reorg_recovery),
                        style = MaterialTheme.typography.labelSmall,
                        color = WalletTheme.colors.onCallout,
                    )
                }
            }
        }
        if (walletSnapshot.isOmrWindowOverflow) {
            val overflowHeight =
                (walletSnapshot.omrOverflowHeight ?: walletSnapshot.processorInfo.scannedBlocks).toString()
            Card(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                colors =
                    androidx.compose.material3.CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    TitleMedium(
                        text = stringResource(R.string.unifomr_v4_overflow_title, overflowHeight),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    BodySmall(
                        text = stringResource(R.string.unifomr_v4_overflow_body, overflowHeight),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SecondaryButton(
                        onClick = onSwitchToTrialDecryption,
                        text = stringResource(R.string.unifomr_v4_overflow_action),
                    )
                }
            }
        } else if (walletSnapshot.isOmrHalted) {
            Card(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                colors =
                    androidx.compose.material3.CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    TitleMedium(
                        text = stringResource(R.string.ns_sync_unifomr_fallback),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    walletSnapshot.fallbackUserMessage.takeIf { it.isNotBlank() }?.let { message ->
                        Spacer(modifier = Modifier.height(4.dp))
                        BodySmall(
                            text = message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    SecondaryButton(
                        onClick = onSwitchToTrialDecryption,
                        text = stringResource(R.string.unifomr_v4_overflow_action),
                    )
                }
            }
        }
        if (walletSnapshot.clueKeyStatus == DarkfiClueKeyStatus.DIRECTORY_FULL) {
            Card(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                colors =
                    androidx.compose.material3.CardDefaults.cardColors(
                        containerColor = WalletTheme.colors.callout,
                    ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.Text(
                        text = stringResource(R.string.unifomr_v4_directory_full),
                        style = MaterialTheme.typography.labelSmall,
                        color = WalletTheme.colors.onCallout,
                    )
                }
            }
        } else if (walletSnapshot.clueKeyStatus == DarkfiClueKeyStatus.FAILED) {
            Spacer(modifier = Modifier.height(4.dp))
            BodySmall(
                text = stringResource(R.string.unifomr_v4_clue_key_failed),
                color = WalletTheme.colors.secondaryTitleText,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        // QR stack sits at the content top — parent already applies screen_standard_margin
        // on top and end, so top inset matches the right inset (no extra wordmark clearance).
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Reserve vertical room for the 48+48dp QR / Scan stack.
                Spacer(modifier = Modifier.height(96.dp))
                DarkfiDaemonStatusIndicator(
                    status = daemonStatus,
                    onClick = onDaemonStatusClick,
                )
                val walletDisconnected =
                    daemonStatus != DarkfiDaemonStatus.Connected &&
                        daemonStatus != DarkfiDaemonStatus.ReorgRecovery
                if (meshOn && walletDisconnected) {
                    Spacer(modifier = Modifier.height(8.dp))
                    BodySmall(
                        text = stringResource(id = R.string.ns_wallet_mesh_chat_only),
                        textAlign = TextAlign.Center,
                        color = WalletTheme.colors.secondaryTitleText,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (walletSnapshot.status == DarkfiSyncStatus.SYNCED) {
                    BodyMedium(
                        text = stringResource(id = R.string.ns_nighthawk_news),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
                val statusMsg = walletSnapshot.syncStatusMessage.trim()
                val isWarning = isWalletSyncWarning(statusMsg)
                // While the wave runs, the sync line moves under it (one caption, not two).
                if (statusMsg.isNotEmpty() && (isWarning || !shouldShowFlowSyncWave(walletSnapshot.status))) {
                    Spacer(modifier = Modifier.height(4.dp))
                    BodySmall(
                        text = statusMsg,
                        textAlign = TextAlign.Center,
                        color =
                            if (isWarning) {
                                MaterialTheme.colorScheme.error
                            } else {
                                WalletTheme.colors.secondaryTitleText
                            },
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
            }
            // Receive QR stacked above Scan on the top-right.
            Column(
                modifier = Modifier.align(Alignment.TopEnd),
                horizontalAlignment = Alignment.End,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(48.dp)
                            .clickable(
                                role = androidx.compose.ui.semantics.Role.Button,
                                onClick = { onAddressQrCodes() },
                            ),
                    contentAlignment = Alignment.TopEnd,
                ) {
                    Image(
                        painter = painterResource(id = sketchIcon(R.drawable.ic_icon_scan_qr)),
                        colorFilter = drawnTint(),
                        contentDescription = stringResource(id = R.string.home_action_show_qr_content_description),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Box(
                    modifier =
                        Modifier
                            .size(48.dp)
                            .clickable(
                                role = androidx.compose.ui.semantics.Role.Button,
                                onClick = { onScanToSend() },
                            ),
                    contentAlignment = Alignment.TopEnd,
                ) {
                    Image(
                        painter = painterResource(id = sketchIcon(R.drawable.ic_qr_scan)),
                        colorFilter = drawnTint(),
                        contentDescription = stringResource(id = R.string.home_action_scan_qr_content_description),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }

        // Balance / portfolio always visible (last-known while syncing/reconnecting); sync status shown alongside.
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            val pages = remember { BalanceViewType.pages() }
            val state = rememberPagerState(initialPage = 0) { pages.size }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                HorizontalPager(state = state) { pageNo ->
                    val page = pages[pageNo]
                    when (page) {
                        BalanceViewType.SWIPE -> {
                            val balanceDisplayValues =
                                BalanceDisplayValues.getNextValue(
                                    LocalContext.current,
                                    page,
                                    walletSnapshot,
                                    isFiatCurrencyPreferred,
                                    fiatCurrencyUiState
                                )
                            BalanceView(
                                balanceDisplayValues = balanceDisplayValues,
                                showFlipCurrencyIcon = false,
                                onFlipCurrency = {},
                            )
                        }

                        BalanceViewType.ASSETS -> {
                            TokenPortfolio(
                                nativeAtomic = walletSnapshot.spendableBalanceAtomic(),
                                balances = tokenBalances,
                                onTokenClick = onTokenClick,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                val balanceViewType = pages.getOrElse(state.currentPage) { BalanceViewType.SWIPE }
                PageIndicator(pageCount = pages.size, pagerState = state)
                LaunchedEffect(balanceViewType) {
                    isBalancePrivateMode = balanceViewType == BalanceViewType.SWIPE
                }
                if (walletSnapshot.status != DarkfiSyncStatus.SYNCED) {
                    val walletDisplayValues =
                        WalletDisplayValues.getNextValues(
                            LocalContext.current,
                            walletSnapshot,
                            false
                        )
                    if (shouldShowFlowSyncWave(walletSnapshot.status)) {
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowSyncWave(
                            scannedBlocks = walletSnapshot.processorInfo.scannedBlocks,
                            unifomr = walletSnapshot.syncMethod == DarkfiSyncMethod.UNIF_OMR,
                            statusMessage = walletSnapshot.syncStatusMessage,
                            isActive = true,
                            modifier = Modifier.fillMaxWidth(WALLET_FLOW_WAVE_WIDTH_FRACTION),
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    val syncLine = walletSnapshot.syncStatusMessage.trim()
                    val waveOwnsSyncLine = shouldShowFlowSyncWave(walletSnapshot.status) && syncLine.isNotEmpty()
                    BodySmall(
                        text =
                            if (waveOwnsSyncLine && !isWalletSyncWarning(syncLine)) {
                                syncLine
                            } else {
                                walletDisplayValues.statusText
                            },
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        WalletActionRow(
            sendDisabled = sendDisabled,
            onReceiveMoney = onReceiveMoney,
            onSendMoney = onSendMoney,
            onRequestMoney = onRequestMoney,
        )

        // Bottom Transactions View — always reachable, including the empty wallet.
        BodyMedium(
            text = stringResource(id = R.string.ns_recent_activity),
            color = WalletTheme.colors.secondaryTitleText
        )
        Spacer(modifier = Modifier.height(4.dp))
        if (transactionSnapshot.isEmpty()) {
            BodySmall(
                text = stringResource(id = R.string.history_empty),
                color = WalletTheme.colors.secondaryTitleText,
            )
        } else {
            transactionSnapshot.take(2).toImmutableList().forEach { transactionOverview ->
                TransactionOverviewHistoryRow(
                    transactionOverview = transactionOverview,
                    fiatCurrencyUiState = fiatCurrencyUiState,
                    isBalancePrivateMode = isBalancePrivateMode,
                    isFiatCurrencyPreferred = isFiatCurrencyPreferred,
                    onItemClick = { onTransactionDetail(it.rawId) },
                    onItemLongClick = onLongItemClick
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .clickable { onViewTransactionHistory() },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TitleMedium(text = stringResource(id = R.string.ns_view_all_transactions))
            Icon(
                imageVector = ImageVector.vectorResource(id = sketchIcon(R.drawable.ic_arrow_right)),
                contentDescription = null
            )
        }

        if (isKeepScreenOnWhileSyncing == true && isSyncing(walletSnapshot.status)) {
            DisableScreenTimeout()
        }
    }
}

@Composable
private fun WalletHomeHeader(showTestnetBadge: Boolean) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp, end = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TitleMedium(text = stringResource(id = R.string.ns_wallet))
        if (showTestnetBadge) {
            WalletTestnetBadge()
        }
    }
}

/** Subtle muted/accent pill matching Desktop wallet-chrome, testnet builds only. */
@Composable
private fun WalletTestnetBadge() {
    val shape = RoundedCornerShape(percent = 50)
    val accent = WalletTheme.colors.reference
    BodySmall(
        text = stringResource(id = R.string.ns_wallet_testnet_badge),
        color = accent,
        modifier =
            Modifier
                .testTag(WalletTag.TESTNET_BADGE)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    shape = shape,
                ).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun WalletActionRow(
    sendDisabled: Boolean,
    onReceiveMoney: () -> Unit,
    onSendMoney: () -> Unit,
    onRequestMoney: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WalletHomeAction.ORDER.forEach { action ->
            WalletActionButton(
                text = stringResource(id = action.labelRes()),
                enabled = action != WalletHomeAction.SEND || !sendDisabled,
                onClick = action.clickHandler(onSendMoney, onReceiveMoney, onRequestMoney),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private fun WalletHomeAction.labelRes(): Int =
    when (this) {
        WalletHomeAction.SEND -> R.string.ns_wallet_action_send
        WalletHomeAction.RECEIVE -> R.string.ns_wallet_action_receive
        WalletHomeAction.REQUEST -> R.string.ns_wallet_action_request
    }

private fun WalletHomeAction.clickHandler(
    onSendMoney: () -> Unit,
    onReceiveMoney: () -> Unit,
    onRequestMoney: () -> Unit,
): () -> Unit =
    when (this) {
        WalletHomeAction.SEND -> onSendMoney
        WalletHomeAction.RECEIVE -> onReceiveMoney
        WalletHomeAction.REQUEST -> onRequestMoney
    }

/** The icons above the balance are pictures with a fixed color, so a drawn theme gives them its own. */
@Composable
private fun drawnTint(): ColorFilter? {
    val ink = WalletTheme.colors.onBackgroundHeader
    return if (LocalSketch.current == null) null else ColorFilter.tint(ink)
}

/**
 * Money action chip — same selected-chip language as Chat Channels / Direct
 * (FilterChip ~8dp corners, translucent fill), but **teal/cyan** instead of magenta.
 */
@Composable
private fun WalletActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    // Match Material3 FilterChip / chat Channels·Direct corner radius (not capsule).
    val chipShape = RoundedCornerShape(8.dp)
    val teal = MaterialTheme.colorScheme.primary
    val fillAlpha = if (enabled) 0.38f else 0.18f
    val strokeAlpha = if (enabled) 0.55f else 0.28f
    val label =
        if (enabled) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.45f)
        }
    val sketch = LocalSketch.current
    val look =
        if (sketch == null) {
            Modifier
                .clip(chipShape)
                .background(teal.copy(alpha = fillAlpha))
                .border(
                    width = 1.dp,
                    color = teal.copy(alpha = strokeAlpha),
                    shape = chipShape,
                )
        } else {
            // Hatched, with the line around it: a light button, one step below a solid one.
            Modifier
                .sketchBox(
                    sketch = sketch,
                    line = if (enabled) teal else MaterialTheme.colorScheme.outline,
                    under = with(MaterialTheme.colorScheme) { if (enabled) primaryContainer else surface },
                    fill = if (enabled) teal.copy(alpha = 0.3f) else Color.Unspecified,
                    texture = SketchFill.HATCH,
                ).clip(chipShape)
        }
    Box(
        modifier =
            modifier
                .heightIn(min = 44.dp)
                .then(look)
                .clickable(
                    enabled = enabled,
                    role = androidx.compose.ui.semantics.Role.Button,
                    onClick = onClick,
                ).padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        FittedLabel(text = text, style = MaterialTheme.typography.titleMedium, color = label)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PageIndicator(
    pageCount: Int,
    pagerState: PagerState
) {
    val drawn = LocalSketch.current != null
    Row(
        Modifier
            .height(20.dp)
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = if (drawn) Alignment.CenterVertically else Alignment.Top,
    ) {
        repeat(pageCount) { iteration ->
            val color =
                if (pagerState.currentPage == iteration) {
                    WalletTheme.colors.selectedPageIndicator
                } else {
                    MaterialTheme.colorScheme.outline
                }
            if (drawn) {
                // The open page has a ring as well, so color is not its only sign.
                StatusDot(
                    color = color,
                    size = if (pagerState.currentPage == iteration) 16.dp else 11.dp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                return@repeat
            }
            Box(
                modifier =
                    Modifier
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(color)
                        .size(16.dp)
            )
        }
    }
}

@Composable
fun BalanceView(
    balanceDisplayValues: BalanceDisplayValues,
    showFlipCurrencyIcon: Boolean,
    onFlipCurrency: () -> Unit,
    onClick: (() -> Unit)? = null,
) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth(0.8f)
                    .heightIn(dimensionResource(id = R.dimen.home_view_pager_min_height)),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = sketchIcon(balanceDisplayValues.iconDrawableRes)),
                colorFilter = drawnTint(),
                contentDescription = null,
                contentScale = ContentScale.Inside,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Spacer(Modifier.height(dimensionResource(id = R.dimen.pageMargin)))
            if (balanceDisplayValues.balanceUIModel.balance.isNotBlank()) {
                BalanceAmountRow(
                    balance = balanceDisplayValues.balanceUIModel.balance,
                    balanceUnit = balanceDisplayValues.balanceUIModel.balanceUnit,
                    showFlipCurrencyIcon = showFlipCurrencyIcon,
                    onFlipCurrency = onFlipCurrency
                )
            }
            if (balanceDisplayValues.balanceUIModel.fiatBalance.isNotBlank()) {
                BodySmall(
                    text = balanceDisplayValues.balanceUIModel.fiatBalance + " ${balanceDisplayValues.balanceUIModel.fiatUnit}",
                    textAlign = TextAlign.Center
                )
            }
            balanceDisplayValues.msg?.takeIf { it.isNotBlank() }?.let { msg ->
                BodySmall(
                    text = msg,
                    textAlign = TextAlign.Center,
                    color = WalletTheme.colors.secondaryTitleText
                )
            }
            if (balanceDisplayValues.balanceType.isNotBlank()) {
                BodySmall(
                    text = balanceDisplayValues.balanceType,
                    textAlign = TextAlign.Center,
                    color = WalletTheme.colors.secondaryTitleText
                )
            }
        }
    }
}

@Composable
fun BalanceAmountRow(
    balance: String,
    balanceUnit: String,
    showFlipCurrencyIcon: Boolean,
    onFlipCurrency: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier) {
        BalanceText(text = balance)
        Spacer(modifier = Modifier.width(4.dp))
        BalanceText(text = balanceUnit, color = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.width(4.dp))
        if (showFlipCurrencyIcon) {
            Icon(
                painter = painterResource(id = R.drawable.ic_icon_up_down),
                contentDescription = stringResource(id = R.string.ns_fiat_balance_desc),
                modifier =
                    Modifier.clickable {
                        onFlipCurrency.invoke()
                    },
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

private const val WALLET_FLOW_WAVE_WIDTH_FRACTION = 0.86f

fun isSyncing(status: DarkfiSyncStatus): Boolean = status == DarkfiSyncStatus.SYNCING || status == DarkfiSyncStatus.SCANNING

fun shouldShowFlowSyncWave(status: DarkfiSyncStatus): Boolean =
    status == DarkfiSyncStatus.CONNECTING ||
        status == DarkfiSyncStatus.SYNCING ||
        status == DarkfiSyncStatus.SCANNING ||
        status == DarkfiSyncStatus.RETRYING ||
        status == DarkfiSyncStatus.REORG_DETECTED

private fun isWalletSyncWarning(message: String): Boolean =
    message.contains("stale", ignoreCase = true) ||
        message.contains("error", ignoreCase = true) ||
        message.contains("fail", ignoreCase = true) ||
        message.contains("mismatch", ignoreCase = true) ||
        message.contains("server is at block", ignoreCase = true)

fun isSendDisabled(status: DarkfiSyncStatus): Boolean =
    status == DarkfiSyncStatus.ERROR ||
        status == DarkfiSyncStatus.STOPPED ||
        status == DarkfiSyncStatus.PROTO_MISMATCH ||
        status == DarkfiSyncStatus.SCANNING

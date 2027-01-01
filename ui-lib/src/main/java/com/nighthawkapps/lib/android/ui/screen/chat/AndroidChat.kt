package com.nighthawkapps.lib.android.ui.screen.chat

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.RequestQuote
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nighthawkapps.lib.android.global.AppWalletCoordinator
import com.nighthawkapps.lib.android.global.DeepLinkUtil
import com.nighthawkapps.lib.android.sdk.chat.ChatChannelMessage
import com.nighthawkapps.lib.android.sdk.chat.ChatDeliveryLabel
import com.nighthawkapps.lib.android.sdk.chat.ChatDeliveryState
import com.nighthawkapps.lib.android.sdk.chat.ChatInvoices
import com.nighthawkapps.lib.android.sdk.chat.ChatLinkGuard
import com.nighthawkapps.lib.android.sdk.chat.ChatNotificationPolicy
import com.nighthawkapps.lib.android.sdk.chat.ChatReceiptCodec
import com.nighthawkapps.lib.android.sdk.chat.ChatReceiptPhase
import com.nighthawkapps.lib.android.sdk.chat.ChatText
import com.nighthawkapps.lib.android.sdk.chat.ChatWalletFrames
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatConnectionState
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatController
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatPreferences
import com.nighthawkapps.lib.android.sdk.chat.EmbeddedDarkircNodeStatus
import com.nighthawkapps.lib.android.sdk.chat.NhidBridge
import com.nighthawkapps.lib.android.sdk.chat.NighthawkContactStore
import com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircCryptoManager
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircDmPubkeyParser
import com.nighthawkapps.lib.android.sdk.chat.fud.FudOfferInbox
import com.nighthawkapps.lib.android.sdk.chat.fud.FudTransferDecision
import com.nighthawkapps.lib.android.sdk.chat.fud.FudTransferPolicy
import com.nighthawkapps.lib.android.sdk.chat.fud.FudUri
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatChrome
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatInlineSpan
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatMessageLexer
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatReadLine
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatTimeline
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatTimelineItem
import com.nighthawkapps.lib.android.sdk.chat.hud.OutboundPeerState
import com.nighthawkapps.lib.android.sdk.chat.isOnlyChatPayment
import com.nighthawkapps.lib.android.sdk.mesh.NighthawkMeshService
import com.nighthawkapps.lib.android.sdk.net.LightwalletTlsPin
import com.nighthawkapps.lib.android.sdk.net.SessionTransport
import com.nighthawkapps.lib.android.sdk.nym.AppNymCoordinator
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiPaymentNotice
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSyncStatus
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiTransferResult
import com.nighthawkapps.lib.android.ui.MainActivity
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.SecureScreen
import com.nighthawkapps.lib.android.ui.common.setSensitivePlainText
import com.nighthawkapps.lib.android.ui.design.component.AlertDialog
import com.nighthawkapps.lib.android.ui.design.component.FilterChip
import com.nighthawkapps.lib.android.ui.design.component.FlowSyncWave
import com.nighthawkapps.lib.android.ui.design.component.HorizontalDivider
import com.nighthawkapps.lib.android.ui.design.component.OutlinedTextField
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.sketchBox
import com.nighthawkapps.lib.android.ui.design.theme.NickInk
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.preference.StandardPreferenceKeys
import com.nighthawkapps.lib.android.ui.preference.StandardPreferenceSingleton
import com.nighthawkapps.lib.android.ui.screen.chat.view.CallStatusBanner
import com.nighthawkapps.lib.android.ui.screen.chat.view.ChatNetworkHud
import com.nighthawkapps.lib.android.ui.screen.chat.view.ChatNewDmSheet
import com.nighthawkapps.lib.android.ui.screen.chat.view.ChatPaymentNoticeCard
import com.nighthawkapps.lib.android.ui.screen.chat.view.DmConversationHeader
import com.nighthawkapps.lib.android.ui.screen.chat.view.DmConversationList
import com.nighthawkapps.lib.android.ui.screen.chat.view.DrkComposerDialog
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.HomeViewModel
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.WalletViewModel
import com.nighthawkapps.lib.android.ui.screen.navigation.NighthawkChatColumnsWidth
import com.nighthawkapps.lib.android.ui.screen.settings.viewmodel.SettingsViewModel
import com.nighthawkapps.lib.android.ui.sound.NighthawkSounds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

private const val CONNECTION_STATUS_MAX_LINES = 5
private const val CHAT_FLOW_MESSAGE_WEIGHT = 8L
private const val CHAT_FLOW_PEER_WEIGHT = 8L

private fun receiptPhaseLabel(phase: ChatReceiptPhase): Int =
    when (phase) {
        ChatReceiptPhase.Pending -> R.string.ns_chat_receipt_pending
        ChatReceiptPhase.Broadcasted -> R.string.ns_chat_receipt_broadcasted
        ChatReceiptPhase.Confirmed -> R.string.ns_chat_receipt_confirmed
        ChatReceiptPhase.Failed -> R.string.ns_chat_receipt_failed
    }

private fun deliveryLabel(state: ChatDeliveryState): Int =
    when (state) {
        ChatDeliveryState.Queued -> R.string.ns_chat_delivery_queued
        ChatDeliveryState.Sending -> R.string.ns_chat_delivery_sending
        ChatDeliveryState.Relayed -> R.string.ns_chat_delivery_relayed
        ChatDeliveryState.Delivered -> R.string.ns_chat_delivery_delivered
        ChatDeliveryState.Failed -> R.string.ns_chat_delivery_retry
    }

private enum class ChatInboxMode {
    Channels,
    Direct,
}

private sealed class FudPromptUi {
    data class Confirm(
        val uri: FudUri,
    ) : FudPromptUi()

    data class Info(
        val messageRes: Int,
        val arg: String? = null,
    ) : FudPromptUi()
}

@Composable
internal fun MainActivity.AndroidChat(
    onChatSettings: () -> Unit,
    onPayInvoice: (uri: String, contact: String?) -> Unit,
) {
    val controller = LocalDarkfiChatController.current
    if (controller == null) {
        Text(
            text = stringResource(R.string.ns_chat_unavailable),
            modifier = Modifier.padding(24.dp),
        )
        return
    }
    val walletViewModel by viewModels<WalletViewModel>()
    val homeViewModel by viewModels<HomeViewModel>()
    val settingsViewModel by viewModels<SettingsViewModel>()
    val addresses by walletViewModel.addresses.collectAsStateWithLifecycle()
    val snapshot by walletViewModel.walletSnapshot.collectAsStateWithLifecycle()
    val transactions by walletViewModel.transactionSnapshot.collectAsStateWithLifecycle()
    val synchronizer by walletViewModel.synchronizer.collectAsStateWithLifecycle()
    val pendingThread by homeViewModel.pendingChatThreadFlow.collectAsStateWithLifecycle()
    val syncRefreshKey =
        "${synchronizer != null}:${snapshot?.processorInfo?.scannedBlocks ?: 0L}:" +
            "${snapshot?.status}:${transactions.size}"
    LaunchedEffect(controller, synchronizer) {
        controller.onPaymentRequestDelivered = { contact, address ->
            synchronizer?.shareClueKey(contact, address)
        }
    }
    ChatScreen(
        controller = controller,
        onChatSettings = onChatSettings,
        onPayInvoice = onPayInvoice,
        receiveAddress = addresses?.privateAddresses?.firstOrNull().orEmpty(),
        chainTip = snapshot?.processorInfo?.chainTip ?: 0L,
        syncStatusMessage = snapshot?.syncStatusMessage.orEmpty(),
        pendingThread = pendingThread,
        onConsumeThread = { homeViewModel.pendingChatThread = null },
        syncRefreshKey = syncRefreshKey,
        isReorging = snapshot?.status == DarkfiSyncStatus.REORG_DETECTED,
        resolveNotice = { raw -> synchronizer?.parsePaymentNotice(raw) },
        onShareClueKey = { contact, address -> synchronizer?.shareClueKey(contact, address) },
        onRescanForNotice = {
            if (DarkfiChatPreferences(applicationContext).unifomrV4Enabled) {
                settingsViewModel.setUnifomrV4Enabled(false)
            }
            walletViewModel.rescanBlockchain()
            Toast.makeText(this, R.string.dialog_rescan_initiated_title, Toast.LENGTH_SHORT).show()
        },
    )
}

@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod")
private fun ChatScreen(
    controller: DarkfiChatController,
    onChatSettings: () -> Unit,
    onPayInvoice: (uri: String, contact: String?) -> Unit,
    receiveAddress: String,
    chainTip: Long,
    syncStatusMessage: String,
    pendingThread: String?,
    onConsumeThread: () -> Unit,
    syncRefreshKey: Any = "",
    isReorging: Boolean = false,
    resolveNotice: suspend (String) -> DarkfiPaymentNotice? = { null },
    onShareClueKey: suspend (contact: String, address: String) -> DarkfiTransferResult<Boolean>? = { _, _ -> null },
    onRescanForNotice: () -> Unit = {},
) {
    val connectionState by controller.connectionState.collectAsStateWithLifecycle()
    val nodeStatus by controller.embeddedNodeStatus.collectAsStateWithLifecycle()
    val diagnosticText by controller.diagnosticDetail.collectAsStateWithLifecycle()
    val canContinueWithoutNym by controller.canContinueWithoutNym.collectAsStateWithLifecycle()
    val diagnostic = diagnosticText?.let { stringResource(it.resId) }
    val messages by controller.messagesByChannel.collectAsStateWithLifecycle()
    val dmConversations by controller.dmConversations.collectAsStateWithLifecycle()
    val dmContacts by controller.dmContacts.collectAsStateWithLifecycle()
    val localNhid by controller.nhid.collectAsStateWithLifecycle()

    var draft by remember { mutableStateOf("") }
    val drafts = remember { mutableMapOf<String, String>() }
    var inboxMode by remember { mutableStateOf(ChatInboxMode.Channels) }
    var selectedChannel by remember {
        mutableStateOf(controller.defaultChannels.firstOrNull() ?: "#nighthawk")
    }
    var selectedDmLabel by remember { mutableStateOf<String?>(null) }

    fun roomKey(
        mode: ChatInboxMode,
        channel: String,
        dm: String?
    ): String = ChatDrafts.key(mode == ChatInboxMode.Direct, channel, dm)

    fun openRoom(update: () -> Unit) {
        val previous = roomKey(inboxMode, selectedChannel, selectedDmLabel)
        val current = draft
        update()
        draft =
            ChatDrafts.switch(
                drafts,
                previous,
                roomKey(inboxMode, selectedChannel, selectedDmLabel),
                current,
            )
    }

    fun clearDraft() {
        ChatDrafts.clear(drafts, roomKey(inboxMode, selectedChannel, selectedDmLabel))
        draft = ""
    }

    var showNewDm by remember { mutableStateOf(false) }
    var newDmInitialPubkey by remember { mutableStateOf<String?>(null) }
    val pendingCardUri by com.nighthawkapps.lib.android.sdk.chat.PendingContactCard.pending
        .collectAsStateWithLifecycle()
    LaunchedEffect(pendingCardUri) {
        val pending = pendingCardUri
        if (!pending.isNullOrBlank()) {
            com.nighthawkapps.lib.android.sdk.chat.PendingContactCard
                .consume()
            newDmInitialPubkey = pending
            showNewDm = true
            inboxMode = ChatInboxMode.Direct
        }
    }
    var messageMenuTarget by remember { mutableStateOf<ChatChannelMessage?>(null) }
    var deleteDmLabel by remember { mutableStateOf<String?>(null) }
    var sharePubkeyChannel by remember { mutableStateOf<String?>(null) }
    var showNetworkHud by remember { mutableStateOf(false) }

    val outboundSlots by controller.outboundSlots.collectAsStateWithLifecycle()
    // Pushed by the BLE peer table on admit/forget so mesh bring-up moves the wave without polling.
    val meshPeerCount by NighthawkMeshService.hudPeerCountFlow.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val callSnap by com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.snapshot
        .collectAsStateWithLifecycle()
    var pendingCallAction by remember { mutableStateOf<((cameraGranted: Boolean) -> Unit)?>(null) }
    var pendingCallNeedsCamera by remember { mutableStateOf(false) }
    val callPermissionLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestMultiplePermissions(),
        ) { results ->
            val audioGranted =
                results[Manifest.permission.RECORD_AUDIO] == true ||
                    context.hasPermission(Manifest.permission.RECORD_AUDIO)
            val cameraGranted =
                results[Manifest.permission.CAMERA] == true ||
                    context.hasPermission(Manifest.permission.CAMERA)
            val action = pendingCallAction
            val wantedCamera = pendingCallNeedsCamera
            pendingCallAction = null
            pendingCallNeedsCamera = false
            if (!audioGranted) {
                Toast
                    .makeText(
                        context,
                        context.getString(R.string.ns_call_mic_needed),
                        Toast.LENGTH_SHORT,
                    ).show()
                return@rememberLauncherForActivityResult
            }
            if (wantedCamera && !cameraGranted) {
                Toast
                    .makeText(
                        context,
                        context.getString(R.string.ns_call_camera_off_audio_only),
                        Toast.LENGTH_SHORT,
                    ).show()
            }
            action?.invoke(cameraGranted)
        }

    fun runWithCallPermissions(
        needVideo: Boolean,
        onGranted: (cameraGranted: Boolean) -> Unit,
    ) {
        val hasAudio =
            context.hasPermission(Manifest.permission.RECORD_AUDIO)
        val hasCamera =
            !needVideo ||
                context.hasPermission(Manifest.permission.CAMERA)
        if (hasAudio && hasCamera) {
            onGranted(hasCamera)
            return
        }
        pendingCallNeedsCamera = needVideo
        pendingCallAction = onGranted
        val requested =
            buildList {
                if (!hasAudio) add(Manifest.permission.RECORD_AUDIO)
                if (needVideo && !hasCamera) add(Manifest.permission.CAMERA)
            }.toTypedArray()
        callPermissionLauncher.launch(requested)
    }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var meshOn by remember { mutableStateOf(false) }
    var tlsPinSummary by remember { mutableStateOf<String?>(null) }
    val chatPrefs = remember { DarkfiChatPreferences(context.applicationContext) }
    // Chat settings stops or starts the node, so read the switch again when its state changes.
    val darkircEnabled = remember(nodeStatus) { chatPrefs.runEmbeddedDarkirc }
    var selectedPrivacyNetwork by remember { mutableStateOf(SessionTransport.effective(chatPrefs)) }
    LaunchedEffect(showNetworkHud) {
        if (showNetworkHud) {
            selectedPrivacyNetwork = SessionTransport.effective(chatPrefs)
            withContext(Dispatchers.IO) {
                controller.refreshOutboundSlots()
                tlsPinSummary = formatTlsPinSummary(LightwalletTlsPin.pinBytesOrNull(context))
            }
        }
    }
    var threadDisplayNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var localDisplayName by remember { mutableStateOf("") }
    var pendingPublicInvoice by remember { mutableStateOf<String?>(null) }
    var pendingClearnetUrl by remember { mutableStateOf<String?>(null) }
    var showDrkComposer by remember { mutableStateOf(false) }
    var drkAddress by remember { mutableStateOf("") }
    var fudPrompt by remember { mutableStateOf<FudPromptUi?>(null) }

    LaunchedEffect(Unit) {
        val prefs = StandardPreferenceSingleton.getInstance(context.applicationContext)
        meshOn = StandardPreferenceKeys.IS_NIGHTHAWK_MESH_ENABLED.getValue(prefs)
        threadDisplayNames = ChatThreadDisplayNames.load(context)
        launch {
            StandardPreferenceKeys.IS_NIGHTHAWK_MESH_ENABLED.observe(prefs).collect { meshOn = it }
        }
        withContext(Dispatchers.IO) { controller.refreshDmStateFromDisk() }
        when (connectionState) {
            DarkfiChatConnectionState.Disconnected,
            DarkfiChatConnectionState.Error,
            DarkfiChatConnectionState.Degraded,
            -> controller.connectOrRetry()

            else -> Unit
        }
    }

    var wasConnected by remember { mutableStateOf<Boolean?>(null) }
    val chatLive =
        connectionState == DarkfiChatConnectionState.ConnectedDirect ||
            connectionState == DarkfiChatConnectionState.ConnectedViaTor ||
            connectionState == DarkfiChatConnectionState.ConnectedViaNym
    LaunchedEffect(chatLive) {
        val previous = wasConnected
        wasConnected = chatLive
        if (previous == false && chatLive) {
            NighthawkSounds.connected(context)
        }
    }
    var seenIncoming by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(messages) {
        val now = System.currentTimeMillis()
        val incoming =
            messages.values.flatten().filter { line ->
                ChatNotificationPolicy.shouldAlert(
                    isOutgoing = line.isOutgoing,
                    ownNick = controller.ircNickname,
                    nick = line.nick,
                    timestampMs = line.timestampMs,
                    nowMs = now,
                )
            }
        val ids = incoming.map { it.eventId }.toSet()
        val previous = seenIncoming
        seenIncoming = ids
        if (previous != null && (ids - previous).size == 1) {
            NighthawkSounds.chat(context)
        }
    }

    LaunchedEffect(connectionState, messages) {
        when (connectionState) {
            DarkfiChatConnectionState.ConnectedDirect,
            DarkfiChatConnectionState.ConnectedViaTor,
            DarkfiChatConnectionState.ConnectedViaNym,
            -> {
                // Native embedded node syncs history automatically
            }

            else -> {
                Unit
            }
        }
    }

    val publicChannels =
        remember(messages, controller.defaultChannels) {
            (messages.keys.filter { it.startsWith("#") } + controller.defaultChannels)
                .distinct()
                // Keep upstream autojoin order for defaults, then any extras alphabetically.
                .sortedWith(
                    compareBy<String> { ch ->
                        val idx = controller.defaultChannels.indexOf(ch)
                        if (idx >= 0) idx else Int.MAX_VALUE
                    }.thenBy { it },
                )
        }

    val dmLabels =
        remember(dmConversations, messages) {
            val fromStore = dmConversations.map { it.contactLabel }
            val fromMsgs = messages.keys.filter { !it.startsWith("#") }
            (fromStore + fromMsgs).distinct().sorted()
        }

    val wideChat = LocalConfiguration.current.screenWidthDp >= NighthawkChatColumnsWidth.value.toInt()
    val activeThreadKey =
        when (inboxMode) {
            ChatInboxMode.Channels -> {
                selectedChannel
            }

            ChatInboxMode.Direct -> {
                selectedDmLabel ?: if (wideChat) dmLabels.firstOrNull().orEmpty() else ""
            }
        }

    /** A public channel gets no receipt: it would tie the nickname to a payment. */
    fun pay(uri: String) {
        val contact = activeThreadKey.takeIf { inboxMode == ChatInboxMode.Direct && it.isNotBlank() }
        onPayInvoice(uri, contact)
    }

    val activeThreadSupportsWalletFrames =
        remember(inboxMode, activeThreadKey, dmConversations, dmContacts) {
            inboxMode == ChatInboxMode.Direct &&
                activeThreadKey.isNotBlank() &&
                controller.contactSupportsWalletFrames(activeThreadKey)
        }

    fun shareClueKeyNow(contact: String) {
        if (receiveAddress.isBlank()) return
        scope.launch {
            val result = onShareClueKey(contact, receiveAddress)
            val feedback =
                when (result) {
                    is DarkfiTransferResult.Success -> {
                        context.getString(
                            if (result.value) {
                                R.string.chat_share_clue_key_queued
                            } else {
                                R.string.chat_share_clue_key_already_shared
                            },
                        )
                    }

                    is DarkfiTransferResult.Failure -> {
                        context.getString(NativeUserError.clueKeyShareFailed())
                    }

                    null -> {
                        context.getString(R.string.ns_send_wallet_not_ready)
                    }
                }
            Toast.makeText(context, feedback, Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(pendingThread) {
        val thread = pendingThread?.trim().orEmpty()
        if (thread.isEmpty()) return@LaunchedEffect
        if (thread.startsWith("#")) {
            inboxMode = ChatInboxMode.Channels
            selectedChannel = thread
        } else {
            inboxMode = ChatInboxMode.Direct
            selectedDmLabel = thread
        }
        onConsumeThread()
    }
    LaunchedEffect(activeThreadKey) {
        localDisplayName = threadDisplayNames[activeThreadKey].orEmpty()
    }
    LaunchedEffect(inboxMode, activeThreadKey) {
        if (inboxMode == ChatInboxMode.Direct && activeThreadKey.isNotBlank()) {
            controller.markDmConversationRead(activeThreadKey)
        }
    }

    val isEncryptedThread =
        ChatChrome.threadIsEncrypted(
            isDirectInbox = inboxMode == ChatInboxMode.Direct,
            threadKey = activeThreadKey,
        )
    val myNick = controller.ircNickname

    SecureScreen()

    Row(modifier = Modifier.fillMaxSize()) {
        if (wideChat) {
            val leftColumnModifier =
                Modifier
                    .width(280.dp)
                    .fillMaxHeight()
                    .padding(start = 12.dp, top = 8.dp)
            if (inboxMode == ChatInboxMode.Channels) {
                LazyColumn(
                    modifier = leftColumnModifier,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(items = publicChannels, key = { it }) { ch ->
                        FilterChip(
                            selected = ch == selectedChannel,
                            onClick = { openRoom { selectedChannel = ch } },
                            label = { Text(text = ch) },
                        )
                    }
                }
            } else {
                DmConversationList(
                    dmLabels = dmLabels,
                    dmConversations = dmConversations,
                    messages = messages,
                    threadDisplayNames = threadDisplayNames,
                    selectedLabel = activeThreadKey.ifBlank { null },
                    onSelect = { label ->
                        openRoom { selectedDmLabel = label }
                        controller.markDmConversationRead(label)
                    },
                    onNewDm = {
                        newDmInitialPubkey = null
                        showNewDm = true
                    },
                    modifier = leftColumnModifier.padding(end = 8.dp),
                )
            }
        }
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(
                        start = 12.dp,
                        end = 12.dp,
                        top = if (LocalSketch.current == null) chatWordmarkClearance() else 8.dp,
                        bottom = 4.dp,
                    ).imePadding(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = inboxMode == ChatInboxMode.Channels,
                    onClick = { openRoom { inboxMode = ChatInboxMode.Channels } },
                    label = { Text(stringResource(R.string.ns_chat_mode_channels)) },
                )
                FilterChip(
                    selected = inboxMode == ChatInboxMode.Direct,
                    onClick = {
                        openRoom {
                            inboxMode = ChatInboxMode.Direct
                            if (wideChat && selectedDmLabel == null) {
                                selectedDmLabel = dmLabels.firstOrNull()
                            }
                        }
                    },
                    label = { Text(stringResource(R.string.ns_chat_mode_direct)) },
                )
            }
            // Own row so five IconButtons are not squeezed beside the chips on a phone.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // "+" opens a small menu: share this channel's public key, or start a DM.
                Box {
                    var showAddMenu by remember { mutableStateOf(false) }
                    IconButton(onClick = { showAddMenu = true }) {
                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.ns_chat_new_dm))
                    }
                    DropdownMenu(expanded = showAddMenu, onDismissRequest = { showAddMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.ns_chat_menu_public_key)) },
                            onClick = {
                                showAddMenu = false
                                sharePubkeyChannel = selectedChannel
                            },
                            enabled =
                                darkircEnabled &&
                                    inboxMode == ChatInboxMode.Channels &&
                                    selectedChannel.startsWith("#"),
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.ns_chat_new_dm)) },
                            onClick = {
                                showAddMenu = false
                                newDmInitialPubkey = null
                                showNewDm = true
                            },
                        )
                    }
                }
                IconButton(
                    onClick = {
                        val uri = DeepLinkUtil.buildPaymentRequestUri(receiveAddress) ?: return@IconButton
                        if (inboxMode == ChatInboxMode.Channels && activeThreadKey.startsWith("#")) {
                            pendingPublicInvoice = uri
                        } else if (activeThreadKey.isNotBlank()) {
                            controller.sendToChannel(activeThreadKey, uri)
                        }
                    },
                    enabled = receiveAddress.isNotBlank() && activeThreadKey.isNotBlank(),
                ) {
                    Icon(
                        Icons.Filled.RequestQuote,
                        contentDescription = stringResource(R.string.ns_chat_attach_request),
                    )
                }
                IconButton(
                    onClick = {
                        val fromDraft = draft.trim().takeIf { it.startsWith("drk:") }
                        val fromHistory =
                            messages[activeThreadKey]
                                .orEmpty()
                                .asReversed()
                                .firstOrNull { it.text.startsWith("drk:") }
                                ?.text
                        val uri = fromDraft ?: fromHistory
                        if (uri != null && DeepLinkUtil.getSendDeepLinkData(Uri.parse(uri)) != null) {
                            pay(uri)
                        } else {
                            Toast
                                .makeText(
                                    context,
                                    context.getString(R.string.ns_chat_pay_no_request),
                                    Toast.LENGTH_SHORT,
                                ).show()
                        }
                    },
                    enabled = activeThreadKey.isNotBlank(),
                ) {
                    Icon(
                        Icons.Filled.Payment,
                        contentDescription = stringResource(R.string.ns_chat_pay_invoice),
                    )
                }
                IconButton(onClick = { showNetworkHud = true }) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = stringResource(R.string.ns_chat_hud_title),
                    )
                }
                IconButton(onClick = onChatSettings) {
                    Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.ns_chat_settings_short))
                }
            }
            val activeCall = callSnap
            if (activeCall != null && activeCall.phase != NhCallSession.Phase.Idle) {
                CallStatusBanner(
                    snapshot = activeCall,
                    peerDisplayName = ChatThreadDisplayNames.display(threadDisplayNames, activeCall.peerLabel),
                    onOpenThread = {
                        openRoom {
                            inboxMode = ChatInboxMode.Direct
                            selectedDmLabel = activeCall.peerLabel
                        }
                        controller.markDmConversationRead(activeCall.peerLabel)
                    },
                    onAcceptAudio = {
                        runWithCallPermissions(needVideo = false) { _ ->
                            controller.answerActiveCall(withVideo = false)
                        }
                    },
                    onAcceptVideo = {
                        runWithCallPermissions(needVideo = true) { cameraGranted ->
                            controller.answerActiveCall(withVideo = cameraGranted)
                        }
                    },
                    onDecline = {
                        controller.hangupActiveCall()
                        controller.clearEndedCall()
                    },
                    onEnd = {
                        controller.hangupActiveCall()
                        controller.clearEndedCall()
                    },
                    onToggleMute = { controller.toggleCallMute() },
                    onToggleVideo = { controller.toggleCallVideo() },
                    onEndedCallDismiss = { controller.clearEndedCall() },
                )
                com.nighthawkapps.lib.android.ui.screen.chat.view.CallVideoStrip(
                    snapshot = activeCall,
                    controller = controller,
                )
            }
            if (canContinueWithoutNym) {
                ContinueWithoutNymNotice(onContinue = controller::continueWithoutNym)
            }
            if (showNetworkHud) {
                AlertDialog(
                    onDismissRequest = { showNetworkHud = false },
                    title = { Text(stringResource(R.string.ns_chat_hud_title)) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val privacyRoute =
                                when (connectionState) {
                                    DarkfiChatConnectionState.ConnectedViaNym -> {
                                        stringResource(R.string.ns_chat_route_nym)
                                    }

                                    DarkfiChatConnectionState.ConnectedViaTor -> {
                                        stringResource(R.string.ns_chat_route_tor)
                                    }

                                    DarkfiChatConnectionState.ConnectedDirect -> {
                                        stringResource(R.string.ns_chat_route_direct)
                                    }

                                    else -> {
                                        stringResource(R.string.ns_chat_route_none)
                                    }
                                }
                            Text(
                                text = stringResource(R.string.ns_chat_route_active, privacyRoute),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            CompactConnectionStatusBlock(
                                nodeStatus = nodeStatus,
                                connectionState = connectionState,
                                diagnostic = diagnostic,
                                nickname = controller.ircNickname,
                                showRetry =
                                    connectionState == DarkfiChatConnectionState.Disconnected ||
                                        connectionState == DarkfiChatConnectionState.Error,
                                onRetry = { controller.connectOrRetry() },
                                onToggleHud = {},
                            )
                            val chatPrefs =
                                remember(context) {
                                    DarkfiChatPreferences(context.applicationContext)
                                }
                            val directDisabled by
                                chatPrefs
                                    .observeDisableDirectConnection()
                                    .collectAsState(initial = chatPrefs.disableDirectConnection)
                            ChatNetworkHud(
                                slots = outboundSlots,
                                selectedNetwork = selectedPrivacyNetwork,
                                directDisabled = directDisabled,
                                onSelectNetwork = { network ->
                                    selectedPrivacyNetwork = network
                                    AppNymCoordinator.applyPrivacyNetworkAsync(
                                        context.applicationContext,
                                        network,
                                        AppWalletCoordinator.get(context.applicationContext),
                                    )
                                },
                            )
                            val connectedSlots = outboundSlots.count { it.state.name == "CONNECTED" }
                            Text(
                                text =
                                    stringResource(R.string.ns_chat_outbound_peers, connectedSlots, outboundSlots.size),
                                style = MaterialTheme.typography.labelSmall,
                            )
                            if (meshOn) {
                                Text(
                                    text = stringResource(R.string.ns_mesh_on_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                            Text(
                                text =
                                    if (chainTip > 0L) {
                                        stringResource(R.string.ns_chat_diag_height, chainTip)
                                    } else {
                                        stringResource(R.string.ns_chat_diag_height_unknown)
                                    },
                                style = MaterialTheme.typography.labelSmall,
                            )
                            if (syncStatusMessage.isNotBlank()) {
                                Text(
                                    text = stringResource(R.string.ns_chat_diag_sync_status, syncStatusMessage),
                                    style = MaterialTheme.typography.labelSmall,
                                    color =
                                        if (syncStatusMessage.contains("stale", ignoreCase = true) ||
                                            syncStatusMessage.contains("error", ignoreCase = true)
                                        ) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                )
                            }
                            Text(
                                text =
                                    tlsPinSummary?.let { pin ->
                                        stringResource(R.string.ns_chat_diag_tls_pin, pin)
                                    } ?: stringResource(R.string.ns_chat_diag_tls_unpinned),
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Text(
                                text = stringResource(R.string.ns_chat_diag_mesh, meshPeerCount),
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Text(
                                text =
                                    stringResource(
                                        if (isEncryptedThread) {
                                            R.string.ns_chat_direct_e2e
                                        } else {
                                            R.string.ns_chat_public_channel
                                        },
                                    ),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showNetworkHud = false }) {
                            Text(stringResource(R.string.ns_done))
                        }
                    },
                )
            }

            when (inboxMode) {
                ChatInboxMode.Channels -> {
                    if (!wideChat) {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(items = publicChannels, key = { it }) { ch ->
                                FilterChip(
                                    selected = ch == selectedChannel,
                                    onClick = { openRoom { selectedChannel = ch } },
                                    label = { Text(text = ch) },
                                )
                            }
                        }
                    }
                }

                ChatInboxMode.Direct -> {
                    if (!darkircEnabled) {
                        Text(
                            text = stringResource(R.string.ns_chat_dm_requires_embedded),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (!wideChat && selectedDmLabel == null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        DmConversationList(
                            dmLabels = dmLabels,
                            dmConversations = dmConversations,
                            messages = messages,
                            threadDisplayNames = threadDisplayNames,
                            selectedLabel = null,
                            onSelect = { label ->
                                openRoom { selectedDmLabel = label }
                                controller.markDmConversationRead(label)
                            },
                            onNewDm = {
                                newDmInitialPubkey = null
                                showNewDm = true
                            },
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )
                    } else if (activeThreadKey.isNotBlank()) {
                        val activeMeta = dmConversations.find { it.contactLabel == activeThreadKey }
                        DmConversationHeader(
                            contactLabel = activeThreadKey,
                            displayName = ChatThreadDisplayNames.display(threadDisplayNames, activeThreadKey),
                            peerNhId = activeMeta?.nhId,
                            peerPublicKeyBase58 = activeMeta?.peerPublicKeyBase58,
                            localNhId = localNhid,
                            localNick = myNick,
                            localDisplayName = localDisplayName,
                            showBack = !wideChat,
                            isOnline = chatLive,
                            onBack = { openRoom { selectedDmLabel = null } },
                            onLocalDisplayNameChange = { nextName ->
                                localDisplayName = nextName
                                scope.launch {
                                    ChatThreadDisplayNames.put(context, activeThreadKey, nextName)
                                    threadDisplayNames = ChatThreadDisplayNames.load(context)
                                }
                            },
                            onDeleteThread = { deleteDmLabel = activeThreadKey },
                            onAudioCall = {
                                if (!chatLive) {
                                    Toast.makeText(context, ChatText.CALL_CHAT_OFFLINE.resId, Toast.LENGTH_SHORT).show()
                                } else {
                                    runWithCallPermissions(needVideo = false) { _ ->
                                        controller.placeCall(activeThreadKey, video = false)
                                    }
                                }
                            },
                            onVideoCall = {
                                if (!chatLive) {
                                    Toast.makeText(context, ChatText.CALL_CHAT_OFFLINE.resId, Toast.LENGTH_SHORT).show()
                                } else {
                                    runWithCallPermissions(needVideo = true) { cameraGranted ->
                                        controller.placeCall(activeThreadKey, video = cameraGranted)
                                    }
                                }
                            },
                            canShareClueKey = activeThreadSupportsWalletFrames && receiveAddress.isNotBlank(),
                            onShareClueKey = { shareClueKeyNow(activeThreadKey) },
                        )
                    }
                }
            }

            val showingDmListOnly = inboxMode == ChatInboxMode.Direct && !wideChat && selectedDmLabel == null
            if (!showingDmListOnly) {
                Spacer(modifier = Modifier.height(8.dp))
                // DarkIRC stays on Connecting/Starting through Nym handshake, peer wait, static sync,
                // DAG sync, and history load. Hard errors keep their text but hide the wave.
                val showDagSyncWave = shouldShowChatFlowSyncWave(connectionState, nodeStatus)
                // A list per thread: the position in one must not count as reading in the next.
                val listState = key(activeThreadKey) { rememberLazyListState() }
                val threadMessages = messages[activeThreadKey].orEmpty()
                val visit =
                    rememberChatVisit(
                        threadKey = activeThreadKey,
                        listState = listState,
                        readMarks = controller.readMarks,
                        onRead = { controller.markThreadRead(activeThreadKey, it) },
                        onLeave = controller::flushReadMarks,
                    )
                val timeline =
                    remember(threadMessages, visit) {
                        ChatTimeline.group(
                            messages = threadMessages,
                            firstMissedId =
                                visit?.let { ChatReadLine.firstMissed(threadMessages, it.mark, it.openedAtMs) },
                        )
                    }
                ChatVisitScroll(visit, timeline, listState)

                if (showDagSyncWave) {
                    val connectCaption =
                        diagnostic?.takeIf { it.isNotBlank() }
                            ?: stringResource(chatStartupCaption(nodeStatus).resId)
                    // Real progress only: DAG/history messages, live peer slots, mesh peers.
                    // Until one of these moves, the wave runs its startup flight.
                    val connectedSlots = outboundSlots.count { it.state == OutboundPeerState.CONNECTED }
                    FlowSyncWave(
                        scannedBlocks =
                            chatFlowProgress(
                                messageCount = messages.values.sumOf { it.size },
                                connectedPeerSlots = connectedSlots,
                                meshPeers = if (meshOn) meshPeerCount else 0,
                            ),
                        unifomr = false,
                        statusMessage = connectCaption,
                        isActive = true,
                        colors =
                            com.nighthawkapps.lib.android.ui.design.component
                                .connectingFlowSyncWaveColors(),
                        // Chat progress is messages and peers, not bytes: no rates.
                        showRates = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // Single caption under the wave.
                    Text(
                        text = connectCaption,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                    )
                } else if (
                    connectionState == DarkfiChatConnectionState.Error ||
                    nodeStatus == EmbeddedDarkircNodeStatus.Failed
                ) {
                    diagnostic?.takeIf { it.isNotBlank() }?.let { errorLine ->
                        Text(
                            text = errorLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 4.dp),
                        )
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(
                        items = timeline,
                        key = { index, item ->
                            when (item) {
                                // Index-qualified: out-of-order DAG can insert duplicate
                                // epochDay separators and crash LazyColumn on key collision.
                                is ChatTimelineItem.DateSeparator -> "day-${item.epochDay}-$index"

                                is ChatTimelineItem.Message -> item.message.eventId

                                ChatTimelineItem.NewMessages -> "new-messages"
                            }
                        },
                        contentType = { _, item -> item::class },
                    ) { _, item ->
                        when (item) {
                            is ChatTimelineItem.DateSeparator -> {
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            ChatTimelineItem.NewMessages -> {
                                NewMessagesLine()
                            }

                            is ChatTimelineItem.Message -> {
                                ChatMessageLine(
                                    line = item.message,
                                    myNick = myNick,
                                    isEncryptedThread = isEncryptedThread,
                                    onLongPress = {
                                        if (!ChatWalletFrames.isPaymentNoticeFrame(item.message.text)) {
                                            messageMenuTarget = item.message
                                        }
                                    },
                                    onPayInvoice = ::pay,
                                    onClearnetLink = { url -> pendingClearnetUrl = url },
                                    onRetry = {
                                        controller.sendToChannel(item.message.channel, item.message.text)
                                    },
                                    syncRefreshKey = syncRefreshKey,
                                    isReorging = isReorging,
                                    resolveNotice = resolveNotice,
                                    onRescanForNotice = onRescanForNotice,
                                    onFudTap = { raw ->
                                        val uri = FudUri.parse(raw)
                                        when (
                                            FudTransferPolicy.decide(
                                                enabled = chatPrefs.allowFudTransfers,
                                                torReady =
                                                    connectionState == DarkfiChatConnectionState.ConnectedViaTor ||
                                                        connectionState == DarkfiChatConnectionState.ConnectedViaNym,
                                                meshOn = meshOn,
                                                uri = uri,
                                            )
                                        ) {
                                            FudTransferDecision.Allowed -> {
                                                uri?.let { fudPrompt = FudPromptUi.Confirm(it) }
                                            }

                                            FudTransferDecision.Disabled -> {
                                                fudPrompt = FudPromptUi.Info(R.string.ns_chat_fud_disabled)
                                            }

                                            FudTransferDecision.NeedsPrivateTransport -> {
                                                fudPrompt = FudPromptUi.Info(R.string.ns_chat_fud_needs_transport)
                                            }

                                            FudTransferDecision.Invalid -> {
                                                fudPrompt = FudPromptUi.Info(R.string.ns_chat_fud_invalid)
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        modifier = Modifier.heightIn(min = 48.dp),
                        onClick = {
                            val dmLabel = selectedDmLabel
                            scope.launch {
                                drkAddress =
                                    if (dmLabel != null) {
                                        withContext(Dispatchers.IO) {
                                            NighthawkContactStore.findByNick(context, dmLabel)?.walletAddress
                                        }.orEmpty()
                                    } else {
                                        ""
                                    }
                                showDrkComposer = true
                            }
                        },
                        enabled = activeThreadKey.isNotBlank(),
                    ) {
                        Text(stringResource(R.string.ns_chat_send_drk))
                    }
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier.weight(1f),
                        textStyle = WalletTheme.typography.chatMessage.copy(color = Color.Unspecified),
                        placeholder = { Text(text = stringResource(R.string.ns_chat_message_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions =
                            KeyboardActions(
                                onSend = {
                                    val text = draft.trim()
                                    if (text.isNotEmpty() && activeThreadKey.isNotBlank()) {
                                        controller.sendToChannel(activeThreadKey, text)
                                        clearDraft()
                                    }
                                },
                            ),
                        enabled = activeThreadKey.isNotBlank(),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            val text = draft.trim()
                            if (text.isNotEmpty() && activeThreadKey.isNotBlank()) {
                                controller.sendToChannel(activeThreadKey, text)
                                clearDraft()
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                        enabled = activeThreadKey.isNotBlank(),
                    ) {
                        Text(text = stringResource(R.string.ns_chat_send))
                    }
                }

                if (connectionState == DarkfiChatConnectionState.Degraded) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.ns_chat_fix_network_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    if (showDrkComposer) {
        DrkComposerDialog(
            receiveAddress = receiveAddress,
            payToAddress = drkAddress,
            onRequest = { uri ->
                showDrkComposer = false
                if (inboxMode == ChatInboxMode.Channels && activeThreadKey.startsWith("#")) {
                    pendingPublicInvoice = uri
                } else if (activeThreadKey.isNotBlank()) {
                    controller.sendToChannel(activeThreadKey, uri)
                }
            },
            onSend = { uri ->
                showDrkComposer = false
                pay(uri)
            },
            onDismiss = { showDrkComposer = false },
        )
    }

    if (pendingPublicInvoice != null) {
        AlertDialog(
            onDismissRequest = { pendingPublicInvoice = null },
            title = { Text(stringResource(R.string.ns_chat_attach_request)) },
            text = { Text(stringResource(R.string.ns_chat_public_pay_warning)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val uri = pendingPublicInvoice
                        pendingPublicInvoice = null
                        if (uri != null && activeThreadKey.isNotBlank()) {
                            controller.sendToChannel(activeThreadKey, uri)
                        }
                    },
                ) {
                    Text(stringResource(R.string.ns_chat_public_pay_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingPublicInvoice = null }) {
                    Text(stringResource(R.string.ns_cancel))
                }
            },
        )
    }

    pendingClearnetUrl?.let { url ->
        AlertDialog(
            onDismissRequest = { pendingClearnetUrl = null },
            title = { Text(stringResource(R.string.ns_chat_clearnet_link_title)) },
            text = { Text(stringResource(R.string.ns_chat_clearnet_link_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingClearnetUrl = null
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    },
                ) {
                    Text(stringResource(R.string.ns_chat_clearnet_open_browser))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingClearnetUrl = null
                        scope.launch(Dispatchers.Main) {
                            clipboard.setSensitivePlainText(context, url)
                            Toast
                                .makeText(context, R.string.ns_copied, Toast.LENGTH_SHORT)
                                .show()
                        }
                    },
                ) {
                    Text(stringResource(R.string.ns_chat_clearnet_copy_link))
                }
            },
        )
    }

    if (showNewDm) {
        ChatNewDmSheet(
            controller = controller,
            initialPeerPublicKey = newDmInitialPubkey,
            onDismiss = { showNewDm = false },
            onStarted = { label ->
                openRoom {
                    inboxMode = ChatInboxMode.Direct
                    selectedDmLabel = label
                }
            },
        )
    }

    messageMenuTarget?.let { target ->
        val detectedCard = DarkircDmPubkeyParser.parseCard(target.text)
        AlertDialog(
            onDismissRequest = { messageMenuTarget = null },
            title = { Text(target.nick) },
            text = { Text(target.text) },
            confirmButton = {
                Row {
                    TextButton(
                        onClick = {
                            scope.launch {
                                clipboard.setSensitivePlainText(context, target.text)
                                Toast
                                    .makeText(context, R.string.ns_chat_message_copied, Toast.LENGTH_SHORT)
                                    .show()
                            }
                            messageMenuTarget = null
                        },
                    ) {
                        Text(stringResource(R.string.ns_chat_copy_message))
                    }
                    if (detectedCard != null) {
                        TextButton(
                            onClick = {
                                messageMenuTarget = null
                                newDmInitialPubkey =
                                    when {
                                        // Hand the sheet the signed card itself: it verifies it
                                        // again and keeps the ML-KEM key. Rebuilding a link here
                                        // would drop the key and save a plain saltbox contact.
                                        detectedCard.signatureVerified -> {
                                            NhidBridge.extractCardUri(target.text) ?: target.text.trim()
                                        }

                                        else -> {
                                            detectedCard.publicKeyBase58
                                        }
                                    }
                                showNewDm = true
                            },
                        ) {
                            Text(stringResource(R.string.ns_chat_dm_action_start))
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { messageMenuTarget = null }) {
                    Text(stringResource(R.string.ns_cancel))
                }
            },
        )
    }

    deleteDmLabel?.let { label ->
        AlertDialog(
            onDismissRequest = { deleteDmLabel = null },
            title = { Text(stringResource(R.string.ns_chat_dm_delete)) },
            text = { Text(stringResource(R.string.ns_chat_dm_delete_confirm, label)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteDmLabel = null
                        scope.launch {
                            val ok = controller.removeDmContact(label).isSuccess
                            withContext(Dispatchers.Main) {
                                Toast
                                    .makeText(
                                        context,
                                        if (ok) {
                                            R.string.ns_chat_dm_removed_ok
                                        } else {
                                            R.string.ns_chat_dm_added_failed
                                        },
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                if (selectedDmLabel == label) {
                                    openRoom {
                                        selectedDmLabel =
                                            if (wideChat) dmLabels.firstOrNull { it != label } else null
                                    }
                                }
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.ns_chat_dm_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteDmLabel = null }) {
                    Text(stringResource(R.string.ns_cancel))
                }
            },
        )
    }

    sharePubkeyChannel?.let { channel ->
        AlertDialog(
            onDismissRequest = { sharePubkeyChannel = null },
            title = { Text(stringResource(R.string.ns_chat_dm_share_pubkey_title)) },
            text = { Text(stringResource(R.string.ns_chat_dm_share_pubkey_body, channel)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        sharePubkeyChannel = null
                        scope.launch {
                            val kp =
                                withContext(Dispatchers.IO) {
                                    controller.generateEphemeralDmShareKeypair()
                                }
                            if (kp != null) {
                                controller.sendToChannel(
                                    channel,
                                    DarkircDmPubkeyParser.formatShareLine(kp.myDmChachaPublicBase58),
                                )
                                Toast
                                    .makeText(
                                        context,
                                        R.string.ns_chat_dm_share_pubkey_ok,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.ns_chat_dm_share_pubkey_post))
                }
            },
            dismissButton = {
                TextButton(onClick = { sharePubkeyChannel = null }) {
                    Text(stringResource(R.string.ns_cancel))
                }
            },
        )
    }

    fudPrompt?.let { prompt ->
        when (prompt) {
            is FudPromptUi.Confirm -> {
                AlertDialog(
                    onDismissRequest = { fudPrompt = null },
                    title = { Text(stringResource(R.string.ns_chat_fud_confirm_title)) },
                    text = {
                        Text(stringResource(R.string.ns_chat_fud_confirm_body, prompt.uri.displayName))
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                runCatching {
                                    FudOfferInbox.queue(context.applicationContext.filesDir, prompt.uri)
                                }.onSuccess {
                                    fudPrompt =
                                        FudPromptUi.Info(
                                            R.string.ns_chat_fud_queued,
                                            prompt.uri.displayName,
                                        )
                                }.onFailure {
                                    fudPrompt = FudPromptUi.Info(R.string.ns_chat_fud_queue_failed)
                                }
                            },
                        ) {
                            Text(stringResource(R.string.ns_chat_fud_queue))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { fudPrompt = null }) {
                            Text(stringResource(R.string.ns_cancel))
                        }
                    },
                )
            }

            is FudPromptUi.Info -> {
                AlertDialog(
                    onDismissRequest = { fudPrompt = null },
                    title = { Text(stringResource(R.string.ns_chat_fud_confirm_title)) },
                    text = {
                        Text(
                            if (prompt.arg != null) {
                                stringResource(prompt.messageRes, prompt.arg)
                            } else {
                                stringResource(prompt.messageRes)
                            },
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { fudPrompt = null }) {
                            Text(stringResource(android.R.string.ok))
                        }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatMessageLine(
    line: ChatChannelMessage,
    myNick: String,
    isEncryptedThread: Boolean,
    onLongPress: () -> Unit,
    onPayInvoice: (String) -> Unit,
    onClearnetLink: (String) -> Unit,
    onRetry: () -> Unit,
    onFudTap: (String) -> Unit,
    syncRefreshKey: Any = "",
    isReorging: Boolean = false,
    resolveNotice: suspend (String) -> DarkfiPaymentNotice? = { null },
    onRescanForNotice: () -> Unit = {},
) {
    // Trust FFI isOutgoing only — nick string compare is spoofable (Fable 5.1 Fix 3).
    val isOwn = line.isOutgoing
    val deliveredIds by com.nighthawkapps.lib.android.sdk.chat.ChatDeliveryStore.delivered
        .collectAsState()
    val surfaceColor = MaterialTheme.colorScheme.surface
    val isDarkSurface =
        (surfaceColor.red * 0.299f + surfaceColor.green * 0.587f + surfaceColor.blue * 0.114f) < 0.5f
    val nickColor = chatNickColor(line.nick, myNick, dark = isDarkSurface)
    val bodyColor =
        if (isEncryptedThread) {
            if (isOwn) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        } else if (isOwn) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onBackground
        }
    val linkColor = MaterialTheme.colorScheme.primary
    val mutedColor = WalletTheme.colors.secondaryTitleText
    val chatMessage = WalletTheme.typography.chatMessage
    val chatNick = WalletTheme.typography.chatNick
    val chatMeta = WalletTheme.typography.chatMeta
    val time = ChatTimeline.gutterTime(line.timestampMs)
    val spans = remember(line.text) { ChatMessageLexer.lex(line.text) }
    val annotated =
        remember(line.text, spans, bodyColor, linkColor, mutedColor, chatMessage, chatMeta) {
            buildAnnotatedString {
                for (span in spans) {
                    when (span) {
                        is ChatInlineSpan.Text -> {
                            val start = length
                            append(span.value)
                            addStyle(
                                SpanStyle(
                                    color = bodyColor,
                                    fontFamily = chatMessage.fontFamily,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = chatMessage.fontSize,
                                    letterSpacing = 0.sp,
                                ),
                                start,
                                length,
                            )
                        }

                        is ChatInlineSpan.Url -> {
                            val start = length
                            append(span.url)
                            if (ChatLinkGuard.isClearnetHttp(span.url)) {
                                addLink(
                                    LinkAnnotation.Clickable(
                                        tag = "clearnet:${span.url}",
                                        styles =
                                            TextLinkStyles(
                                                SpanStyle(
                                                    color = linkColor,
                                                    textDecoration = TextDecoration.Underline,
                                                ),
                                            ),
                                        linkInteractionListener = {
                                            onClearnetLink(span.url)
                                        },
                                    ),
                                    start,
                                    length,
                                )
                            } else {
                                addLink(
                                    LinkAnnotation.Url(
                                        span.url,
                                        TextLinkStyles(
                                            SpanStyle(
                                                color = linkColor,
                                                textDecoration = TextDecoration.Underline,
                                            ),
                                        ),
                                    ),
                                    start,
                                    length,
                                )
                            }
                        }

                        is ChatInlineSpan.Fud -> {
                            val start = length
                            append(span.uri)
                            addStyle(
                                SpanStyle(
                                    color = mutedColor,
                                    fontFamily = chatMeta.fontFamily,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = chatMeta.fontSize,
                                ),
                                start,
                                length,
                            )
                        }
                    }
                }
            }
        }
    val rowModifier =
        if (isEncryptedThread) {
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (isOwn) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                ).padding(horizontal = 8.dp, vertical = 6.dp)
        } else {
            Modifier.fillMaxWidth()
        }
    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "${line.nick}:",
            style = chatNick,
            color = nickColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(80.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            if (!isOnlyChatPayment(line.text)) {
                SelectionContainer {
                    Text(
                        text = annotated,
                        style = chatMessage,
                        color = Color.Unspecified,
                    )
                }
            }
            if (ChatMessageLexer.hasFud(line.text)) {
                ChatMessageLexer.fudUris(line.text).forEach { uri ->
                    Text(
                        text = stringResource(R.string.ns_chat_fud_tap_to_queue),
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedColor,
                        modifier = Modifier.clickable { onFudTap(uri) },
                    )
                }
            }
            ChatInvoices.find(line.text)?.let { invoice ->
                val sketch = LocalSketch.current
                Column(
                    modifier =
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
                            ).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.ns_chat_payment_request),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    invoice.amount?.takeIf { it.isNotBlank() }?.let { amt ->
                        Text(
                            text = "$amt ${invoice.token ?: "DRK"}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Text(
                        text = invoice.address,
                        style = chatMeta,
                        color = mutedColor,
                        maxLines = 1,
                    )
                    invoice.memo?.takeIf { it.isNotBlank() }?.let { memo ->
                        Text(
                            text = memo,
                            style = MaterialTheme.typography.labelSmall,
                            color = mutedColor,
                            maxLines = 2,
                        )
                    }
                    if (!isOwn) {
                        Text(
                            text = stringResource(R.string.ns_chat_pay_invoice),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { onPayInvoice(invoice.uri) },
                        )
                    }
                }
            }
            if (isEncryptedThread && ChatWalletFrames.isPaymentNoticeFrame(line.text)) {
                ChatPaymentNoticeCard(
                    rawMessage = line.text,
                    syncRefreshKey = syncRefreshKey,
                    isReorging = isReorging,
                    resolveNotice = resolveNotice,
                    onRescan = onRescanForNotice,
                )
            }
            remember(line.text) { ChatReceiptCodec.parse(line.text) }?.let { card ->
                Text(
                    text = stringResource(receiptPhaseLabel(card.phase)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    text = stringResource(R.string.chat_receipt_unverified_badge),
                    style = chatMeta,
                    color = mutedColor,
                )
                Text(
                    text = "${card.amount} → ${card.address}",
                    style = chatMeta,
                    color = mutedColor,
                    maxLines = 1,
                )
                card.txId?.takeIf { it.isNotBlank() }?.let { tx ->
                    Text(
                        text = tx,
                        style = chatMeta,
                        color = mutedColor,
                        maxLines = 1,
                    )
                }
            }
            ChatDeliveryLabel.from(line.eventId, line.isOutgoing, deliveredIds)?.let { delivery ->
                Text(
                    text = stringResource(deliveryLabel(delivery)),
                    style = chatMeta,
                    color = mutedColor,
                    modifier =
                        Modifier.clickable(enabled = delivery == ChatDeliveryState.Failed) {
                            onRetry()
                        },
                )
            }
        }
        Text(
            text = time,
            style = chatMeta,
            color = mutedColor,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.End,
            modifier =
                Modifier
                    .width(40.dp)
                    .combinedClickable(onClick = {}, onLongClick = onLongPress),
        )
    }
}

/** The color of a name. The two drawn themes have their own eight, picked by the same hash. */
@Composable
private fun chatNickColor(
    nick: String,
    myNick: String,
    dark: Boolean,
): Color {
    val inks = NickInk.current()
    return when {
        inks == null -> Color(ChatChrome.nickArgb(nick, myNick, dark = dark))
        nick.equals("System", ignoreCase = true) -> WalletTheme.colors.secondaryTitleText
        ChatChrome.isOwnNick(nick, myNick) -> MaterialTheme.colorScheme.primary
        else -> inks[ChatChrome.peerNickIndex(nick) % inks.size]
    }
}

/** Chat never connects directly by itself: that shows the user's IP address to the chat servers. */
@Composable
private fun ContinueWithoutNymNotice(onContinue: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(
            text = stringResource(R.string.ns_chat_nym_unreachable),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onContinue) {
            Text(stringResource(R.string.splash_nym_continue_without))
        }
    }
}

@Composable
private fun CompactConnectionStatusBlock(
    nodeStatus: EmbeddedDarkircNodeStatus,
    connectionState: DarkfiChatConnectionState,
    diagnostic: String?,
    nickname: String,
    showRetry: Boolean,
    onRetry: () -> Unit,
    onToggleHud: () -> Unit,
) {
    val diagLines =
        remember(diagnostic) {
            diagnostic
                ?.lineSequence()
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.take(CONNECTION_STATUS_MAX_LINES)
                ?.toList()
                .orEmpty()
        }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleHud),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // The status dots stay visible, also while there is a detail line.
        if (nodeStatus != EmbeddedDarkircNodeStatus.NotUsed) {
            StatusDotLine(
                dot = { EmbeddedDarkircNodeStatusIndicator(nodeStatus = nodeStatus, size = 8.dp) },
                label = stringResource(embeddedNodeStatusTextRes(nodeStatus)),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            ChatConnectionStatusIndicator(ircState = connectionState, size = 8.dp)
            Text(
                text = stringResource(R.string.ns_chat_irc_status, chatConnectionLabel(connectionState)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (nickname.isNotBlank()) {
                Text(
                    text = nickname,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showRetry) {
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier.heightIn(max = 32.dp),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(
                        text = stringResource(R.string.ns_chat_retry),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        Text(
            text = chatConnectionSummary(connectionState),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        diagLines.forEach { line ->
            Text(
                text = line,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StatusDotLine(
    dot: @Composable () -> Unit,
    label: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        dot()
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

/**
 * Same rule as wallet [shouldShowFlowSyncWave]: show while the DarkIRC node is starting or
 * connecting (Nym handshake, peers, DAG catch-up, history). Hide once connected or on hard error.
 */
internal fun shouldShowChatFlowSyncWave(
    connectionState: DarkfiChatConnectionState,
    nodeStatus: EmbeddedDarkircNodeStatus,
): Boolean {
    if (connectionState.isConnected || connectionState == DarkfiChatConnectionState.Error) return false
    if (nodeStatus == EmbeddedDarkircNodeStatus.Failed) return false
    return connectionState == DarkfiChatConnectionState.Connecting ||
        nodeStatus == EmbeddedDarkircNodeStatus.Starting ||
        nodeStatus == EmbeddedDarkircNodeStatus.Running
}

/** Honest fallback caption before the daemon reports a phase. */
internal fun chatStartupCaption(nodeStatus: EmbeddedDarkircNodeStatus): ChatText =
    if (nodeStatus == EmbeddedDarkircNodeStatus.Starting) ChatText.STATUS_STARTING else ChatText.STATUS_CONNECTING

/** Monotonic-ish progress counter for the chat wave; weights match the old DAG sampling. */
internal fun chatFlowProgress(
    messageCount: Int,
    connectedPeerSlots: Int,
    meshPeers: Int,
): Long = messageCount * CHAT_FLOW_MESSAGE_WEIGHT + (connectedPeerSlots + meshPeers) * CHAT_FLOW_PEER_WEIGHT

@Composable
private fun chatConnectionSummary(state: DarkfiChatConnectionState): String =
    stringResource(
        R.string.ns_chat_connection_line,
        torRoutingLabel(),
        chatConnectionLabel(state),
    )

@Composable
private fun torRoutingLabel(): String {
    val context = LocalContext.current.applicationContext
    val prefs = remember { DarkfiChatPreferences(context) }
    return stringResource(
        when (prefs.privacyNetwork) {
            com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork.Nym -> R.string.ns_chat_transport_nym
            com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork.Tor -> R.string.ns_chat_transport_tor
            com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork.Direct -> R.string.ns_chat_transport_direct
        },
    )
}

@Composable
private fun chatConnectionLabel(state: DarkfiChatConnectionState): String =
    stringResource(
        when (state) {
            DarkfiChatConnectionState.Disconnected -> R.string.ns_chat_state_disconnected
            DarkfiChatConnectionState.Connecting -> R.string.ns_chat_state_connecting
            DarkfiChatConnectionState.ConnectedDirect -> R.string.ns_chat_state_connected_direct
            DarkfiChatConnectionState.ConnectedViaTor -> R.string.ns_chat_state_connected_tor
            DarkfiChatConnectionState.ConnectedViaNym -> R.string.ns_chat_state_connected_nym
            DarkfiChatConnectionState.Degraded -> R.string.ns_chat_state_degraded
            DarkfiChatConnectionState.Error -> R.string.ns_chat_state_error
        },
    )

@Composable
private fun NewMessagesLine() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
        Text(
            text = stringResource(R.string.ns_chat_new_messages),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
    }
}

internal fun shouldAutoScrollOnNewMessage(
    lastVisibleIndex: Int,
    totalItemsCount: Int,
): Boolean {
    if (totalItemsCount <= 0) return true
    return lastVisibleIndex >= (totalItemsCount - 3).coerceAtLeast(0)
}

internal fun formatTlsPinSummary(pinBytes: List<UByte>?): String? {
    val bytes = pinBytes?.takeIf { it.isNotEmpty() } ?: return null
    val hex = bytes.take(8).joinToString("") { "%02x".format(it.toInt()) }
    return "sha256:$hex..."
}

// Bottom edge of the NIGHTHAWK wordmark in the 1920x896 wallpaper that Cyberpunk had,
// in image pixels, plus a small gap.
private const val WALLPAPER_WIDTH_PX = 1920f
private const val WALLPAPER_HEIGHT_PX = 896f
private const val WORDMARK_BOTTOM_PX = 92f

/**
 * Top padding of the chat header in the plain themes. It comes from the wordmark of a wallpaper
 * that is gone: the two drawn themes start higher, and the others keep the place they had.
 */
@Composable
private fun chatWordmarkClearance(): Dp {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val statusBarTop = WindowInsets.statusBars.getTop(density)
    val scale = max(window.width / WALLPAPER_WIDTH_PX, window.height / WALLPAPER_HEIGHT_PX)
    val clearance = with(density) { (WORDMARK_BOTTOM_PX * scale - statusBarTop).toDp() }
    return clearance.coerceAtLeast(8.dp)
}

private fun Context.hasPermission(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

package com.nighthawkapps.lib.android.ui.screen.navigation

import android.net.Uri
import androidx.activity.viewModels
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.nighthawkapps.lib.android.global.DeepLinkUtil
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.android.ui.MainActivity
import com.nighthawkapps.lib.android.ui.NavigationArguments
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.ShortcutAction
import com.nighthawkapps.lib.android.ui.design.component.BodySmall
import com.nighthawkapps.lib.android.ui.design.theme.LocalCyberpunkChrome
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.screen.about.nighthawk.AndroidAboutView
import com.nighthawkapps.lib.android.ui.screen.advancesetting.AndroidAdvancedSetting
import com.nighthawkapps.lib.android.ui.screen.changeserver.AndroidChangeServer
import com.nighthawkapps.lib.android.ui.screen.chat.AndroidChat
import com.nighthawkapps.lib.android.ui.screen.chat.AndroidChatSettings
import com.nighthawkapps.lib.android.ui.screen.dao.AndroidDaoDetail
import com.nighthawkapps.lib.android.ui.screen.dao.AndroidDaoHub
import com.nighthawkapps.lib.android.ui.screen.dao.AndroidDaoProposalDetail
import com.nighthawkapps.lib.android.ui.screen.dex.DexComingSoonView
import com.nighthawkapps.lib.android.ui.screen.fiatcurrency.AndroidFiatCurrency
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.HomeViewModel
import com.nighthawkapps.lib.android.ui.screen.navigation.ArgumentKeys.DAO_NAME
import com.nighthawkapps.lib.android.ui.screen.navigation.ArgumentKeys.IS_PIN_SETUP
import com.nighthawkapps.lib.android.ui.screen.navigation.ArgumentKeys.PROPOSAL_BULLA
import com.nighthawkapps.lib.android.ui.screen.navigation.ArgumentKeys.TRANSACTION_DETAILS_ID
import com.nighthawkapps.lib.android.ui.screen.navigation.ArgumentKeys.VERIFY_PIN_TO_DISABLE
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.ABOUT
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.ADVANCED_SETTING
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.CHANGE_SERVER
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.CHAT_SETTINGS
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.DAO_DETAIL
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.DAO_HUB
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.DAO_PROPOSAL
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.FIAT_CURRENCY
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.MESH_SETTINGS
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.PIN
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.RECEIVE_MONEY
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.RECEIVE_QR_CODES
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.REQUEST_MONEY
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.SCAN
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.SECURITY
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.SEND_MONEY
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.SETTING_BACK_UP_WALLET
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.SYNC_NOTIFICATION
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.TOP_UP
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.TOR_NETWORK_SETTINGS
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.TRANSACTION_DETAILS
import com.nighthawkapps.lib.android.ui.screen.navigation.NavigationTargets.TRANSACTION_HISTORY
import com.nighthawkapps.lib.android.ui.screen.pin.AndroidPin
import com.nighthawkapps.lib.android.ui.screen.receive.nighthawk.AndroidReceive
import com.nighthawkapps.lib.android.ui.screen.receiveqrcodes.AndroidReceiveQrCodes
import com.nighthawkapps.lib.android.ui.screen.request.WrapRequest
import com.nighthawkapps.lib.android.ui.screen.scan.WrapScanValidator
import com.nighthawkapps.lib.android.ui.screen.security.AndroidSecurity
import com.nighthawkapps.lib.android.ui.screen.send.model.SendArgumentsWrapper
import com.nighthawkapps.lib.android.ui.screen.send.nighthawk.AndroidSend
import com.nighthawkapps.lib.android.ui.screen.settingbackupwallet.AndroidSettingBackUpWallet
import com.nighthawkapps.lib.android.ui.screen.settings.nighthawk.AndroidMeshSettings
import com.nighthawkapps.lib.android.ui.screen.settings.nighthawk.AndroidSettings
import com.nighthawkapps.lib.android.ui.screen.settings.nighthawk.AndroidTorNetworkSettings
import com.nighthawkapps.lib.android.ui.screen.settings.nighthawk.model.NighthawkSettingsNavigationCallbacks
import com.nighthawkapps.lib.android.ui.screen.syncnotification.AndroidSyncNotification
import com.nighthawkapps.lib.android.ui.screen.topup.AndroidTopUp
import com.nighthawkapps.lib.android.ui.screen.transactiondetails.AndroidTransactionDetails
import com.nighthawkapps.lib.android.ui.screen.transactionhistory.AndroidTransactionHistory
import com.nighthawkapps.lib.android.ui.screen.wallet.AndroidWallet
import kotlinx.collections.immutable.persistentListOf

@Composable
@Suppress("LongMethod")
internal fun MainActivity.MainNavigation(
    navHostController: NavHostController,
    paddingValues: PaddingValues,
) {
    val homeViewModel by viewModels<HomeViewModel>()
    val pendingDeepLinkUri by homeViewModel.intentDataUriForDeepLinkFlow.collectAsStateWithLifecycle()
    val pendingShortcutAction by homeViewModel.shortcutActionFlow.collectAsStateWithLifecycle()
    val pendingChatThread by homeViewModel.pendingChatThreadFlow.collectAsStateWithLifecycle()
    val callSnap by com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.snapshot
        .collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    // Banner answer outside Chat: prompt for mic (and camera for video) like the Chat screen does.
    var pendingAnswerVideo by remember { mutableStateOf<Boolean?>(null) }
    val answerPermissionLauncher =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts
                .RequestMultiplePermissions(),
        ) { _ ->
            val wantVideo = pendingAnswerVideo ?: return@rememberLauncherForActivityResult
            pendingAnswerVideo = null
            if (!hasPermission(context, android.Manifest.permission.RECORD_AUDIO)) {
                android.widget.Toast
                    .makeText(
                        context,
                        "Microphone permission is required for encrypted calls.",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                return@rememberLauncherForActivityResult
            }
            com.nighthawkapps.lib.android.sdk.chat.DarkfiChatController
                .getOrCreate(context)
                .answerActiveCall(withVideo = wantVideo && hasPermission(context, android.Manifest.permission.CAMERA))
        }
    val answerWithPermissions: (Boolean) -> Unit = { wantVideo ->
        val missing =
            buildList {
                if (!hasPermission(context, android.Manifest.permission.RECORD_AUDIO)) {
                    add(android.Manifest.permission.RECORD_AUDIO)
                }
                if (wantVideo && !hasPermission(context, android.Manifest.permission.CAMERA)) {
                    add(android.Manifest.permission.CAMERA)
                }
            }
        if (missing.isEmpty()) {
            com.nighthawkapps.lib.android.sdk.chat.DarkfiChatController
                .getOrCreate(context)
                .answerActiveCall(withVideo = wantVideo)
        } else {
            pendingAnswerVideo = wantVideo
            answerPermissionLauncher.launch(missing.toTypedArray())
        }
    }
    val navBackStackEntry by navHostController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    // NhCallRinger's listener is installed once in AppDaemonCoordinator (Application.onCreate).
    // Do not reinstall here: a per-activity replay can restart the ring after answer.

    LaunchedEffect(callSnap?.phase) {
        val phase = callSnap?.phase
        if (phase == com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Phase.Ended) {
            kotlinx.coroutines.delay(1_200)
            com.nighthawkapps.lib.android.sdk.chat.DarkfiChatController
                .getOrCreate(context)
                .clearEndedCall()
        }
    }

    LaunchedEffect(pendingChatThread) {
        if (!pendingChatThread.isNullOrBlank()) {
            navHostController.navigateBottomDestination(BottomNavItem.Chat.route)
        }
    }

    LaunchedEffect(pendingShortcutAction) {
        val action = pendingShortcutAction ?: return@LaunchedEffect
        homeViewModel.shortcutAction = null
        when (action) {
            ShortcutAction.SEND_MONEY_SCAN_QR_CODE -> {
                navHostController.navigateJustOnce(SEND_MONEY)
            }

            ShortcutAction.RECEIVE_MONEY_QR_CODE -> {
                navHostController.navigateJustOnce(RECEIVE_QR_CODES)
            }
        }
    }

    LaunchedEffect(pendingDeepLinkUri) {
        val uri = pendingDeepLinkUri ?: return@LaunchedEffect
        if (DeepLinkUtil.isNighthawkCard(uri)) {
            com.nighthawkapps.lib.android.sdk.chat.PendingContactCard.raw = uri.toString()
            homeViewModel.intentDataUriForDeepLink = null
            navHostController.navigateBottomDestination(BottomNavItem.Chat.route)
            return@LaunchedEffect
        }
        val sendDeepLinkData = DeepLinkUtil.getSendDeepLinkData(uri)
        homeViewModel.intentDataUriForDeepLink = null
        if (sendDeepLinkData != null) {
            homeViewModel.sendDeepLinkData = sendDeepLinkData
            navHostController.navigateJustOnce(SEND_MONEY)
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
        val nonChatCall = callSnap
        if (currentRoute != BottomNavItem.Chat.route &&
            nonChatCall != null &&
            nonChatCall.phase != com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession.Phase.Idle
        ) {
            val chatController =
                com.nighthawkapps.lib.android.sdk.chat.DarkfiChatController
                    .getOrCreate(context)
            com.nighthawkapps.lib.android.ui.screen.chat.view.CallStatusBanner(
                snapshot = nonChatCall,
                peerDisplayName = nonChatCall.peerLabel,
                onOpenThread = {
                    homeViewModel.pendingChatThread = nonChatCall.peerLabel
                    navHostController.navigateBottomDestination(BottomNavItem.Chat.route)
                },
                onAcceptAudio = {
                    homeViewModel.pendingChatThread = nonChatCall.peerLabel
                    navHostController.navigateBottomDestination(BottomNavItem.Chat.route)
                    answerWithPermissions(false)
                },
                onAcceptVideo = {
                    homeViewModel.pendingChatThread = nonChatCall.peerLabel
                    navHostController.navigateBottomDestination(BottomNavItem.Chat.route)
                    answerWithPermissions(true)
                },
                onDecline = {
                    chatController.declineActiveCall()
                    chatController.clearEndedCall()
                },
                onEnd = {
                    chatController.hangupActiveCall()
                    chatController.clearEndedCall()
                },
                onToggleMute = { chatController.toggleCallMute() },
                onToggleVideo = { chatController.toggleCallVideo() },
                onDismissEnded = { chatController.clearEndedCall() },
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }

        NavHost(navController = navHostController, startDestination = BottomNavItem.Chat.route, modifier = Modifier.weight(1f)) {
            composable(BottomNavItem.Chat.route) {
                AndroidChat(
                    onChatSettings = { navHostController.navigateJustOnce(CHAT_SETTINGS) },
                    onPayInvoice = { uri ->
                        homeViewModel.sendDeepLinkData =
                            DeepLinkUtil.getSendDeepLinkData(Uri.parse(uri))
                        if (homeViewModel.sendDeepLinkData != null) {
                            navHostController.navigateJustOnce(SEND_MONEY)
                        }
                    },
                )
            }
            composable(BottomNavItem.Wallet.route) { backStackEntry ->
                AndroidWallet(
                    sendArgumentsWrapper = getScanSavedData(backStackEntry = backStackEntry),
                    onAddressQrCodes = { navHostController.navigateJustOnce(RECEIVE_QR_CODES) },
                    onTransactionDetail = {
                        navHostController.navigateJustOnce(
                            NavigationTargets.navigationRouteTransactionDetails(transactionId = it)
                        )
                    },
                    onViewTransactionHistory = { navHostController.navigateJustOnce(TRANSACTION_HISTORY) },
                    onSendFromDeepLink = { navHostController.navigateJustOnce(SEND_MONEY) },
                    onScanToSend = {
                        navHostController.navigateJustOnce(SCAN)
                    },
                    onSendToken = { tokenId ->
                        navHostController.navigateJustOnce(SEND_MONEY)
                        runCatching {
                            navHostController.getBackStackEntry(SEND_MONEY).savedStateHandle[NavigationArguments.SEND_TOKEN_ID] =
                                tokenId
                        }
                    },
                    onSendMoney = { navHostController.navigateJustOnce(SEND_MONEY) },
                    onReceiveMoney = { navHostController.navigateJustOnce(RECEIVE_MONEY) },
                    onRequestMoney = { navHostController.navigateJustOnce(REQUEST_MONEY) },
                )
                removeScanSavedData(backStackEntry = backStackEntry)
            }
            composable(BottomNavItem.Dex.route) {
                DexComingSoonView()
            }
            composable(BottomNavItem.DaoHub.route) {
                AndroidDaoHub(
                    onOpenDao = { name ->
                        navHostController.navigateJustOnce(NavigationTargets.navigationRouteDaoDetail(name))
                    },
                )
            }
            composable(BottomNavItem.Settings.route) {
                AndroidSettings(
                    navigation =
                        NighthawkSettingsNavigationCallbacks(
                            onChatSettings = { navHostController.navigateJustOnce(CHAT_SETTINGS) },
                            onMeshSettings = { navHostController.navigateJustOnce(MESH_SETTINGS) },
                            onTorNetworkSettings = { navHostController.navigateJustOnce(TOR_NETWORK_SETTINGS) },
                            onSyncNotifications = { navHostController.navigateJustOnce(SYNC_NOTIFICATION) },
                            onFiatCurrency = { navHostController.navigateJustOnce(FIAT_CURRENCY) },
                            onSecurity = { navHostController.navigateJustOnce(SECURITY) },
                            onBackupWallet = { navHostController.navigateJustOnce(SETTING_BACK_UP_WALLET) },
                            onAdvancedSetting = { navHostController.navigateJustOnce(ADVANCED_SETTING) },
                            onChangeServer = { navHostController.navigateJustOnce(CHANGE_SERVER) },
                            onAbout = { navHostController.navigateJustOnce(ABOUT) },
                            onTopUp = { navHostController.navigateJustOnce(TOP_UP) },
                        ),
                    onSetPin = {
                        navHostController.navigateJustOnce(NavigationTargets.navigateToPinScreen(isPinSetUp = true))
                    },
                    onDisablePin = {
                        navHostController.navigateJustOnce(
                            NavigationTargets.navigateToPinScreen(verifyToDisable = true),
                        )
                    },
                )
            }
            composable(SEND_MONEY) { backStackEntry ->
                NighthawkReadableColumn {
                    AndroidSend(
                        onBack = { navHostController.popBackStackJustOnce(SEND_MONEY) },
                        onTopUpWallet = {
                            navHostController.navigateJustOnce(TOP_UP)
                        },
                        navigateTo = { navHostController.popBackStack(it, false) },
               /* onMoreDetails = {
                    navHostController.popBackStack(BottomNavItem.Wallet.route, false)
                    navHostController.navigateJustOnce(NavigationTargets.navigationRouteTransactionDetails(transactionId = it))
                },*/
                        onScan = { navHostController.navigateJustOnce(SCAN) },
                        sendArgumentsWrapper = getScanSavedData(backStackEntry = backStackEntry)
                    )
                }
                removeScanSavedData(backStackEntry = backStackEntry)
            }
            composable(RECEIVE_MONEY) {
                NighthawkReadableColumn {
                    AndroidReceive(
                        onBack = { navHostController.popBackStackJustOnce(RECEIVE_MONEY) },
                        onShowQrCode = { navHostController.navigateJustOnce(RECEIVE_QR_CODES) },
                        onTopUpWallet = {
                            navHostController.navigateJustOnce(TOP_UP)
                        }
                    )
                }
            }
            composable(REQUEST_MONEY) {
                NighthawkReadableColumn {
                    WrapRequest(goBack = { navHostController.popBackStackJustOnce(REQUEST_MONEY) })
                }
            }
            composable(TOP_UP) {
                AndroidTopUp(
                    onBack = { navHostController.popBackStackJustOnce(TOP_UP) }
                )
            }
            composable(DAO_HUB) {
                // Legacy stack entry — prefer DaoHub tab; keep for deep links.
                AndroidDaoHub(
                    onBack = { navHostController.popBackStackJustOnce(DAO_HUB) },
                    onOpenDao = { name ->
                        navHostController.navigateJustOnce(NavigationTargets.navigationRouteDaoDetail(name))
                    },
                )
            }
            composable(
                route = DAO_DETAIL,
                arguments =
                    listOf(
                        navArgument(DAO_NAME) {
                            type = NavType.StringType
                            nullable = false
                        },
                    ),
            ) {
                val daoName = Uri.decode(it.arguments?.getString(DAO_NAME).orEmpty())
                AndroidDaoDetail(
                    daoName = daoName,
                    onBack = { navHostController.popBackStack() },
                    onOpenProposal = { bulla ->
                        navHostController.navigateJustOnce(NavigationTargets.navigationRouteDaoProposal(bulla))
                    },
                )
            }
            composable(
                route = DAO_PROPOSAL,
                arguments =
                    listOf(
                        navArgument(PROPOSAL_BULLA) {
                            type = NavType.StringType
                            nullable = false
                        },
                    ),
            ) {
                val proposalBulla = Uri.decode(it.arguments?.getString(PROPOSAL_BULLA).orEmpty())
                AndroidDaoProposalDetail(
                    proposalBullaB58 = proposalBulla,
                    onBack = { navHostController.popBackStack() },
                )
            }
            composable(
                route = TRANSACTION_DETAILS,
                arguments =
                    listOf(
                        navArgument(TRANSACTION_DETAILS_ID) {
                            type = NavType.StringType
                            nullable = false
                        }
                    )
            ) {
                AndroidTransactionDetails(
                    transactionId = it.arguments?.getString(TRANSACTION_DETAILS_ID, "") ?: "",
                    onBack = { navHostController.popBackStack() }
                )
            }
            composable(RECEIVE_QR_CODES) {
                AndroidReceiveQrCodes(
                    onBack = { navHostController.popBackStackJustOnce(RECEIVE_QR_CODES) },
                    onSeeMoreTopUpOption = {
                        navHostController.navigateJustOnce(TOP_UP)
                    }
                )
            }
            composable(SCAN) {
                WrapScanValidator(
                    onScanValid = { address, amountDisplay, memo ->
                        Twig.debug { "OnScanValid: $address" }
                        navHostController.previousBackStackEntry?.savedStateHandle?.apply {
                            set(NavigationArguments.SEND_RECIPIENT_ADDRESS, address)
                            if (!amountDisplay.isNullOrBlank()) {
                                set(NavigationArguments.SEND_AMOUNT, amountDisplay)
                            }
                            if (memo != null) {
                                set(NavigationArguments.SEND_MEMO, memo)
                            }
                        }
                        navHostController.popBackStackJustOnce(SCAN)
                    },
                    goBack = { navHostController.popBackStackJustOnce(SCAN) }
                )
            }
            composable(TRANSACTION_HISTORY) {
                AndroidTransactionHistory(
                    onBack = { navHostController.popBackStackJustOnce(TRANSACTION_HISTORY) },
                    onTransactionDetail = {
                        navHostController.navigateJustOnce(
                            NavigationTargets.navigationRouteTransactionDetails(transactionId = it)
                        )
                    }
                )
            }

            composable(
                route = PIN,
                arguments =
                    listOf(
                        navArgument(IS_PIN_SETUP) {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                        navArgument(VERIFY_PIN_TO_DISABLE) {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                    )
            ) {
                AndroidPin(
                    isPinSetup = it.arguments?.getBoolean(IS_PIN_SETUP, false) ?: false,
                    verifyPinToDisable = it.arguments?.getBoolean(VERIFY_PIN_TO_DISABLE, false) ?: false,
                    onBack = { navHostController.popBackStack() }
                )
            }
            composable(SYNC_NOTIFICATION) {
                AndroidSyncNotification(
                    onBack = { navHostController.popBackStackJustOnce(SYNC_NOTIFICATION) }
                )
            }
            composable(FIAT_CURRENCY) {
                AndroidFiatCurrency(
                    onBack = { navHostController.popBackStackJustOnce(FIAT_CURRENCY) }
                )
            }
            composable(SECURITY) {
                AndroidSecurity(
                    onBack = { navHostController.popBackStackJustOnce(SECURITY) },
                    onSetPin = { navHostController.navigateJustOnce(NavigationTargets.navigateToPinScreen(isPinSetUp = true)) },
                    onDisablePin = {
                        navHostController.navigateJustOnce(
                            NavigationTargets.navigateToPinScreen(verifyToDisable = true),
                        )
                    },
                )
            }
            composable(SETTING_BACK_UP_WALLET) {
                NighthawkReadableColumn {
                    AndroidSettingBackUpWallet(
                        onBack = { navHostController.popBackStackJustOnce(SETTING_BACK_UP_WALLET) }
                    )
                }
            }
            composable(ABOUT) {
                AndroidAboutView(
                    onBack = { navHostController.popBackStackJustOnce(ABOUT) }
                )
            }
            composable(ADVANCED_SETTING) {
                AndroidAdvancedSetting(
                    onBack = { navHostController.popBackStackJustOnce(ADVANCED_SETTING) }
                )
            }

            composable(CHANGE_SERVER) {
                AndroidChangeServer(
                    onBack = { navHostController.popBackStackJustOnce(CHANGE_SERVER) }
                )
            }
            composable(CHAT_SETTINGS) {
                AndroidChatSettings(
                    onBack = { navHostController.popBackStackJustOnce(CHAT_SETTINGS) },
                )
            }
            composable(TOR_NETWORK_SETTINGS) {
                AndroidTorNetworkSettings(onBack = { navHostController.popBackStackJustOnce(TOR_NETWORK_SETTINGS) })
            }
            composable(MESH_SETTINGS) {
                AndroidMeshSettings(onBack = { navHostController.popBackStackJustOnce(MESH_SETTINGS) })
            }
        }
    }
}

private fun hasPermission(
    context: android.content.Context,
    permission: String,
): Boolean =
    androidx.core.content.ContextCompat
        .checkSelfPermission(context, permission) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED

private fun getScanSavedData(backStackEntry: NavBackStackEntry) =
    SendArgumentsWrapper(
        recipientAddress = backStackEntry.savedStateHandle[NavigationArguments.SEND_RECIPIENT_ADDRESS],
        amount = backStackEntry.savedStateHandle[NavigationArguments.SEND_AMOUNT],
        memo = backStackEntry.savedStateHandle[NavigationArguments.SEND_MEMO],
        tokenId = backStackEntry.savedStateHandle[NavigationArguments.SEND_TOKEN_ID],
    )

private fun removeScanSavedData(backStackEntry: NavBackStackEntry) {
    backStackEntry.savedStateHandle.remove<String>(NavigationArguments.SEND_RECIPIENT_ADDRESS)
    backStackEntry.savedStateHandle.remove<String>(NavigationArguments.SEND_AMOUNT)
    backStackEntry.savedStateHandle.remove<String>(NavigationArguments.SEND_MEMO)
    backStackEntry.savedStateHandle.remove<String>(NavigationArguments.SEND_TOKEN_ID)
}

@Composable
internal fun BottomNavigation(navController: NavController) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomNavBar = destinationsWithBottomBar.any { it.contentEquals(currentRoute, true) }
    if (showBottomNavBar) {
        val cyberpunk = LocalCyberpunkChrome.current
        NavigationBar(
            containerColor = WalletTheme.colors.navigationContainer,
            tonalElevation = if (cyberpunk) 0.dp else NavigationBarDefaults.Elevation,
            windowInsets = NavigationBarDefaults.windowInsets,
        ) {
            navItemList.forEach { bottomNavItem ->
                val selected = isBottomNavItemSelected(bottomNavItem.route, currentRoute)
                val marker = MaterialTheme.colorScheme.primary
                NavigationBarItem(
                    modifier =
                        if (selected) {
                            Modifier.drawBehind {
                                val barWidth = size.width * 0.8f
                                drawRect(
                                    color = marker,
                                    topLeft = Offset((size.width - barWidth) / 2f, 0f),
                                    size = Size(barWidth, 4.dp.toPx()),
                                )
                            }
                        } else {
                            Modifier
                        },
                    selected = selected,
                    onClick = { navController.navigateBottomDestination(bottomNavItem.route) },
                    icon = { Icon(painter = painterResource(id = bottomNavItem.icon), contentDescription = bottomNavItem.route) },
                    enabled = true,
                    label = { BodySmall(text = stringResource(id = bottomNavItem.title)) },
                    alwaysShowLabel = true,
                    colors =
                        NavigationBarItemDefaults.colors(
                            selectedIconColor = marker,
                            selectedTextColor = marker,
                            indicatorColor = Color.Transparent,
                            unselectedIconColor = WalletTheme.colors.navigationIcon,
                            unselectedTextColor = WalletTheme.colors.navigationIcon,
                        )
                )
            }
        }
    }
}

sealed class BottomNavItem(
    val route: String,
    @StringRes val title: Int,
    @DrawableRes val icon: Int
) {
    object Chat : BottomNavItem("Chat", R.string.ns_chat, R.drawable.ic_icon_chat)

    object Wallet : BottomNavItem("Wallet", R.string.ns_wallet, R.drawable.ic_icon_wallet)

    object Dex : BottomNavItem("Dex", R.string.ns_dex, R.drawable.ic_icon_transfer)

    object DaoHub : BottomNavItem("DaoHub", R.string.ns_dao_hub, R.drawable.ic_icon_dao_hub)

    object Settings : BottomNavItem("Settings", R.string.ns_settings, R.drawable.ic_icon_settings)
}

fun isBottomNavItemSelected(
    bottomNavItemRoute: String,
    currentRoute: String?
): Boolean =
    when (bottomNavItemRoute) {
        BottomNavItem.Chat.route -> {
            currentRoute == bottomNavItemRoute
        }

        BottomNavItem.Wallet.route -> {
            currentRoute == bottomNavItemRoute ||
                RECEIVE_QR_CODES == currentRoute ||
                SEND_MONEY == currentRoute ||
                RECEIVE_MONEY == currentRoute ||
                REQUEST_MONEY == currentRoute ||
                SCAN == currentRoute
        }

        BottomNavItem.Dex.route -> {
            currentRoute == bottomNavItemRoute
        }

        BottomNavItem.DaoHub.route -> {
            currentRoute == bottomNavItemRoute ||
                DAO_HUB == currentRoute ||
                currentRoute?.startsWith("dao_detail/") == true ||
                currentRoute?.startsWith("dao_proposal/") == true
        }

        else -> {
            currentRoute == bottomNavItemRoute
        }
    }

internal val navItemList =
    persistentListOf(
        BottomNavItem.Chat,
        BottomNavItem.Wallet,
        BottomNavItem.Dex,
        BottomNavItem.DaoHub,
        BottomNavItem.Settings,
    )

internal val destinationsWithBottomBar =
    persistentListOf(
        BottomNavItem.Chat.route,
        BottomNavItem.Wallet.route,
        BottomNavItem.Dex.route,
        BottomNavItem.DaoHub.route,
        BottomNavItem.Settings.route,
        RECEIVE_QR_CODES,
    )

object NavigationTargets {
    const val SEND_MONEY = "send_money"
    const val RECEIVE_MONEY = "receive_money"
    const val REQUEST_MONEY = "request"
    const val TOP_UP = "top_up"
    const val SCAN = "scan"
    const val RECEIVE_QR_CODES = "receive_qr_codes"

    const val SYNC_NOTIFICATION = "sync_notification"
    const val FIAT_CURRENCY = "fiat_currency"
    const val SECURITY = "security"
    const val SETTING_BACK_UP_WALLET = "setting_back_up_wallet"
    const val ADVANCED_SETTING = "advanced_settings"
    const val CHANGE_SERVER = "change_server"
    const val CHAT_SETTINGS = "chat_settings"
    const val MESH_SETTINGS = "mesh_settings"
    const val TOR_NETWORK_SETTINGS = "tor_network_settings"

    const val ABOUT = "about"
    const val TRANSACTION_HISTORY = "transaction_history"
    const val TRANSACTION_DETAILS = "transaction_details/{$TRANSACTION_DETAILS_ID}"
    const val PIN = "pin?$IS_PIN_SETUP={$IS_PIN_SETUP}&$VERIFY_PIN_TO_DISABLE={$VERIFY_PIN_TO_DISABLE}"
    const val DAO_HUB = "dao_hub"
    const val DAO_DETAIL = "dao_detail/{$DAO_NAME}"
    const val DAO_PROPOSAL = "dao_proposal/{$PROPOSAL_BULLA}"

    fun navigationRouteTransactionDetails(transactionId: String): String =
        TRANSACTION_DETAILS.replace("{$TRANSACTION_DETAILS_ID}", transactionId)

    fun navigationRouteDaoDetail(daoName: String): String = DAO_DETAIL.replace("{$DAO_NAME}", Uri.encode(daoName))

    fun navigationRouteDaoProposal(proposalBullaB58: String): String =
        DAO_PROPOSAL.replace("{$PROPOSAL_BULLA}", Uri.encode(proposalBullaB58))

    fun navigateToPinScreen(
        isPinSetUp: Boolean = false,
        verifyToDisable: Boolean = false,
    ): String =
        PIN
            .replace("{$IS_PIN_SETUP}", "$isPinSetUp")
            .replace("{$VERIFY_PIN_TO_DISABLE}", "$verifyToDisable")
}

object ArgumentKeys {
    const val TRANSACTION_DETAILS_ID = "transactionId"
    const val IS_PIN_SETUP = "is_pin_setup"
    const val VERIFY_PIN_TO_DISABLE = "verify_pin_to_disable"
    const val DAO_NAME = "daoName"
    const val PROPOSAL_BULLA = "proposalBulla"
}

private fun NavHostController.navigateJustOnce(
    route: String,
    navOptionsBuilder: (NavOptionsBuilder.() -> Unit)? = null
) {
    if (currentDestination?.route == route) {
        return
    }

    if (navOptionsBuilder != null) {
        navigate(route, navOptionsBuilder)
    } else {
        navigate(route)
    }
}

/**
 * Pops up the current screen from the back stack. Parameter currentRouteToBePopped is meant to be
 * set only to the current screen so we can easily debounce multiple screen popping from the back stack.
 *
 * @param currentRouteToBePopped current screen which should be popped up.
 */
private fun NavHostController.popBackStackJustOnce(currentRouteToBePopped: String) {
    if (currentDestination?.route != currentRouteToBePopped) {
        return
    }
    popBackStack()
}

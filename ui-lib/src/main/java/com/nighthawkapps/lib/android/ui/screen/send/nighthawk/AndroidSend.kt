@file:Suppress("LongMethod", "CyclomaticComplexMethod", "UnusedParameter")

package com.nighthawkapps.lib.android.ui.screen.send.nighthawk

import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.nighthawkapps.lib.android.sdk.chat.ChatReceiptCodec
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatPreferences
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiAmountFormatter
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiAmountParser
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSyncMethod
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiTransferResult
import com.nighthawkapps.lib.android.sdk.wallet.SendBalanceCheck
import com.nighthawkapps.lib.android.sdk.wallet.isDarkfiAddress
import com.nighthawkapps.lib.android.sdk.wallet.isNativeDrkToken
import com.nighthawkapps.lib.android.sdk.wallet.maxSpendableAtomic
import com.nighthawkapps.lib.android.sdk.wallet.resolveSelectedAsset
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.android.ui.MainActivity
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.authenticate
import com.nighthawkapps.lib.android.ui.common.typedDecimal
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.screen.chat.LocalDarkfiChatController
import com.nighthawkapps.lib.android.ui.screen.chat.NativeUserError
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.HomeViewModel
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.WalletViewModel
import com.nighthawkapps.lib.android.ui.screen.pin.view.AuthenticatePin
import com.nighthawkapps.lib.android.ui.screen.pin.viewmodel.PinViewModel
import com.nighthawkapps.lib.android.ui.screen.send.model.SendArgumentsWrapper
import com.nighthawkapps.lib.android.ui.screen.send.model.SendStage
import com.nighthawkapps.lib.android.ui.screen.send.nighthawk.model.SendConfirmationState
import com.nighthawkapps.lib.android.ui.screen.send.nighthawk.view.EnterAmount
import com.nighthawkapps.lib.android.ui.screen.send.nighthawk.view.EnterMemo
import com.nighthawkapps.lib.android.ui.screen.send.nighthawk.view.EnterReceiverAddress
import com.nighthawkapps.lib.android.ui.screen.send.nighthawk.view.ReviewSend
import com.nighthawkapps.lib.android.ui.screen.send.nighthawk.view.SendConfirmation
import com.nighthawkapps.lib.android.ui.screen.send.viewmodel.SendViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DecimalFormatSymbols

/**
 * Full Nighthawk send wizard.
 *
 * Amount → Recipient → Memo → Review → Sending → Success | Failed
 *
 * Transfers are found by padded trial decryption. With UnifOMR v4 switched on in Advanced
 * settings, Rust `build_transfer` / `broadcast_transfer` also attach a clue.
 */
@Composable
internal fun MainActivity.AndroidSend(
    onBack: () -> Unit,
    navigateTo: (String) -> Unit,
    onScan: () -> Unit,
    sendArgumentsWrapper: SendArgumentsWrapper? = null,
) {
    NighthawkSendFlow(
        activity = this,
        sendArgumentsWrapper = sendArgumentsWrapper,
        onExit = onBack,
        onScan = onScan,
    )
}

@Composable
private fun NighthawkSendFlow(
    activity: ComponentActivity,
    sendArgumentsWrapper: SendArgumentsWrapper?,
    onExit: () -> Unit,
    onScan: () -> Unit,
) {
    val homeViewModel by activity.viewModels<HomeViewModel>()
    val walletViewModel by activity.viewModels<WalletViewModel>()
    val sendViewModel by activity.viewModels<SendViewModel>()
    val pinViewModel by activity.viewModels<PinViewModel>()
    val walletSnapshot by walletViewModel.walletSnapshot.collectAsStateWithLifecycle()
    val synchronizer by sendViewModel.synchronizer.collectAsStateWithLifecycle()
    val feeAtomic by sendViewModel.feeAtomic.collectAsStateWithLifecycle()
    val isEstimatingFee by sendViewModel.isEstimatingFee.collectAsStateWithLifecycle()
    val isSubmitting by sendViewModel.isSubmitting.collectAsStateWithLifecycle()
    val broadcastStarted by sendViewModel.broadcastStarted.collectAsStateWithLifecycle()
    val errorMessage by sendViewModel.errorMessage.collectAsStateWithLifecycle()
    val mayHaveBeenSent by sendViewModel.mayHaveBeenSent.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val chatController = LocalDarkfiChatController.current
    val leave = {
        homeViewModel.pendingChatPayment = null
        onExit()
    }
    val lastTxId by sendViewModel.lastTxId.collectAsStateWithLifecycle()
    val stageName by sendViewModel.stage.collectAsStateWithLifecycle()
    val amountText by sendViewModel.amountText.collectAsStateWithLifecycle()
    val recipient by sendViewModel.recipient.collectAsStateWithLifecycle()
    val memoText by sendViewModel.memoText.collectAsStateWithLifecycle()
    val selectedTokenIdRaw by sendViewModel.selectedTokenId.collectAsStateWithLifecycle()
    val pendingDeepLink by homeViewModel.sendDeepLinkDataFlow.collectAsStateWithLifecycle()
    val isPinConfigured by pinViewModel.isPinConfigured.collectAsStateWithLifecycle()
    val isTouchIdOrFaceIdEnabled by pinViewModel.isTouchIdOrFaceIdEnabled.collectAsStateWithLifecycle()
    var isAuthenticatingToSend by remember { mutableStateOf(false) }
    val tokenBalances by (
        synchronizer?.tokenBalances
            ?: kotlinx.coroutines.flow.flowOf(emptyList())
    ).collectAsStateWithLifecycle(initialValue = emptyList())
    val stage = runCatching { SendStage.valueOf(stageName) }.getOrDefault(SendStage.Amount)
    val selectedTokenId = selectedTokenIdRaw.takeIf { it.isNotBlank() }

    LaunchedEffect(sendArgumentsWrapper) {
        sendViewModel.applyIncoming(
            recipientAddress = sendArgumentsWrapper?.recipientAddress,
            amountDisplay = sendArgumentsWrapper?.amount,
            memo = sendArgumentsWrapper?.memo,
            tokenId = sendArgumentsWrapper?.tokenId,
        )
    }

    LaunchedEffect(pendingDeepLink) {
        val link = pendingDeepLink ?: return@LaunchedEffect
        homeViewModel.sendDeepLinkData = null
        sendViewModel.applyDeepLink(link)
    }

    LaunchedEffect(tokenBalances) {
        // Start on DRK: the balance list is not ordered, and a governance token
        // first in it must not become the default asset.
        val defaultToken =
            tokenBalances.firstOrNull { isNativeDrkToken(it.tokenId, tokenBalances) }
                ?: tokenBalances.firstOrNull()
        sendViewModel.selectTokenIfUnset(defaultToken?.tokenId ?: return@LaunchedEffect)
    }

    val normalizedAmount = amountText.typedDecimal()
    val amountOk = DarkfiAmountParser.parseDisplayAmountToDrkString(normalizedAmount) != null
    val balanceAtomic = walletSnapshot?.confirmedBalanceAtomic ?: 0L
    val nativeAvailable = synchronizer?.supportsNativeTransfer == true
    val isUnifOmrActive =
        walletSnapshot?.syncMethod == DarkfiSyncMethod.UNIF_OMR ||
            remember(stage) { DarkfiChatPreferences(activity).unifomrV4Enabled }
    val fieldsReady = nativeAvailable && recipient.isNotBlank() && amountOk

    LaunchedEffect(recipient, normalizedAmount, memoText, selectedTokenId, fieldsReady, stage) {
        if (!fieldsReady || stage != SendStage.Review) return@LaunchedEffect
        delay(400)
        sendViewModel.estimateFee(
            recipient,
            normalizedAmount,
            tokenId = selectedTokenId,
            paymentMemo = memoText.ifBlank { null },
        )
    }

    fun submit() {
        val memo = memoText.ifBlank { null }
        val isDrk = selectedTokenId == null || isNativeDrkToken(selectedTokenId, tokenBalances)
        // Taken now: the payment can end after the user has left this screen.
        val chatPayment = homeViewModel.pendingChatPayment
        sendViewModel.setStage(SendStage.Sending)
        sendViewModel.submitTransfer(
            recipientAddress = recipient,
            amountDisplay = normalizedAmount,
            confirmedBalanceAtomic = balanceAtomic,
            tokenId = selectedTokenId,
            paymentMemo = memo,
            tokenBalances = tokenBalances,
        ) { txId ->
            if (chatPayment == null || !chatPayment.matchesTransfer(recipient = recipient, isDrk = isDrk)) {
                return@submitTransfer
            }
            if (chatPayment.supportsWalletFrames) {
                activity.lifecycleScope.launch {
                    val result = synchronizer?.sendPaymentNotice(chatPayment.contact, txId)
                    if (result is DarkfiTransferResult.Failure) {
                        val cause = result.cause
                        if (cause != null) {
                            Twig.warn(cause) { "Payment notice failed after broadcast: ${result.message}" }
                        } else {
                            Twig.warn { "Payment notice failed after broadcast: ${result.message}" }
                        }
                        Toast
                            .makeText(
                                activity,
                                NativeUserError.paymentNoticeFailed(),
                                Toast.LENGTH_SHORT,
                            ).show()
                    }
                }
            } else {
                chatPayment
                    .receipt(recipient = recipient, amount = normalizedAmount, memo = memo, isDrk = isDrk, txId = txId)
                    ?.let { chatController?.sendToChannel(chatPayment.contact, ChatReceiptCodec.encode(it)) }
            }
        }
    }

    fun goBackStage() {
        when (stage) {
            SendStage.Amount -> {
                sendViewModel.onFlowExit()
                leave()
            }

            SendStage.Recipient -> {
                sendViewModel.setStage(SendStage.Amount)
            }

            SendStage.Memo -> {
                sendViewModel.setStage(SendStage.Recipient)
            }

            SendStage.Review -> {
                sendViewModel.setStage(SendStage.Memo)
            }

            SendStage.Sending -> {
                Unit
            }

            SendStage.Failed -> {
                if (mayHaveBeenSent) {
                    sendViewModel.closeFailed()
                    leave()
                } else {
                    sendViewModel.tryAgain()
                }
            }

            SendStage.Success -> {
                sendViewModel.clearTransientState()
                sendViewModel.clearDraft()
                sendViewModel.onFlowExit()
                leave()
            }
        }
    }

    BackHandler { goBackStage() }

    Surface(
        color =
            if (LocalSketch.current != null) {
                Color.Transparent
            } else {
                MaterialTheme.colorScheme.background
            },
    ) {
        when (stage) {
            SendStage.Amount -> {
                val selectedAsset =
                    resolveSelectedAsset(
                        confirmedDrkAtomic = balanceAtomic,
                        tokenBalances = tokenBalances,
                        selectedTokenId = selectedTokenId,
                    )
                val amountCheck =
                    if (amountOk) {
                        sendViewModel.evaluateBalance(
                            confirmedDrkBalanceAtomic = balanceAtomic,
                            tokenBalances = tokenBalances,
                            selectedTokenId = selectedTokenId,
                            amountDisplay = normalizedAmount,
                        )
                    } else {
                        null
                    }
                EnterAmount(
                    amountText = amountText,
                    spendableBalanceLabel =
                        stringResource(
                            R.string.ns_spendable_balance,
                            DarkfiAmountFormatter.formatAtomic(selectedAsset.availableAtomic),
                            selectedAsset.unit,
                        ),
                    tokenBalances = tokenBalances,
                    selectedTokenId = selectedTokenId,
                    isContinueEnabled =
                        amountOk && nativeAvailable && amountCheck !is SendBalanceCheck.Insufficient,
                    errorMessage =
                        when {
                            !nativeAvailable -> stringResource(R.string.send_body_unavailable)
                            amountCheck is SendBalanceCheck.Insufficient -> insufficientBalanceText(amountCheck)
                            else -> errorMessage
                        },
                    onBack = { goBackStage() },
                    onAmountChanged = { sendViewModel.setAmountText(it) },
                    onTokenSelected = { sendViewModel.setSelectedTokenId(it) },
                    onMaxAmount = {
                        scope.launch {
                            val reservedFee =
                                if (selectedAsset.isNativeDrk) {
                                    sendViewModel.resolveFeeForMax(
                                        recipientAddress = recipient,
                                        tokenId = selectedTokenId,
                                        paymentMemo = memoText.ifBlank { null },
                                    )
                                } else {
                                    0L
                                }
                            val sep = DecimalFormatSymbols.getInstance().decimalSeparator
                            sendViewModel.setAmountText(
                                DarkfiAmountFormatter
                                    .formatAtomic(
                                        maxSpendableAtomic(
                                            availableAtomic = selectedAsset.availableAtomic,
                                            feeAtomic = reservedFee,
                                            feePaidFromThisAsset = selectedAsset.isNativeDrk,
                                        ),
                                    ).replace('.', sep),
                            )
                        }
                    },
                    onContinue = { sendViewModel.setStage(SendStage.Recipient) },
                    onScanPaymentRequest = onScan,
                )
            }

            SendStage.Recipient -> {
                EnterReceiverAddress(
                    receiverAddress = recipient,
                    isRecipientValid = isDarkfiAddress(recipient),
                    onBack = { goBackStage() },
                    onValueChanged = { sendViewModel.setRecipient(it) },
                    onContinue = { sendViewModel.setStage(SendStage.Memo) },
                    onScan = onScan,
                )
            }

            SendStage.Memo -> {
                EnterMemo(
                    memoText = memoText,
                    isUnifOmrActive = isUnifOmrActive,
                    onBack = { goBackStage() },
                    onMemoChanged = { sendViewModel.setMemoText(it) },
                    onContinue = { sendViewModel.setStage(SendStage.Review) },
                    onSkip = {
                        sendViewModel.setMemoText("")
                        sendViewModel.setStage(SendStage.Review)
                    },
                )
            }

            SendStage.Review -> {
                if (isAuthenticatingToSend) {
                    AuthenticatePin(
                        verifyPin = pinViewModel::verifyPin,
                        onBack = { isAuthenticatingToSend = false },
                        onAuthentication = { success ->
                            if (success) {
                                isAuthenticatingToSend = false
                                submit()
                            }
                        },
                        pinPromptResId = R.string.enter_six_digit_pin_code,
                    )

                    LaunchedEffect(isTouchIdOrFaceIdEnabled) {
                        if (isTouchIdOrFaceIdEnabled == true && pinViewModel.isBioMetricEnabledOnMobile()) {
                            (activity as? FragmentActivity)?.authenticate(
                                "",
                                activity.getString(R.string.biometric_backup_phrase_title),
                            ) {
                                isAuthenticatingToSend = false
                                submit()
                            }
                        }
                    }
                } else {
                    val balanceCheck =
                        if (fieldsReady) {
                            sendViewModel.evaluateBalance(
                                confirmedDrkBalanceAtomic = balanceAtomic,
                                tokenBalances = tokenBalances,
                                selectedTokenId = selectedTokenId,
                                amountDisplay = normalizedAmount,
                            )
                        } else {
                            null
                        }
                    val canSend =
                        fieldsReady &&
                            balanceCheck == SendBalanceCheck.Ok &&
                            !isSubmitting &&
                            isPinConfigured != null
                    val selectedAsset =
                        resolveSelectedAsset(
                            confirmedDrkAtomic = balanceAtomic,
                            tokenBalances = tokenBalances,
                            selectedTokenId = selectedTokenId,
                        )
                    val syncMethodLabel =
                        if (isUnifOmrActive) {
                            stringResource(R.string.send_omr_scheme_label)
                        } else {
                            stringResource(R.string.send_trial_scheme_label)
                        }
                    ReviewSend(
                        amountLabel = "$amountText ${selectedAsset.unit}",
                        assetUnit = selectedAsset.unit,
                        recipient = recipient,
                        memo = memoText.ifBlank { null },
                        feeLabel = sendViewModel.formatFeeAtomic(feeAtomic)?.let { "$it DRK" },
                        syncMethodLabel = syncMethodLabel,
                        isUnifOmrActive = isUnifOmrActive,
                        isEstimatingFee = isEstimatingFee,
                        isSendEnabled = canSend,
                        errorMessage =
                            when {
                                !nativeAvailable -> {
                                    stringResource(R.string.ns_send_ffi_unavailable)
                                }

                                balanceCheck is SendBalanceCheck.Insufficient -> {
                                    insufficientBalanceText(balanceCheck)
                                }

                                else -> {
                                    errorMessage
                                }
                            },
                        onBack = { goBackStage() },
                        onSend = {
                            // null = PIN config still loading — do not fail-open to send.
                            when (isPinConfigured) {
                                true -> {
                                    isAuthenticatingToSend = true
                                }

                                false -> {
                                    submit()
                                }

                                null -> {
                                    Unit
                                }
                            }
                        },
                    )
                }
            }

            SendStage.Sending -> {
                SendConfirmation(
                    sendConfirmationState = SendConfirmationState.Sending,
                    errorMessage = errorMessage,
                    sendingSubtitle =
                        if (broadcastStarted) {
                            stringResource(R.string.ns_send_in_flight_hint)
                        } else {
                            null
                        },
                    sendingCancelLabel =
                        if (broadcastStarted) {
                            stringResource(R.string.ns_close).uppercase()
                        } else {
                            null
                        },
                    onCancel = {
                        sendViewModel.closeSending()
                        leave()
                    },
                    onTryAgain = {},
                    onDone = {},
                )
                LaunchedEffect(isSubmitting, errorMessage, lastTxId) {
                    if (isSubmitting) {
                        return@LaunchedEffect
                    }
                    if (lastTxId != null) {
                        homeViewModel.pendingChatPayment = null
                        sendViewModel.setStage(SendStage.Success)
                    } else if (errorMessage != null) {
                        sendViewModel.setStage(SendStage.Failed)
                    }
                }
            }

            SendStage.Failed -> {
                SendConfirmation(
                    sendConfirmationState = SendConfirmationState.Failed,
                    errorMessage = errorMessage,
                    onCancel = {
                        sendViewModel.closeFailed()
                        leave()
                    },
                    onTryAgain = sendViewModel::tryAgain,
                    canTryAgain = !mayHaveBeenSent,
                    onDone = {},
                )
            }

            SendStage.Success -> {
                SendConfirmation(
                    sendConfirmationState = SendConfirmationState.Success,
                    txId = lastTxId,
                    onCancel = {},
                    onTryAgain = {},
                    onDone = {
                        sendViewModel.clearTransientState()
                        sendViewModel.clearDraft()
                        leave()
                    },
                )
            }
        }
    }
}

@Composable
private fun insufficientBalanceText(check: SendBalanceCheck.Insufficient): String =
    stringResource(
        R.string.send_insufficient_balance,
        "${DarkfiAmountFormatter.formatAtomic(check.requiredAtomic)} ${check.unit}",
        "${DarkfiAmountFormatter.formatAtomic(check.availableAtomic)} ${check.unit}",
    )

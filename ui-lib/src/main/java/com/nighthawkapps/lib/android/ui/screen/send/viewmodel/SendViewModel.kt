@file:Suppress("LongMethod", "ReturnCount", "CyclomaticComplexMethod", "LongParameterList", "TooManyFunctions")

package com.nighthawkapps.lib.android.ui.screen.send.viewmodel

import android.app.Application
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.nighthawkapps.lib.android.global.AppWalletCoordinator
import com.nighthawkapps.lib.android.global.DeepLinkUtil
import com.nighthawkapps.lib.android.sdk.wallet.DEFAULT_TRANSFER_FEE_ATOMIC
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiAmountFormatter
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiPaymentMemo
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSynchronizer
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiTokenBalance
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiTransferResult
import com.nighthawkapps.lib.android.sdk.wallet.SendBalanceCheck
import com.nighthawkapps.lib.android.sdk.wallet.evaluateAssetAndFeeBalance
import com.nighthawkapps.lib.android.sdk.wallet.evaluateSendBalance
import com.nighthawkapps.lib.android.sdk.wallet.isDarkfiAddress
import com.nighthawkapps.lib.android.sdk.wallet.mayStillLand
import com.nighthawkapps.lib.android.sdk.wallet.resolveSelectedAsset
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.ANDROID_STATE_FLOW_TIMEOUT
import com.nighthawkapps.lib.android.ui.screen.send.model.SendStage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.DecimalFormatSymbols

class SendViewModel internal constructor(
    application: Application,
    private val savedStateHandle: SavedStateHandle,
    synchronizers: StateFlow<DarkfiSynchronizer?>,
) : AndroidViewModel(application) {
    constructor(application: Application, savedStateHandle: SavedStateHandle) :
        this(application, savedStateHandle, AppWalletCoordinator.get(application).synchronizer)

    val synchronizer: StateFlow<DarkfiSynchronizer?> =
        synchronizers.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(ANDROID_STATE_FLOW_TIMEOUT.inWholeMilliseconds),
            null,
        )

    private val _feeAtomic = MutableStateFlow<Long?>(null)
    val feeAtomic: StateFlow<Long?> = _feeAtomic

    private val _isEstimatingFee = MutableStateFlow(false)
    val isEstimatingFee: StateFlow<Boolean> = _isEstimatingFee

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting

    private val _broadcastStarted = MutableStateFlow(false)
    val broadcastStarted: StateFlow<Boolean> = _broadcastStarted

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage

    private val _mayHaveBeenSent = MutableStateFlow(false)

    /** The send failed, but the network may have the payment. Sending it again could pay twice. */
    val mayHaveBeenSent: StateFlow<Boolean> = _mayHaveBeenSent

    private val _lastTxId = MutableStateFlow<String?>(null)
    val lastTxId: StateFlow<String?> = _lastTxId

    private var feeJob: Job? = null
    private var submitJob: Job? = null
    private var submitGeneration = 0

    val stage: StateFlow<String> = savedStateHandle.getStateFlow(KEY_STAGE, SendStage.Amount.name)

    init {
        // The reason of a failure is not saved, so a failure is as unknown as an open send.
        if (savedStateHandle.get<String>(KEY_STAGE) in setOf(SendStage.Sending.name, SendStage.Failed.name)) {
            savedStateHandle[KEY_STAGE] = SendStage.Failed.name
            _errorMessage.value = application.getString(R.string.ns_send_status_unknown)
            _mayHaveBeenSent.value = true
        }
    }

    val amountText: StateFlow<String> = savedStateHandle.getStateFlow(KEY_AMOUNT, "")

    val recipient: StateFlow<String> = savedStateHandle.getStateFlow(KEY_RECIPIENT, "")

    val memoText: StateFlow<String> = savedStateHandle.getStateFlow(KEY_MEMO, "")

    val selectedTokenId: StateFlow<String> = savedStateHandle.getStateFlow(KEY_TOKEN, "")

    fun setStage(stage: SendStage) {
        savedStateHandle[KEY_STAGE] = stage.name
    }

    fun setAmountText(value: String) {
        savedStateHandle[KEY_AMOUNT] = value
    }

    /** A pasted `drk:` payment link fills in the amount and the memo as well, like a scanned one. */
    fun setRecipient(value: String) {
        val link = DeepLinkUtil.getSendDeepLinkData(value.trim().toUri())
        if (link != null) applyDeepLink(link) else savedStateHandle[KEY_RECIPIENT] = value.trim()
    }

    fun setMemoText(value: String) {
        savedStateHandle[KEY_MEMO] = DarkfiPaymentMemo.truncateToMaxBytes(value)
    }

    fun setSelectedTokenId(tokenId: String?) {
        savedStateHandle[KEY_TOKEN] = tokenId.orEmpty()
    }

    fun selectTokenIfUnset(tokenId: String) {
        if (savedStateHandle.get<String>(KEY_TOKEN).isNullOrBlank()) {
            savedStateHandle[KEY_TOKEN] = tokenId
        }
    }

    /**
     * Merge a scan or navigation argument into the draft. Null fields are left
     * alone so a QR scan does not wipe an amount or memo the user already typed.
     * Stage advances to Review only when this payload itself includes an amount and a DarkFi
     * address. [amountDisplay] has a dot, the draft has the decimal separator of the phone.
     */
    fun applyIncoming(
        recipientAddress: String? = null,
        amountDisplay: String? = null,
        memo: String? = null,
        tokenId: String? = null,
    ) {
        val recipientValue = recipientAddress?.trim()?.takeIf { it.isNotBlank() }
        val amountValue = amountDisplay?.trim()?.takeIf { it.isNotBlank() }
        var applied = false
        if (recipientValue != null) {
            savedStateHandle[KEY_RECIPIENT] = recipientValue
            applied = true
        }
        if (amountValue != null) {
            savedStateHandle[KEY_AMOUNT] = amountValue.replace('.', DecimalFormatSymbols.getInstance().decimalSeparator)
            applied = true
        }
        if (memo != null) {
            savedStateHandle[KEY_MEMO] = DarkfiPaymentMemo.truncateToMaxBytes(memo)
            applied = true
        }
        if (!tokenId.isNullOrBlank()) {
            savedStateHandle[KEY_TOKEN] = tokenId
            applied = true
        }
        if (!applied) {
            return
        }
        val next =
            when {
                recipientValue != null && amountValue != null && isDarkfiAddress(recipientValue) -> {
                    SendStage.Review.name
                }

                recipientValue != null -> {
                    SendStage.Recipient.name
                }

                else -> {
                    savedStateHandle.get<String>(KEY_STAGE) ?: SendStage.Amount.name
                }
            }
        savedStateHandle[KEY_STAGE] = next
    }

    fun applyDeepLink(data: DeepLinkUtil.SendDeepLinkData) {
        applyIncoming(
            recipientAddress = data.address,
            amountDisplay = data.amount?.let { DarkfiAmountFormatter.formatAtomic(it) },
            memo = data.memo,
        )
    }

    fun onFlowExit() {
        submitGeneration++
        savedStateHandle[KEY_STAGE] = SendStage.Amount.name
    }

    fun clearDraft() {
        savedStateHandle[KEY_STAGE] = SendStage.Amount.name
        savedStateHandle[KEY_AMOUNT] = ""
        savedStateHandle[KEY_RECIPIENT] = ""
        savedStateHandle[KEY_MEMO] = ""
        savedStateHandle[KEY_TOKEN] = ""
    }

    fun clearTransientState() {
        _errorMessage.value = null
        _lastTxId.value = null
        _mayHaveBeenSent.value = false
    }

    /**
     * Leaves the Sending screen. A payment that is already under way keeps its screen, so the user
     * finds the outcome there and not the filled in form.
     */
    fun closeSending() {
        if (cancelPendingSubmit()) onFlowExit()
    }

    /** Leaves the Failed screen. The form stays only for a payment that certainly was not sent. */
    fun closeFailed() {
        if (_mayHaveBeenSent.value) clearDraft()
        clearTransientState()
        onFlowExit()
    }

    fun tryAgain() {
        if (_mayHaveBeenSent.value) return
        clearTransientState()
        setStage(SendStage.Review)
    }

    fun estimateFee(
        recipientAddress: String,
        amountDisplay: String,
        tokenId: String? = null,
        paymentMemo: String? = null,
    ) {
        feeJob?.cancel()
        _feeAtomic.value = null
        _errorMessage.value = null

        val sync = synchronizer.value
        if (sync == null || !sync.supportsNativeTransfer) {
            _feeAtomic.value = null
            return
        }

        feeJob =
            viewModelScope.launch {
                _isEstimatingFee.value = true
                when (
                    val result =
                        sync.estimateTransferFee(
                            recipientAddress = recipientAddress,
                            amountDisplay = amountDisplay,
                            tokenId = tokenId,
                            paymentMemo = paymentMemo,
                        )
                ) {
                    is DarkfiTransferResult.Success -> {
                        _feeAtomic.value = result.value
                    }

                    is DarkfiTransferResult.Failure -> {
                        _errorMessage.value = result.message
                    }
                }
                _isEstimatingFee.value = false
            }
    }

    fun evaluateBalance(
        confirmedBalanceAtomic: Long,
        amountDisplay: String,
    ): SendBalanceCheck =
        evaluateSendBalance(
            confirmedBalanceAtomic = confirmedBalanceAtomic,
            amountDisplay = amountDisplay,
            feeAtomic = _feeAtomic.value,
        )

    fun evaluateBalance(
        confirmedDrkBalanceAtomic: Long,
        tokenBalances: List<DarkfiTokenBalance>,
        selectedTokenId: String?,
        amountDisplay: String,
    ): SendBalanceCheck {
        val asset = resolveSelectedAsset(confirmedDrkBalanceAtomic, tokenBalances, selectedTokenId)
        return evaluateAssetAndFeeBalance(
            assetAvailableAtomic = asset.availableAtomic,
            drkAvailableAtomic = confirmedDrkBalanceAtomic,
            amountDisplay = amountDisplay,
            feeAtomic = _feeAtomic.value,
            isNativeDrk = asset.isNativeDrk,
            assetUnit = asset.unit,
        )
    }

    suspend fun resolveFeeForMax(
        recipientAddress: String,
        tokenId: String?,
        paymentMemo: String?,
    ): Long {
        _feeAtomic.value?.let { return it }
        val sync = synchronizer.value
        val trimmedRecipient = recipientAddress.trim()
        if (sync != null && sync.supportsNativeTransfer && trimmedRecipient.isNotEmpty()) {
            val result =
                sync.estimateTransferFee(
                    recipientAddress = trimmedRecipient,
                    amountDisplay = "0.00000001",
                    tokenId = tokenId,
                    paymentMemo = paymentMemo,
                )
            if (result is DarkfiTransferResult.Success) {
                _feeAtomic.value = result.value
                return result.value
            }
        }
        return DEFAULT_TRANSFER_FEE_ATOMIC
    }

    private fun cancelPendingSubmit(): Boolean {
        if (_broadcastStarted.value) {
            return false
        }
        submitGeneration++
        submitJob?.cancel()
        submitJob = null
        _isSubmitting.value = false
        _errorMessage.value = null
        return true
    }

    fun insufficientBalanceMessage(check: SendBalanceCheck.Insufficient): String {
        val shortfall =
            (check.requiredAtomic - check.availableAtomic).coerceAtLeast(0L)
        return buildString {
            append("Insufficient ")
            append(check.unit)
            append(" balance. You need ")
            append(DarkfiAmountFormatter.formatAtomic(check.requiredAtomic))
            append(' ')
            append(check.unit)
            if (check.unit.equals("DRK", ignoreCase = true)) {
                append(" (including fee)")
            }
            append(" but only have ")
            append(DarkfiAmountFormatter.formatAtomic(check.availableAtomic))
            append(' ')
            append(check.unit)
            append(". Add at least ")
            append(DarkfiAmountFormatter.formatAtomic(shortfall))
            append(' ')
            append(check.unit)
            append(" more to complete this transfer.")
        }
    }

    fun submitTransfer(
        recipientAddress: String,
        amountDisplay: String,
        confirmedBalanceAtomic: Long,
        tokenId: String? = null,
        paymentMemo: String? = null,
        tokenBalances: List<DarkfiTokenBalance> = emptyList(),
        onSent: (txId: String) -> Unit = {},
    ) {
        if (_isSubmitting.value) return
        _isSubmitting.value = true
        _lastTxId.value = null
        _mayHaveBeenSent.value = false
        _broadcastStarted.value = false
        val generation = submitGeneration
        val sync = synchronizer.value
        if (sync == null) {
            _errorMessage.value = getApplication<Application>().getString(R.string.ns_send_wallet_not_ready)
            _isSubmitting.value = false
            return
        }
        if (!sync.supportsNativeTransfer) {
            _errorMessage.value = getApplication<Application>().getString(R.string.ns_send_ffi_unavailable)
            _isSubmitting.value = false
            return
        }

        when (
            val balanceCheck =
                evaluateBalance(
                    confirmedDrkBalanceAtomic = confirmedBalanceAtomic,
                    tokenBalances = tokenBalances,
                    selectedTokenId = tokenId,
                    amountDisplay = amountDisplay,
                )
        ) {
            SendBalanceCheck.FeePending -> {
                _errorMessage.value = getApplication<Application>().getString(R.string.ns_send_fee_pending)
                _isSubmitting.value = false
                return
            }

            is SendBalanceCheck.Insufficient -> {
                _errorMessage.value = insufficientBalanceMessage(balanceCheck)
                _isSubmitting.value = false
                return
            }

            SendBalanceCheck.Ok -> {
                Unit
            }
        }

        _errorMessage.value = null
        submitJob =
            viewModelScope.launch {
                try {
                    if (generation != submitGeneration) return@launch
                    when (
                        val balanceCheck =
                            evaluateBalance(
                                confirmedDrkBalanceAtomic = confirmedBalanceAtomic,
                                tokenBalances = tokenBalances,
                                selectedTokenId = tokenId,
                                amountDisplay = amountDisplay,
                            )
                    ) {
                        SendBalanceCheck.FeePending -> {
                            _errorMessage.value = getApplication<Application>().getString(R.string.ns_send_fee_pending)
                            return@launch
                        }

                        is SendBalanceCheck.Insufficient -> {
                            _errorMessage.value = insufficientBalanceMessage(balanceCheck)
                            return@launch
                        }

                        SendBalanceCheck.Ok -> {
                            Unit
                        }
                    }

                    if (!isDarkfiAddress(recipientAddress)) {
                        _errorMessage.value =
                            getApplication<Application>().getString(R.string.ns_send_invalid_recipient)
                        return@launch
                    }

                    if (generation != submitGeneration) return@launch
                    _broadcastStarted.value = true
                    when (
                        val result =
                            sync.submitTransfer(
                                recipientAddress = recipientAddress,
                                amountDisplay = amountDisplay,
                                tokenId = tokenId,
                                paymentMemo = paymentMemo,
                            )
                    ) {
                        is DarkfiTransferResult.Success -> {
                            onSent(result.value)
                            _lastTxId.value = result.value
                            sync.refreshNow()
                        }

                        is DarkfiTransferResult.Failure -> {
                            _mayHaveBeenSent.value = mayStillLand(result.message)
                            _errorMessage.value = result.message
                        }
                    }
                } finally {
                    _broadcastStarted.value = false
                    _isSubmitting.value = false
                }
            }
    }

    fun formatFeeAtomic(feeAtomic: Long?): String? = feeAtomic?.let { DarkfiAmountFormatter.formatAtomic(it) }

    companion object {
        private const val KEY_STAGE = "send_stage"
        private const val KEY_AMOUNT = "send_amount"
        private const val KEY_RECIPIENT = "send_recipient"
        private const val KEY_MEMO = "send_memo"
        private const val KEY_TOKEN = "send_token_id"
    }
}

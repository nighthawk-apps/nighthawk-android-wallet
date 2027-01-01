package com.nighthawkapps.lib.android.sdk.wallet

import android.content.Context
import com.nighthawkapps.lib.android.sdk.dao.toSdk
import com.nighthawkapps.lib.android.sdk.mesh.MeshOfflineRelay
import com.nighthawkapps.lib.android.sdk.uniffi.DarkfiMobileFfiApi
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.uniffi.blackhawk.DarkfiWalletHandle
import com.nighthawkapps.lib.uniffi.blackhawk.DarkfiWalletNativeException
import com.nighthawkapps.lib.uniffi.blackhawk.DrkSyncSnapshot
import com.nighthawkapps.lib.uniffi.blackhawk.ReorgEvent
import com.nighthawkapps.lib.uniffi.blackhawk.ReorgEventCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * [DarkfiSynchronizer] backed by UniFFI **`DarkfiWalletHandle`** (on-device **`drk`**).
 */
@Suppress("TooManyFunctions")
class NativeDarkfiSynchronizer internal constructor(
    private val wallet: PersistableDarkfiWallet,
    private val handle: DarkfiWalletHandle,
) : DarkfiSynchronizer {
    constructor(
        wallet: PersistableDarkfiWallet,
        applicationContext: Context,
    ) : this(
        wallet,
        DarkfiMobileFfiApi.openWallet(applicationContext.applicationContext, wallet),
    )

    private val _status = MutableStateFlow(DarkfiSyncStatus.CONNECTING)
    private val _processor =
        MutableStateFlow(DarkfiProcessorInfo(scannedBlocks = 0L, chainTip = 0L))
    private val _progress = MutableStateFlow(DarkfiPercent(0f))
    private val _balanceAtomic = MutableStateFlow(0L)
    private val _tokenBalances = MutableStateFlow<List<DarkfiTokenBalance>>(emptyList())
    private val _transactions = MutableStateFlow<List<DarkfiTransactionOverview>>(emptyList())
    private val _walletErrors = MutableStateFlow<DarkfiWalletError?>(null)
    private val _syncType = MutableStateFlow(DarkfiSyncType.IDLE)
    private val _syncMethod = MutableStateFlow(DarkfiSyncMethod.UNKNOWN)
    private val _syncStatusMessage = MutableStateFlow("")
    private val _syncTypeMessage = MutableStateFlow("")
    private val _omrAvailable = MutableStateFlow(false)
    private val _fallbackReason = MutableStateFlow("")
    private val _fallbackUserMessage = MutableStateFlow("")
    private val _omrOverflowHeight = MutableStateFlow<Long?>(null)
    private val _clueKeyStatus = MutableStateFlow(DarkfiClueKeyStatus.UNKNOWN)
    private val _lastReorg = MutableStateFlow<ReorgEvent?>(null)
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var syncJob: Job? = null

    init {
        handle.setReorgCallback(
            object : ReorgEventCallback {
                override fun onReorg(event: ReorgEvent) {
                    _lastReorg.value = event
                    _status.value = DarkfiSyncStatus.REORG_DETECTED
                    _fallbackReason.value = "Reorg"
                    _fallbackUserMessage.value = event.summaryMessage
                    _syncStatusMessage.value = event.summaryMessage
                    refreshBalanceBestEffort()
                    refreshTransactionsBestEffort()
                    applySyncSnapshotBestEffort()
                }
            },
        )
        reportEndpointNetworkMismatchIfNeeded()
        refreshBalanceBestEffort()
        refreshTokenBalancesBestEffort()
        refreshTransactionsBestEffort()
        applySyncSnapshotBestEffort()
        startSyncProgressPolling()
    }

    private fun reportEndpointNetworkMismatchIfNeeded() {
        when (val check = DarkfiEndpointNetworkGuard.validate(wallet.network, wallet.endpoint)) {
            is DarkfiEndpointNetworkGuard.Result.Mismatch -> {
                _walletErrors.value =
                    DarkfiWalletError.Processor(
                        IllegalStateException(DarkfiEndpointNetworkGuard.mismatchMessage(check)),
                    )
            }

            DarkfiEndpointNetworkGuard.Result.Ok -> {
                Unit
            }
        }
    }

    override fun applyDarkfidReachability(reachable: Boolean) {
        if (reachable) {
            _walletErrors.value = null
            // Don't prematurely set SYNCED — delegate to the snapshot so the
            // reported status reflects the actual sync state from the FFI layer.
            applySyncSnapshotBestEffort()
        } else {
            _status.value = DarkfiSyncStatus.DISCONNECTED
            _walletErrors.value =
                DarkfiWalletError.Processor(
                    IllegalStateException(
                        "lightwalletd unreachable at ${wallet.endpoint.toDisplayString()}",
                    ),
                )
            tryMeshOfflineWallet()
        }
    }

    override val status: Flow<DarkfiSyncStatus> = _status.asStateFlow()
    override val processorInfo: Flow<DarkfiProcessorInfo> = _processor.asStateFlow()
    override val progress: Flow<DarkfiPercent> = _progress.asStateFlow()
    override val confirmedBalanceAtomic: Flow<Long> = _balanceAtomic.asStateFlow()
    override val tokenBalances: Flow<List<DarkfiTokenBalance>> = _tokenBalances.asStateFlow()
    override val transactions: Flow<List<DarkfiTransactionOverview>> = _transactions.asStateFlow()
    override val walletErrors: Flow<DarkfiWalletError?> = _walletErrors.asStateFlow()
    override val syncType: Flow<DarkfiSyncType> = _syncType.asStateFlow()
    override val syncMethod: Flow<DarkfiSyncMethod> = _syncMethod.asStateFlow()
    override val syncStatusMessage: Flow<String> = _syncStatusMessage.asStateFlow()
    override val syncTypeMessage: Flow<String> = _syncTypeMessage.asStateFlow()
    override val omrAvailable: Flow<Boolean> = _omrAvailable.asStateFlow()
    override val fallbackReason: Flow<String> = _fallbackReason.asStateFlow()
    override val fallbackUserMessage: Flow<String> = _fallbackUserMessage.asStateFlow()
    override val omrOverflowHeight: Flow<Long?> = _omrOverflowHeight.asStateFlow()
    override val clueKeyStatus: Flow<DarkfiClueKeyStatus> = _clueKeyStatus.asStateFlow()

    override val supportsNativeTransfer: Boolean = true

    override suspend fun getRecipients(tx: DarkfiTransactionOverview): List<DarkfiTransactionRecipient> =
        withContext(Dispatchers.IO) {
            if (isNoticeTransactionId(tx.rawId)) return@withContext emptyList()
            val address =
                tx.recipientAddress?.takeIf { it.isNotBlank() }
                    ?: runCatching { handle.transactionRecipient(tx.rawId) }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
            address?.let { listOf(DarkfiTransactionRecipient(it)) }.orEmpty()
        }

    override suspend fun estimateTransferFee(
        recipientAddress: String,
        amountDisplay: String,
        tokenId: String?,
        paymentMemo: String?,
    ): DarkfiTransferResult<Long> =
        withContext(Dispatchers.IO) {
            when (val memo = validatePaymentMemo(paymentMemo)) {
                is DarkfiTransferResult.Failure -> {
                    memo
                }

                is DarkfiTransferResult.Success -> {
                    estimateTransferFeeAfterMemoValidated(
                        recipientAddress,
                        amountDisplay,
                        tokenId,
                        memo.value,
                    )
                }
            }
        }

    private fun estimateTransferFeeAfterMemoValidated(
        recipientAddress: String,
        amountDisplay: String,
        tokenId: String?,
        paymentMemo: String?,
    ): DarkfiTransferResult<Long> =
        when (val recipient = DarkfiTransferSupport.validateRecipient(recipientAddress)) {
            is DarkfiTransferResult.Failure -> {
                recipient
            }

            is DarkfiTransferResult.Success -> {
                when (val amount = DarkfiTransferSupport.parseAmountDisplay(amountDisplay)) {
                    is DarkfiTransferResult.Failure -> {
                        amount
                    }

                    is DarkfiTransferResult.Success -> {
                        runCatching {
                            handle.estimateTransferFee(
                                recipient.value,
                                amount.value,
                                tokenId,
                                paymentMemo,
                            )
                        }.fold(
                            onSuccess = { DarkfiTransferResult.Success(it) },
                            onFailure = { e ->
                                DarkfiTransferResult.Failure(
                                    e.message ?: "Fee estimate failed",
                                    e,
                                )
                            },
                        )
                    }
                }
            }
        }

    override suspend fun submitTransfer(
        recipientAddress: String,
        amountDisplay: String,
        tokenId: String?,
        paymentMemo: String?,
    ): DarkfiTransferResult<String> =
        withContext(Dispatchers.IO) {
            when (val memo = validatePaymentMemo(paymentMemo)) {
                is DarkfiTransferResult.Failure -> {
                    memo
                }

                is DarkfiTransferResult.Success -> {
                    submitTransferAfterMemoValidated(
                        recipientAddress,
                        amountDisplay,
                        tokenId,
                        memo.value,
                    )
                }
            }
        }

    private fun submitTransferAfterMemoValidated(
        recipientAddress: String,
        amountDisplay: String,
        tokenId: String?,
        paymentMemo: String?,
    ): DarkfiTransferResult<String> =
        when (val recipient = DarkfiTransferSupport.validateRecipient(recipientAddress)) {
            is DarkfiTransferResult.Failure -> {
                recipient
            }

            is DarkfiTransferResult.Success -> {
                when (val amount = DarkfiTransferSupport.parseAmountDisplay(amountDisplay)) {
                    is DarkfiTransferResult.Failure -> {
                        amount
                    }

                    is DarkfiTransferResult.Success -> {
                        runCatching {
                            val txBytes =
                                handle.buildTransfer(
                                    recipient.value,
                                    amount.value,
                                    tokenId,
                                    paymentMemo,
                                )
                            handle.broadcastTransfer(txBytes, paymentMemo, recipient.value)
                        }.fold(
                            onSuccess = { txid ->
                                refreshBalanceBestEffort()
                                refreshTokenBalancesBestEffort()
                                refreshTransactionsBestEffort()
                                DarkfiTransferResult.Success(txid)
                            },
                            onFailure = { e ->
                                DarkfiTransferResult.Failure(
                                    e.message ?: "Transfer failed",
                                    e,
                                )
                            },
                        )
                    }
                }
            }
        }

    override suspend fun getTransactionPaymentMemo(txId: String): String? =
        withContext(Dispatchers.IO) {
            val trimmed = txId.trim()
            if (isNoticeTransactionId(trimmed)) return@withContext null
            runCatching { handle.transactionPaymentMemo(trimmed) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
        }

    private fun validatePaymentMemo(paymentMemo: String?): DarkfiTransferResult<String?> =
        runCatching { DarkfiPaymentMemo.normalize(paymentMemo) }
            .fold(
                onSuccess = { DarkfiTransferResult.Success(it) },
                onFailure = { e ->
                    DarkfiTransferResult.Failure(e.message ?: "Invalid memo", e)
                },
            )

    override fun walletAddresses(): DarkfiWalletAddresses =
        receiveAddresses(runCatching { handle.listAddresses() }) {
            // listAddresses may fail if the node is unreachable; the primary address is local.
            handle.primaryDepositAddress()
        }

    override fun addressesForGeneration(): List<String> =
        handle
            .listAddresses()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    override fun generateNewAddress(): String = handle.generateNewAddress()

    override fun setUnifomrV4Enabled(enabled: Boolean) {
        handle.setUnifomrV4Enabled(enabled)
    }

    override suspend fun shareClueKey(
        contact: String,
        paymentAddress: String,
    ): DarkfiTransferResult<Boolean> =
        withContext(Dispatchers.IO) {
            runCatching {
                handle.shareClueKey(contact.trim(), paymentAddress.trim())
            }.fold(
                onSuccess = { DarkfiTransferResult.Success(it) },
                onFailure = { e ->
                    DarkfiTransferResult.Failure(
                        e.message ?: "Failed to share private pay key",
                        e,
                    )
                },
            )
        }

    override suspend fun sendPaymentNotice(
        contact: String,
        txHash: String,
    ): DarkfiTransferResult<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                handle.sendPaymentNotice(contact.trim(), txHash.trim())
            }.fold(
                onSuccess = { DarkfiTransferResult.Success(Unit) },
                onFailure = { e ->
                    DarkfiTransferResult.Failure(
                        e.message ?: "Failed to send payment notice",
                        e,
                    )
                },
            )
        }

    override suspend fun parsePaymentNotice(message: String): DarkfiPaymentNotice? =
        withContext(Dispatchers.IO) {
            runCatching {
                DarkfiPaymentNotice.fromRust(handle.paymentNotice(message))
            }.getOrNull()
        }

    override suspend fun rescan() {
        withContext(Dispatchers.IO) {
            runCatching { handle.rescan() }
                .onSuccess { _status.value = DarkfiSyncStatus.SYNCING }
                .onFailure { e ->
                    if (!isDestroyedHandle(e)) {
                        Twig.error(e) { "NativeDarkfiSynchronizer: rescan failed" }
                    }
                }
        }
    }

    override suspend fun refreshNow() {
        withContext(Dispatchers.IO) {
            _status.value = DarkfiSyncStatus.SYNCING
            // Ends the engine's pause between two sync cycles, up to five minutes after failures.
            runCatching { handle.syncNow() }
            runCatching { handle.syncSnapshot() }
                .onSuccess {
                    applySyncSnapshot(it)
                    _walletErrors.value = null
                    _lastReorg.value = null
                }.onFailure { e ->
                    if (isDestroyedHandle(e)) {
                        return@withContext
                    }
                    Twig.error(e) { "NativeDarkfiSynchronizer: refreshNow failed" }
                    _walletErrors.value =
                        DarkfiWalletError.Processor(e)
                    _status.value = DarkfiSyncStatus.DISCONNECTED
                    tryMeshOfflineWallet()
                }
            refreshBalanceBestEffort()
            refreshTokenBalancesBestEffort()
            refreshTransactionsBestEffort()
            if (_lastReorg.value != null) {
                _status.value = DarkfiSyncStatus.REORG_DETECTED
            } else if (_walletErrors.value != null) {
                _status.value = DarkfiSyncStatus.DISCONNECTED
            } else {
                // A local refresh says nothing about lightwalletd; take the
                // status from the Rust sync engine instead of assuming SYNCED.
                applySyncSnapshotBestEffort()
            }
        }
    }

    private fun refreshTransactionsBestEffort() {
        try {
            _transactions.value = DrkTransactionMapping.overviews(handle.listTransactions())
        } catch (_: Throwable) {
            // keep last known list (includes destroyed UniFFI handle)
        }
    }

    private fun refreshBalanceBestEffort() {
        try {
            _balanceAtomic.value = handle.confirmedBalanceAtomic()
        } catch (_: DarkfiWalletNativeException.WalletNotInitialized) {
            _balanceAtomic.value = 0L
        } catch (_: Throwable) {
            // destroyed handle / transient FFI — keep last known
        }
    }

    private fun refreshTokenBalancesBestEffort() {
        try {
            _tokenBalances.value = DrkTokenBalanceMapping.balances(handle.listTokenBalances())
        } catch (_: Throwable) {
            // keep last known list (includes destroyed UniFFI handle)
        }
    }

    private fun startSyncProgressPolling() {
        syncJob =
            syncScope.launch {
                while (isActive) {
                    applySyncSnapshotBestEffort()
                    // Always refresh balances/tokens/txs — synced wallets previously
                    // only polled lightSyncSnapshot and never updated UI on new funds.
                    refreshBalanceBestEffort()
                    refreshTokenBalancesBestEffort()
                    refreshTransactionsBestEffort()
                    delay(
                        if (_status.value == DarkfiSyncStatus.SYNCED) {
                            SYNC_PROGRESS_POLL_MS
                        } else {
                            SYNC_PROGRESS_FAST_POLL_MS
                        },
                    )
                }
            }
    }

    override fun close() {
        syncJob?.cancel()
        syncScope.cancel()
        // Join polling before destroying the UniFFI handle — an in-flight
        // `syncSnapshot` keeps Fjall locked and the next `Drk::new` fails with
        // `FjallError: Locked`.
        runBlocking {
            withTimeoutOrNull(1_000) { syncJob?.join() }
        }
        DarkfiMobileFfiApi.releaseWallet(handle)
    }

    private companion object {
        const val SYNC_PROGRESS_POLL_MS = 15_000L

        /** While connecting or catching up, so the indicator tracks the Rust state. */
        const val SYNC_PROGRESS_FAST_POLL_MS = 3_000L
    }

    private fun applySyncSnapshotBestEffort() {
        // Use lightSyncSnapshot only. syncSnapshot() smol::block_on's into Drk/Fjall
        // while the background sync thread already owns a long-lived block_on; that
        // race SIGSEGV'd the process on emulator (null deref in libblackhawk).
        // Light state is mutex-backed, updated by the sync thread, and already drives status.
        try {
            val lightState = handle.lightSyncSnapshot()
            applySyncSnapshot(
                DrkSyncSnapshot(
                    scannedBlocks = lightState.scannedHeight,
                    chainTip = lightState.chainTip,
                ),
            )
            _syncType.value = DarkfiSyncType.fromRustString(lightState.syncType)
            _syncMethod.value = DarkfiSyncMethod.fromRust(lightState.syncMethod)
            _omrAvailable.value = lightState.omrAvailable
            _syncTypeMessage.value = lightState.syncTypeMessage ?: ""
            _omrOverflowHeight.value = lightState.omrOverflowHeight?.toLong()
            _clueKeyStatus.value = DarkfiClueKeyStatus.fromRust(lightState.clueKeyStatus)

            val reorg = _lastReorg.value
            if (reorg != null) {
                // Sticky reorg banner: snapshot polling must not clobber REORG_DETECTED
                // or the reorg summary until refreshNow clears _lastReorg.
                _status.value = DarkfiSyncStatus.REORG_DETECTED
                _fallbackReason.value = "Reorg"
                _fallbackUserMessage.value = reorg.summaryMessage
                _syncStatusMessage.value = reorg.summaryMessage
                return
            }

            _syncStatusMessage.value = lightState.statusMessage ?: ""
            _fallbackReason.value = lightState.fallbackReason.name
            _fallbackUserMessage.value = lightState.fallbackUserMessage

            // Map light sync status to DarkfiSyncStatus.
            // Uses lightState.status (LightSyncStatus enum Display output:
            // "Disconnected", "Connecting", "Syncing", etc.) — NOT
            // lightState.statusMessage which contains free-text like
            // "Syncing block 42 of 1000" that would never match.
            _status.value =
                if (lightState.protoVersionMismatch) {
                    DarkfiSyncStatus.PROTO_MISMATCH
                } else {
                    when (lightState.status) {
                        "Disconnected" -> DarkfiSyncStatus.DISCONNECTED
                        "Connecting" -> DarkfiSyncStatus.CONNECTING
                        "Syncing" -> DarkfiSyncStatus.SYNCING
                        "Scanning" -> DarkfiSyncStatus.SCANNING
                        "Synced" -> DarkfiSyncStatus.SYNCED
                        "Retrying" -> DarkfiSyncStatus.RETRYING
                        "Error" -> DarkfiSyncStatus.ERROR
                        else -> _status.value
                    }
                }
            // lightSyncSnapshot does not include balances. Refresh them once the
            // engine reports synced so the UI is not stuck on the pre-sync zero.
            if (_status.value == DarkfiSyncStatus.SYNCED) {
                refreshBalanceBestEffort()
                refreshTokenBalancesBestEffort()
                refreshTransactionsBestEffort()
            }
        } catch (_: Throwable) {
            // destroyed handle / transient FFI
        }
    }

    private fun isDestroyedHandle(error: Throwable): Boolean {
        val message = error.message.orEmpty()
        return error is IllegalStateException &&
            message.contains("already been destroyed", ignoreCase = true)
    }

    private fun applySyncSnapshot(snapshot: DrkSyncSnapshot) {
        _processor.value = DarkfiSyncSnapshotMapping.processorInfo(snapshot)
        _progress.value = DarkfiSyncSnapshotMapping.progress(snapshot)
    }

    override suspend fun listDaos() =
        withContext(Dispatchers.IO) {
            handle.listDaos().map { it.toSdk() }
        }

    override suspend fun listProposals(daoName: String?) =
        withContext(Dispatchers.IO) {
            handle.listProposals(daoName).map { it.toSdk() }
        }

    override suspend fun getProposal(proposalBullaB58: String) =
        withContext(Dispatchers.IO) {
            runCatching { handle.getProposal(proposalBullaB58.trim()).toSdk() }.getOrNull()
        }

    override suspend fun daoProposeTransfer(
        daoName: String,
        durationBlockwindows: Long,
        amount: String,
        tokenId: String?,
        recipientAddress: String,
    ): DarkfiTransferResult<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                handle.daoProposeTransfer(
                    daoName.trim(),
                    durationBlockwindows.toULong(),
                    amount.trim(),
                    tokenId?.trim()?.takeIf { it.isNotEmpty() },
                    recipientAddress.trim(),
                )
            }.fold(
                onSuccess = { DarkfiTransferResult.Success(it) },
                onFailure = { e ->
                    DarkfiTransferResult.Failure(
                        e.message ?: "DAO propose failed",
                        e,
                    )
                },
            )
        }

    override suspend fun daoVote(
        proposalBullaB58: String,
        voteYes: Boolean,
    ): DarkfiTransferResult<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                handle.daoVote(proposalBullaB58.trim(), voteYes)
            }.fold(
                onSuccess = { DarkfiTransferResult.Success(it) },
                onFailure = { e ->
                    DarkfiTransferResult.Failure(
                        e.message ?: "DAO vote failed",
                        e,
                    )
                },
            )
        }

    override suspend fun daoExec(proposalBullaB58: String): DarkfiTransferResult<String> =
        daoCall("DAO exec failed") {
            handle.daoExec(proposalBullaB58.trim())
        }

    override suspend fun daoTreasury(daoName: String): String =
        withContext(Dispatchers.IO) {
            runCatching { handle.daoTreasury(daoName.trim()) }.getOrElse { error ->
                val detail = error.message?.takeIf { it.isNotBlank() } ?: "unknown error"
                "Treasury unavailable: $detail"
            }
        }

    override suspend fun daoImport(
        name: String,
        toml: String,
    ): DarkfiTransferResult<String> =
        daoCall("DAO import failed") {
            handle.daoImport(name.trim(), toml)
        }

    override suspend fun daoCreate(
        name: String,
        proposerLimit: String,
        quorum: String,
        earlyExecQuorum: String,
        approvalRatio: Double,
        govTokenId: String,
    ): DarkfiTransferResult<String> =
        daoCall("DAO create failed") {
            handle.daoCreate(
                name.trim(),
                proposerLimit.trim(),
                quorum.trim(),
                earlyExecQuorum.trim(),
                approvalRatio,
                govTokenId.trim(),
            )
        }

    override suspend fun daoFund(
        daoName: String,
        amount: String,
        tokenId: String?,
    ): DarkfiTransferResult<String> =
        daoCall("Add funds failed") {
            handle.daoFund(daoName.trim(), amount.trim(), tokenId?.trim()?.takeIf { it.isNotEmpty() })
        }

    override suspend fun daoExportRole(
        daoName: String,
        role: String,
    ): DarkfiTransferResult<String> =
        daoCall("Role export failed") {
            handle.daoExportRole(daoName.trim(), role.trim())
        }

    override suspend fun tokenGenerate(alias: String?): DarkfiTransferResult<String> =
        daoCall("Issue token failed") {
            handle.tokenGenerate(alias?.trim()?.takeIf { it.isNotEmpty() })
        }

    override suspend fun tokenMint(
        tokenId: String,
        amount: String,
        recipientAddress: String,
    ): DarkfiTransferResult<String> =
        daoCall("Mint failed") {
            handle.tokenMint(tokenId.trim(), amount.trim(), recipientAddress.trim())
        }

    override suspend fun tokenFreeze(tokenId: String): DarkfiTransferResult<String> =
        daoCall("Freeze failed") { handle.tokenFreeze(tokenId.trim()) }

    override suspend fun listMintAuthorities() =
        withContext(Dispatchers.IO) {
            handle.listMintAuthorities().map {
                com.nighthawkapps.lib.android.sdk.dao.DarkfiMintAuthority(
                    tokenId = it.tokenId,
                    alias = it.alias,
                    frozen = it.frozen,
                )
            }
        }

    private suspend fun daoCall(
        fallback: String,
        block: () -> String,
    ): DarkfiTransferResult<String> =
        withContext(Dispatchers.IO) {
            runCatching { block() }.fold(
                onSuccess = { DarkfiTransferResult.Success(it) },
                onFailure = { e -> DarkfiTransferResult.Failure(e.message ?: fallback, e) },
            )
        }

    /** Address-only fallback when FFI deposit address is not ready yet. */
    private object NoOpDarkfidRpc : com.nighthawkapps.lib.android.sdk.wallet.rpc.DarkfidJsonRpcCaller {
        override suspend fun invoke(requestPayload: org.json.JSONObject): org.json.JSONObject = error("not used")
    }

    /** BLE ctrl for allowlisted RPCs; UnifOMR only via bulk join. Never from a worker. */
    private fun tryMeshOfflineWallet() {
        runCatching {
            MeshOfflineRelay.onInternetUnreachable()
            MeshOfflineRelay.requestBulkIfNeeded()
        }
    }
}

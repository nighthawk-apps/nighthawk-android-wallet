package com.nighthawkapps.lib.android.sdk.wallet

import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoProposalDetail
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoProposalSummary
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Wallet-facing sync API. Balance is a single atomic DRK value from the DarkFi wallet layer
 * (no transparent vs shielded split—all consensus transfers are private).
 *
 * **Chain / tx submission** is expected to flow through **darkfid** JSON-RPC (`DarkfidJsonRpc`) or
 * JNI from `drk`; this interface stays transport-agnostic until the native layer lands.
 */
interface DarkfiSynchronizer : java.io.Closeable {
    override fun close() {}

    val status: Flow<DarkfiSyncStatus>
    val processorInfo: Flow<DarkfiProcessorInfo>
    val progress: Flow<DarkfiPercent>

    /** Current sync method — OMR, trial decryption, fallback, etc. */
    val syncType: Flow<DarkfiSyncType>
        get() = flowOf(DarkfiSyncType.IDLE)

    /** Canonical live retrieval method (UnifOMR v4 or padded trial decryption). */
    val syncMethod: Flow<DarkfiSyncMethod>
        get() = flowOf(DarkfiSyncMethod.UNKNOWN)

    /** Human-readable sync status message for the home screen. */
    val syncStatusMessage: Flow<String>
        get() = flowOf("")

    /** Human-readable sync type label for the home screen. */
    val syncTypeMessage: Flow<String>
        get() = flowOf("")

    /** Whether OMR is available on the connected lightwallet server. */
    val omrAvailable: Flow<Boolean>
        get() = flowOf(false)

    /** Reason for fallback if syncMethod is TrialDecrypt when OMR was expected. */
    val fallbackReason: Flow<String>
        get() = flowOf("")

    /** User-facing message explaining the fallback. Empty when no fallback. */
    val fallbackUserMessage: Flow<String>
        get() = flowOf("")

    /** First block that UnifOMR v4 could not read on `OmrWindowOverflow` (may be `0L`). */
    val omrOverflowHeight: Flow<Long?>
        get() = flowOf(null)

    /** Whether senders can find this wallet's clue keys on the server. */
    val clueKeyStatus: Flow<DarkfiClueKeyStatus>
        get() = flowOf(DarkfiClueKeyStatus.UNKNOWN)

    /** Confirmed spendable balance in smallest DRK units (wallet RPC / UniFFI mapping). */
    val confirmedBalanceAtomic: Flow<Long>

    /** Per-token balances (Money contract); empty when the native layer does not expose them. */
    val tokenBalances: Flow<List<DarkfiTokenBalance>>
        get() = flowOf(emptyList())

    val transactions: Flow<List<DarkfiTransactionOverview>>
    val walletErrors: Flow<DarkfiWalletError?>

    suspend fun getRecipients(tx: DarkfiTransactionOverview): List<DarkfiTransactionRecipient>

    fun walletAddresses(): DarkfiWalletAddresses

    /**
     * Complete list of wallet addresses, used to enforce the HD receive-address limit.
     * Unlike [walletAddresses], this must throw if the list cannot be read.
     */
    fun addressesForGeneration(): List<String> = walletAddresses().privateAddresses

    fun generateNewAddress(): String

    suspend fun refreshNow()

    /** Reads the chain again from the wallet birthday and rebuilds balances and history from it. */
    suspend fun rescan()

    /** Updates wallet status from darkfid RPC probe (upstream `connect` signal parity). */
    fun applyDarkfidReachability(reachable: Boolean) {}

    /**
     * When true, sync uses UnifOMR v4 (opt-in; never falls back to trial decryption).
     * Default false: padded trial decryption. Turning it off reads on after an overflow pause.
     */
    fun setUnifomrV4Enabled(enabled: Boolean) {}

    /** Share this wallet's signed clue key for [paymentAddress] with a verified `"omr4"` DM [contact]. */
    suspend fun shareClueKey(
        contact: String,
        paymentAddress: String,
    ): DarkfiTransferResult<Boolean> = DarkfiTransferResult.Failure("Chat clue key sharing not supported")

    /** Send an `NHPAY1:` payment notice for [txHash] to a verified `"omr4"` DM [contact]. */
    suspend fun sendPaymentNotice(
        contact: String,
        txHash: String,
    ): DarkfiTransferResult<Unit> = DarkfiTransferResult.Failure("Payment notices not supported")

    /** Decode an `NHPAY1:` message strictly against local wallet state (zero network requests). */
    suspend fun parsePaymentNotice(message: String): DarkfiPaymentNotice? = null

    /** True when this synchronizer can build and broadcast transfers via on-device `drk`. */
    val supportsNativeTransfer: Boolean

    /** Estimates network fee (atomic DRK) via `darkfid` `tx.calculate_fee` on a built transfer tx. */
    suspend fun estimateTransferFee(
        recipientAddress: String,
        amountDisplay: String,
        tokenId: String? = null,
        paymentMemo: String? = null,
    ): DarkfiTransferResult<Long>

    /** Builds, signs, and broadcasts a transfer; returns the transaction id on success. */
    suspend fun submitTransfer(
        recipientAddress: String,
        amountDisplay: String,
        tokenId: String? = null,
        paymentMemo: String? = null,
    ): DarkfiTransferResult<String>

    /**
     * Decrypts or loads the private payment memo for [txId] (outgoing memos are stored locally;
     * incoming memos are decrypted from Money transfer outputs).
     */
    suspend fun getTransactionPaymentMemo(txId: String): String?

    /** Imported DAOs from wallet DB (`drk dao list`). Empty when native FFI is unavailable. */
    suspend fun listDaos(): List<DarkfiDaoSummary> = emptyList()

    /** Proposals for one DAO, or all when [daoName] is null. */
    suspend fun listProposals(daoName: String? = null): List<DarkfiDaoProposalSummary> = emptyList()

    suspend fun getProposal(proposalBullaB58: String): DarkfiDaoProposalDetail? = null

    /** Build + broadcast a DAO transfer proposal (ZK proofs generated on-device). Returns proposal bulla b58. */
    suspend fun daoProposeTransfer(
        daoName: String,
        durationBlockwindows: Long,
        amount: String,
        tokenId: String? = null,
        recipientAddress: String,
    ): DarkfiTransferResult<String> = DarkfiTransferResult.Failure("DAO propose not supported")

    /** Vote yes/no on a DAO proposal (full governance token weight). Returns tx hash. */
    suspend fun daoVote(
        proposalBullaB58: String,
        voteYes: Boolean,
    ): DarkfiTransferResult<String> = DarkfiTransferResult.Failure("DAO vote not supported")

    /** Pay an approved proposal. The wallet chooses early or normal execution. */
    @Suppress("MaxLineLength")
    suspend fun daoExec(proposalBullaB58: String): DarkfiTransferResult<String> = DarkfiTransferResult.Failure("DAO exec not supported")

    /** Spendable treasury balances, or "Not scanned yet". */
    suspend fun daoTreasury(daoName: String): String = "Not scanned yet"

    @Suppress("LongParameterList")
    suspend fun daoCreate(
        name: String,
        proposerLimit: String,
        quorum: String,
        earlyExecQuorum: String,
        approvalRatio: Double,
        govTokenId: String,
    ): DarkfiTransferResult<String> = DarkfiTransferResult.Failure("DAO create not supported")

    suspend fun daoImport(
        name: String,
        toml: String,
    ): DarkfiTransferResult<String> = DarkfiTransferResult.Failure("DAO import not supported")

    suspend fun daoFund(
        daoName: String,
        amount: String,
        tokenId: String?,
    ): DarkfiTransferResult<String> = DarkfiTransferResult.Failure("DAO fund not supported")

    suspend fun daoExportRole(
        daoName: String,
        role: String,
    ): DarkfiTransferResult<String> = DarkfiTransferResult.Failure("DAO role export not supported")

    @Suppress("MaxLineLength")
    suspend fun tokenGenerate(alias: String?): DarkfiTransferResult<String> = DarkfiTransferResult.Failure("Token generate not supported")

    suspend fun tokenMint(
        tokenId: String,
        amount: String,
        recipientAddress: String,
    ): DarkfiTransferResult<String> = DarkfiTransferResult.Failure("Token mint not supported")

    @Suppress("MaxLineLength")
    suspend fun tokenFreeze(tokenId: String): DarkfiTransferResult<String> = DarkfiTransferResult.Failure("Token freeze not supported")

    suspend fun listMintAuthorities(): List<com.nighthawkapps.lib.android.sdk.dao.DarkfiMintAuthority> = emptyList()
}

private val ADDRESS_SHAPE = Regex("[1-9A-HJ-NP-Za-km-z]{40,128}")

/** The shape of a DarkFi address, not of a `drk:` link. The wallet core checks the checksum. */
fun isDarkfiAddress(text: String): Boolean = ADDRESS_SHAPE.matches(text.trim())

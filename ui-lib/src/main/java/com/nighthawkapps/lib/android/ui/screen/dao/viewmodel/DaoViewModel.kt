@file:Suppress("TooManyFunctions", "TooGenericExceptionCaught")

package com.nighthawkapps.lib.android.ui.screen.dao.viewmodel

import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nighthawkapps.lib.android.global.AppWalletCoordinator
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoProposalDetail
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoProposalSummary
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoSummary
import com.nighthawkapps.lib.android.sdk.dao.DarkfiMintAuthority
import com.nighthawkapps.lib.android.sdk.uniffi.DarkfiNativeProbe
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiAddressType
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSynchronizer
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiTransferResult
import com.nighthawkapps.lib.android.sdk.wallet.validateAddressStub
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoProposalPhase
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoStanding
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoTokenChoice
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoTokenNames
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoTreasury
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoTxFlowActions
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoTxFlowState
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoTxKind
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoTxStep
import com.nighthawkapps.lib.android.ui.screen.dao.model.UnissuedToken
import com.nighthawkapps.lib.android.ui.screen.dao.model.plainAmount
import com.nighthawkapps.lib.android.ui.screen.dao.model.positiveDaoAmount
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal

/**
 * DAO hub state: DAOs → one DAO (treasury, proposals) → one proposal.
 * Every on-chain DAO action runs through [flow], which reviews before it broadcasts.
 */
class DaoViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val walletCoordinator = AppWalletCoordinator.get(application)

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _daos = MutableStateFlow<List<DarkfiDaoSummary>>(emptyList())
    val daos: StateFlow<List<DarkfiDaoSummary>> = _daos.asStateFlow()

    private val _allProposals = MutableStateFlow<List<DarkfiDaoProposalSummary>>(emptyList())
    val allProposals: StateFlow<List<DarkfiDaoProposalSummary>> = _allProposals.asStateFlow()

    private val _chainTip = MutableStateFlow<Long?>(null)
    val chainTip: StateFlow<Long?> = _chainTip.asStateFlow()

    private val _tokenNames = MutableStateFlow(DaoTokenNames())
    val tokenNames: StateFlow<DaoTokenNames> = _tokenNames.asStateFlow()

    private val _mintAuthorities = MutableStateFlow<List<DarkfiMintAuthority>>(emptyList())
    val mintAuthorities: StateFlow<List<DarkfiMintAuthority>> = _mintAuthorities.asStateFlow()

    private val _selectedDao = MutableStateFlow<DarkfiDaoSummary?>(null)
    val selectedDao: StateFlow<DarkfiDaoSummary?> = _selectedDao.asStateFlow()

    private val _proposals = MutableStateFlow<List<DarkfiDaoProposalSummary>>(emptyList())
    val proposals: StateFlow<List<DarkfiDaoProposalSummary>> = _proposals.asStateFlow()

    /** Null while the treasury loads. */
    private val _treasury = MutableStateFlow<DaoTreasury?>(null)
    val treasury: StateFlow<DaoTreasury?> = _treasury.asStateFlow()

    private val _proposalDetail = MutableStateFlow<DarkfiDaoProposalDetail?>(null)
    val proposalDetail: StateFlow<DarkfiDaoProposalDetail?> = _proposalDetail.asStateFlow()

    private val _flow = MutableStateFlow<DaoTxFlowState?>(null)
    val flow: StateFlow<DaoTxFlowState?> = _flow.asStateFlow()

    private val _actionInProgress = MutableStateFlow(false)
    val actionInProgress: StateFlow<Boolean> = _actionInProgress.asStateFlow()

    private val _actionResult = MutableStateFlow<ActionResult?>(null)
    val actionResult: StateFlow<ActionResult?> = _actionResult.asStateFlow()

    private val _roleExport = MutableStateFlow<String?>(null)
    val roleExport: StateFlow<String?> = _roleExport.asStateFlow()

    private var flowJob: Job? = null
    private val unissuedToken = UnissuedToken()

    /** DAO pages on screen; only these are reloaded as blocks arrive. */
    private val openPages = MutableStateFlow(OpenPages())

    private data class OpenPages(
        val hub: Boolean = false,
        val dao: Boolean = false,
        val proposal: Boolean = false,
    ) {
        val any: Boolean get() = hub || dao || proposal
    }

    init {
        refreshPendingAsSyncAdvances()
        refreshOpenPagesAsSyncAdvances()
    }

    fun onHubVisible(visible: Boolean) {
        openPages.update { it.copy(hub = visible) }
    }

    fun onDaoPageVisible(visible: Boolean) {
        openPages.update { it.copy(dao = visible) }
    }

    fun onProposalPageVisible(visible: Boolean) {
        openPages.update { it.copy(proposal = visible) }
    }

    /**
     * A vote or pay-out confirms a block or more after its broadcast, and a
     * vote closes when the chain crosses a window. Reload the page on screen as
     * blocks arrive so its phase and actions follow the chain. Conflated and
     * spaced out so catching up a long sync does not reload on every block.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun refreshOpenPagesAsSyncAdvances() {
        viewModelScope.launch {
            walletCoordinator.synchronizer
                .filterNotNull()
                .flatMapLatest { sync -> sync.processorInfo.map { info -> sync to info.scannedBlocks } }
                .distinctUntilChanged { old, new -> old.first === new.first && old.second == new.second }
                .conflate()
                .collect { (sync, _) ->
                    if (!openPages.value.any) return@collect
                    refreshOpenPages(sync)
                    delay(OPEN_PAGE_REFRESH_SPACING_MS)
                }
        }
    }

    private suspend fun refreshOpenPages(sync: DarkfiSynchronizer) {
        val pages = openPages.value
        chainTipOf(sync)?.let { _chainTip.value = it }
        if (pages.hub && _allProposals.value.any(::isLive)) {
            runCatching { sync.listProposals(null) }.onSuccess { _allProposals.value = it }
        }
        val dao = _selectedDao.value
        if (pages.dao && dao != null) {
            runCatching { sync.listProposals(dao.name) }.onSuccess { _proposals.value = it }
            _treasury.value = treasuryOf(sync, dao.name)
        }
        if (pages.proposal) {
            _proposalDetail.value?.summary?.proposalBullaB58?.let { id ->
                runCatching { sync.getProposal(id) }.getOrNull()?.let { _proposalDetail.value = it }
            }
        }
    }

    /**
     * Sync confirms a DAO or proposal after the hub has loaded. Re-list on each
     * new scanned height while anything is still pending, so its card leaves
     * "Waiting for the network" without leaving the screen.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun refreshPendingAsSyncAdvances() {
        viewModelScope.launch {
            walletCoordinator.synchronizer
                .filterNotNull()
                .flatMapLatest { sync -> sync.processorInfo.map { info -> sync to info.scannedBlocks } }
                .distinctUntilChanged { old, new -> old.first === new.first && old.second == new.second }
                .collect { (sync, _) -> refreshPending(sync) }
        }
    }

    private suspend fun refreshPending(sync: DarkfiSynchronizer) {
        val hasPending =
            _daos.value.any { it.mintHeight == null } ||
                _allProposals.value.any { phaseOf(it) == DaoProposalPhase.Pending } ||
                _proposals.value.any { phaseOf(it) == DaoProposalPhase.Pending }
        if (!hasPending) return
        chainTipOf(sync)?.let { _chainTip.value = it }
        val daos = runCatching { sync.listDaos() }.getOrNull() ?: return
        _daos.value = daos
        _allProposals.value = runCatching { sync.listProposals(null) }.getOrDefault(_allProposals.value)
        val selected = _selectedDao.value ?: return
        _selectedDao.value = daos.find { it.name == selected.name } ?: selected
        _proposals.value = runCatching { sync.listProposals(selected.name) }.getOrDefault(_proposals.value)
    }

    sealed class ActionResult {
        data class Success(
            val message: String,
        ) : ActionResult()

        data class Error(
            val message: String,
        ) : ActionResult()
    }

    private fun phaseOf(proposal: DarkfiDaoProposalSummary) = DaoProposalPhase.of(proposal, _chainTip.value)

    /** The proposal can still get votes, a block or a payout. */
    private fun isLive(proposal: DarkfiDaoProposalSummary): Boolean {
        val phase = phaseOf(proposal)
        return phase != DaoProposalPhase.Paid && DaoStanding.of(phase, proposal.tally) != DaoStanding.Failed
    }

    fun clearActionResult() {
        _actionResult.value = null
    }

    // ── Loading ──────────────────────────────────────────────────────────

    fun loadHub() {
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            val sync = requireSync() ?: return@launch
            try {
                sync.refreshNow()
                _chainTip.value = chainTipOf(sync)
                _daos.value = sync.listDaos()
                refreshOverview(sync)
            } catch (e: Exception) {
                _error.value = e.message ?: text(R.string.ns_dao_load_failed)
            }
            _loading.value = false
        }
    }

    fun loadDaoDetail(daoName: String) {
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            _treasury.value = null
            _proposals.value = emptyList()
            val sync = requireSync() ?: return@launch
            try {
                _chainTip.value = chainTipOf(sync)
                val daos = _daos.value.ifEmpty { sync.listDaos().also { _daos.value = it } }
                _selectedDao.value = daos.find { it.name == daoName }
                if (_selectedDao.value == null) {
                    _error.value = text(R.string.ns_dao_missing, daoName)
                } else {
                    _proposals.value = sync.listProposals(daoName)
                    _loading.value = false
                    _treasury.value = treasuryOf(sync, daoName)
                }
            } catch (e: Exception) {
                _error.value = e.message ?: text(R.string.ns_dao_detail_load_failed)
            }
            _loading.value = false
        }
    }

    fun loadProposalDetail(proposalBullaB58: String) {
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            val sync = requireSync() ?: return@launch
            try {
                _chainTip.value = chainTipOf(sync)
                val detail = sync.getProposal(proposalBullaB58)
                _proposalDetail.value = detail
                if (detail == null) {
                    _error.value = text(R.string.ns_dao_proposal_missing)
                } else {
                    // The hub opens a proposal without going through its DAO.
                    val daos = _daos.value.ifEmpty { sync.listDaos().also { _daos.value = it } }
                    _selectedDao.value = daos.find { it.bullaB58 == detail.summary.daoBullaB58 }
                }
            } catch (e: Exception) {
                _error.value = e.message ?: text(R.string.ns_dao_proposal_load_failed)
            }
            _loading.value = false
        }
    }

    // ── Transaction flow ─────────────────────────────────────────────────

    fun startCreate() {
        _flow.value = DaoTxFlowState(kind = DaoTxKind.Create, tokenNames = _tokenNames.value)
        loadFlowTokens()
    }

    fun startPropose() {
        val dao = _selectedDao.value?.takeIf { it.canPropose } ?: return
        val treasury = _treasury.value ?: DaoTreasury()
        _flow.value =
            DaoTxFlowState(
                kind = DaoTxKind.Propose,
                dao = dao,
                tokenNames = _tokenNames.value,
                tokens = DaoTxFlowState.treasuryChoices(treasury, _tokenNames.value),
                chainTip = _chainTip.value,
            )
        viewModelScope.launch {
            val tip = walletCoordinator.synchronizer.value?.let { chainTipOf(it) } ?: return@launch
            _chainTip.value = tip
            _flow.update { flow -> flow?.takeIf { it.kind == DaoTxKind.Propose }?.copy(chainTip = tip) ?: flow }
        }
    }

    fun startFund() {
        val dao = _selectedDao.value ?: return
        _flow.value = DaoTxFlowState(kind = DaoTxKind.Fund, dao = dao, tokenNames = _tokenNames.value)
        loadFlowTokens()
    }

    fun startVote(yes: Boolean) {
        val dao = _selectedDao.value?.takeIf { it.canVote } ?: return
        val proposal = _proposalDetail.value?.summary ?: return
        _flow.value =
            DaoTxFlowState(
                kind = DaoTxKind.Vote(yes),
                dao = dao,
                proposal = proposal,
                phase = phaseOf(proposal),
                tokenNames = _tokenNames.value,
            )
    }

    fun startPayOut() {
        val dao = _selectedDao.value?.takeIf { it.canExec } ?: return
        val proposal = _proposalDetail.value?.summary ?: return
        _flow.value =
            DaoTxFlowState(
                kind = DaoTxKind.Exec,
                dao = dao,
                proposal = proposal,
                phase = phaseOf(proposal),
                tokenNames = _tokenNames.value,
            )
    }

    /** Callbacks for the flow screens. */
    fun flowActions(): DaoTxFlowActions =
        DaoTxFlowActions(
            edit = ::editFlow,
            setRecipient = ::setRecipient,
            next = ::flowNext,
            back = ::flowBack,
            confirm = ::confirmFlow,
            retry = ::retryFlow,
            close = ::closeFlow,
        )

    /** Applies an input change to the open flow. */
    fun editFlow(transform: (DaoTxFlowState) -> DaoTxFlowState) {
        _flow.update { state -> state?.let(transform) }
    }

    fun setRecipient(value: String) {
        _flow.update { it?.copy(recipient = value, recipientValid = false) }
        val sync = walletCoordinator.synchronizer.value ?: return
        viewModelScope.launch {
            val valid = sync.validateAddressStub(value.trim()) != DarkfiAddressType.Invalid
            // Typing may have moved on; only mark the text that was checked.
            _flow.update { state ->
                if (state != null && state.recipient == value) state.copy(recipientValid = valid) else state
            }
        }
    }

    fun flowNext() {
        _flow.update { it?.next() }
    }

    fun flowBack() {
        _flow.update { it?.back() }
    }

    fun closeFlow() {
        if (_flow.value?.step == DaoTxStep.Sending) return
        _flow.value = null
    }

    fun retryFlow() {
        _flow.update { it?.copy(step = DaoTxStep.Review, errorMessage = null) }
    }

    fun confirmFlow() {
        val state = _flow.value?.takeIf { it.step == DaoTxStep.Review } ?: return
        if (flowJob?.isActive == true) return
        _flow.value = state.copy(step = DaoTxStep.Sending, errorMessage = null)
        flowJob =
            viewModelScope.launch {
                val sync = walletCoordinator.synchronizer.value
                val result =
                    if (sync == null) {
                        DarkfiTransferResult.Failure(text(R.string.ns_dao_wallet_loading))
                    } else {
                        try {
                            broadcast(sync, state)
                        } catch (e: Exception) {
                            DarkfiTransferResult.Failure(e.message ?: text(R.string.ns_dao_tx_failed))
                        }
                    }
                when (result) {
                    is DarkfiTransferResult.Success -> {
                        _flow.update { it?.copy(step = DaoTxStep.Success, resultId = result.value) }
                        sync?.let { refreshAfterTransaction(it) }
                    }

                    is DarkfiTransferResult.Failure -> {
                        _flow.update { it?.copy(step = DaoTxStep.Failed, errorMessage = result.message) }
                    }
                }
            }
    }

    private suspend fun broadcast(
        sync: DarkfiSynchronizer,
        state: DaoTxFlowState,
    ): DarkfiTransferResult<String> {
        val daoName = state.dao?.name.orEmpty()
        val proposalId = state.proposal?.proposalBullaB58.orEmpty()
        return when (val kind = state.kind) {
            DaoTxKind.Propose -> {
                sync.daoProposeTransfer(
                    daoName = daoName,
                    durationBlockwindows = state.durationWindows,
                    amount = state.amount.orEmpty(),
                    tokenId = state.selectedToken?.tokenArg,
                    recipientAddress = state.recipient.trim(),
                )
            }

            DaoTxKind.Fund -> {
                sync.daoFund(daoName, state.amount.orEmpty(), state.selectedToken?.tokenArg)
            }

            is DaoTxKind.Vote -> {
                sync.daoVote(proposalBullaB58 = proposalId, voteYes = kind.yes)
            }

            DaoTxKind.Exec -> {
                sync.daoExec(proposalId)
            }

            DaoTxKind.Create -> {
                sync.daoCreate(
                    state.name.trim(),
                    state.proposerValue.orEmpty(),
                    state.quorumValue.orEmpty(),
                    state.earlyValue.orEmpty(),
                    state.yesShare ?: 0.0,
                    state.governanceToken.trim(),
                )
            }
        }
    }

    private fun loadFlowTokens() {
        viewModelScope.launch {
            val sync = walletCoordinator.synchronizer.value ?: return@launch
            val balances = runCatching { sync.tokenBalances.first() }.getOrDefault(emptyList())
            val authorities = mintAuthoritiesOf(sync)
            val drkAtomic = runCatching { sync.confirmedBalanceAtomic.first() }.getOrNull()
            val names = DaoTokenNames.from(balances, authorities)
            _tokenNames.value = names
            _flow.update { state ->
                when (state?.kind) {
                    DaoTxKind.Fund -> {
                        val drk = DaoTokenChoice(null, DaoTokenNames.NATIVE, drkAtomic?.let(::formatAtomic))
                        val others =
                            balances
                                .filter { !names.isNative(it.tokenId) && it.balanceAtomic > 0 }
                                .map {
                                    DaoTokenChoice(it.tokenId, names.label(it.tokenId), formatAtomic(it.balanceAtomic))
                                }
                        state.copy(tokenNames = names, tokens = listOf(drk) + others)
                    }

                    DaoTxKind.Create -> {
                        val ids = (authorities.map { it.tokenId } + balances.map { it.tokenId }).distinct()
                        state.copy(
                            tokenNames = names,
                            knownTokens = ids.map { DaoTokenChoice(it, names.label(it), null) },
                        )
                    }

                    else -> {
                        state
                    }
                }
            }
        }
    }

    /** Reload what a broadcast changed, without leaving the current screen. */
    private suspend fun refreshAfterTransaction(sync: DarkfiSynchronizer) {
        runCatching { sync.refreshNow() }
        _chainTip.value = chainTipOf(sync)
        runCatching { _daos.value = sync.listDaos() }
        refreshOverview(sync)
        val dao = _selectedDao.value ?: return
        _selectedDao.value = _daos.value.find { it.bullaB58 == dao.bullaB58 } ?: dao
        runCatching { _proposals.value = sync.listProposals(dao.name) }
        _treasury.value = treasuryOf(sync, dao.name)
        _proposalDetail.value?.summary?.proposalBullaB58?.let { id ->
            runCatching { sync.getProposal(id) }.getOrNull()?.let { _proposalDetail.value = it }
        }
    }

    // ── Import, tokens, sharing ──────────────────────────────────────────

    fun importGroup(
        name: String,
        toml: String,
    ) {
        runDaoAction(success = text(R.string.ns_dao_group_imported), refreshHub = true) {
            it.daoImport(name.trim(), toml.trim())
        }
    }

    fun issueToken(
        alias: String?,
        amount: String,
        recipient: String,
    ) {
        val value = positiveDaoAmount(amount)?.plainAmount() ?: return
        val name = alias?.trim()?.takeIf { it.isNotEmpty() }
        runDaoAction(success = text(R.string.ns_dao_token_issued), refreshHub = false) { sync ->
            when (val created = unissuedToken.create(name) { sync.tokenGenerate(name) }) {
                is DarkfiTransferResult.Failure -> {
                    created
                }

                is DarkfiTransferResult.Success -> {
                    sync.tokenMint(created.value, value, recipient.trim()).also { minted ->
                        if (minted is DarkfiTransferResult.Success) unissuedToken.clear()
                    }
                }
            }
        }
    }

    fun mintToken(
        tokenId: String,
        amount: String,
        recipient: String,
    ) {
        val value = positiveDaoAmount(amount)?.plainAmount() ?: return
        runDaoAction(success = text(R.string.ns_dao_tokens_minted), refreshHub = false) {
            it.tokenMint(tokenId, value, recipient.trim())
        }
    }

    fun freezeToken(tokenId: String) {
        runDaoAction(success = text(R.string.ns_dao_supply_frozen), refreshHub = false) { it.tokenFreeze(tokenId) }
    }

    fun exportRole(role: String) {
        val daoName = _selectedDao.value?.name ?: return
        if (_actionInProgress.value) return
        _actionInProgress.value = true
        viewModelScope.launch {
            val sync = requireSync()
            if (sync != null) {
                _roleExport.value = null
                when (val result = sync.daoExportRole(daoName, role)) {
                    is DarkfiTransferResult.Success -> _roleExport.value = result.value
                    is DarkfiTransferResult.Failure -> _actionResult.value = ActionResult.Error(result.message)
                }
            }
            _actionInProgress.value = false
        }
    }

    fun clearRoleExport() {
        _roleExport.value = null
    }

    private fun runDaoAction(
        success: String,
        refreshHub: Boolean,
        block: suspend (DarkfiSynchronizer) -> DarkfiTransferResult<String>,
    ) {
        if (_actionInProgress.value) return
        _actionInProgress.value = true
        viewModelScope.launch {
            _actionResult.value = null
            val sync = requireSync()
            if (sync == null) {
                _actionInProgress.value = false
                return@launch
            }
            try {
                when (val result = block(sync)) {
                    is DarkfiTransferResult.Success -> {
                        _actionResult.value = ActionResult.Success(success)
                        if (refreshHub) runCatching { _daos.value = sync.listDaos() }
                        refreshOverview(sync)
                    }

                    is DarkfiTransferResult.Failure -> {
                        _actionResult.value = ActionResult.Error(result.message)
                    }
                }
            } catch (e: Exception) {
                _actionResult.value = ActionResult.Error(e.message ?: text(R.string.ns_dao_tx_failed))
            }
            _actionInProgress.value = false
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────

    private suspend fun refreshOverview(sync: DarkfiSynchronizer) {
        _allProposals.value = runCatching { sync.listProposals(null) }.getOrDefault(emptyList())
        _mintAuthorities.value = mintAuthoritiesOf(sync)
        val balances = runCatching { sync.tokenBalances.first() }.getOrDefault(emptyList())
        _tokenNames.value = DaoTokenNames.from(balances, _mintAuthorities.value)
    }

    private suspend fun treasuryOf(
        sync: DarkfiSynchronizer,
        daoName: String,
    ): DaoTreasury =
        DaoTreasury.parse(
            runCatching { sync.daoTreasury(daoName) }.getOrDefault(text(R.string.ns_dao_not_scanned)),
        )

    private suspend fun chainTipOf(sync: DarkfiSynchronizer): Long? =
        runCatching { sync.processorInfo.first().chainTip }.getOrNull()?.takeIf { it > 0L }

    private suspend fun mintAuthoritiesOf(sync: DarkfiSynchronizer): List<DarkfiMintAuthority> =
        runCatching { sync.listMintAuthorities() }.getOrDefault(emptyList())

    private suspend fun requireSync(): DarkfiSynchronizer? {
        val sync = walletCoordinator.synchronizer.value
        val message =
            when {
                DarkfiNativeProbe.run() !is DarkfiNativeProbe.Ok -> text(R.string.ns_dao_native_unavailable)
                sync == null -> text(R.string.ns_dao_wallet_loading)
                else -> null
            }
        if (message != null) {
            _error.value = message
            _loading.value = false
        }
        return if (message == null) sync else null
    }

    private fun text(
        @StringRes id: Int,
        vararg args: Any,
    ): String = getApplication<Application>().getString(id, *args)

    private companion object {
        const val ATOMIC_DECIMALS = 8
        const val OPEN_PAGE_REFRESH_SPACING_MS = 2_000L

        fun formatAtomic(atomic: Long): String {
            val value = BigDecimal(atomic).movePointLeft(ATOMIC_DECIMALS)
            return value.stripTrailingZeros().toPlainString()
        }
    }
}

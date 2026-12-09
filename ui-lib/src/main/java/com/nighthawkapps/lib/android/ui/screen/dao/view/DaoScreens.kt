@file:Suppress("TooManyFunctions")

package com.nighthawkapps.lib.android.ui.screen.dao.view

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoProposalDetail
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoProposalSummary
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoSummary
import com.nighthawkapps.lib.android.sdk.dao.DarkfiMintAuthority
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.component.BodyMedium
import com.nighthawkapps.lib.android.ui.design.component.BodySmall
import com.nighthawkapps.lib.android.ui.design.component.NighthawkTopBar
import com.nighthawkapps.lib.android.ui.design.component.NighthawkTopBarLeading
import com.nighthawkapps.lib.android.ui.design.component.PrimaryButton
import com.nighthawkapps.lib.android.ui.design.component.SecondaryButton
import com.nighthawkapps.lib.android.ui.design.component.TitleLarge
import com.nighthawkapps.lib.android.ui.design.component.TitleMedium
import com.nighthawkapps.lib.android.ui.design.theme.LocalCyberpunkChrome
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoPayment
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoProposalPhase
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoTokenNames
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoTreasury
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoVotingClock
import com.nighthawkapps.lib.android.ui.screen.dao.model.isUnimported
import com.nighthawkapps.lib.android.ui.screen.dao.viewmodel.DaoViewModel

// ── Hub ─────────────────────────────────────────────────────────────────

@Composable
fun DaoHubScreen(
    viewModel: DaoViewModel,
    onBack: (() -> Unit)? = null,
    onSelectDao: (String) -> Unit,
) {
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val daos by viewModel.daos.collectAsStateWithLifecycle()
    val busy by viewModel.actionInProgress.collectAsStateWithLifecycle()
    val result by viewModel.actionResult.collectAsStateWithLifecycle()
    val allProposals by viewModel.allProposals.collectAsStateWithLifecycle()
    val tip by viewModel.chainTip.collectAsStateWithLifecycle()
    val authorities by viewModel.mintAuthorities.collectAsStateWithLifecycle()
    val names by viewModel.tokenNames.collectAsStateWithLifecycle()
    val flow by viewModel.flow.collectAsStateWithLifecycle()
    val tokenActions =
        remember(viewModel) {
            TokenActions(
                create = viewModel::issueToken,
                issueMore = viewModel::mintToken,
                freeze = viewModel::freezeToken,
            )
        }
    var showImport by remember { mutableStateOf(false) }

    DaoScaffold(title = stringResource(R.string.ns_dao_hub_title), onBack = onBack) {
        BodyMedium(text = stringResource(R.string.ns_dao_hub_intro), color = WalletTheme.colors.secondaryTitleText)
        Spacer(modifier = Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton(
                onClick = viewModel::startCreate,
                text = stringResource(R.string.ns_dao_start),
                enabled = !busy,
            )
            SecondaryButton(
                onClick = { showImport = true },
                text = stringResource(R.string.ns_dao_import),
                enabled = !busy,
            )
        }
        Spacer(modifier = Modifier.height(20.dp))
        when {
            loading -> DaoLoading()
            error != null -> DaoMessage(error.orEmpty())
            else -> DaoList(daos, openVotesByDao(daos, allProposals, tip), onSelectDao)
        }
        Spacer(modifier = Modifier.height(16.dp))
        GovernanceTokens(authorities, names, busy, tokenActions)
        ActionResultBanner(busy, result, viewModel::clearActionResult)
    }
    if (showImport) {
        ImportDaoDialog(
            busy = busy,
            onDismiss = { showImport = false },
            onSubmit = { name, toml ->
                showImport = false
                viewModel.importGroup(name, toml)
            },
        )
    }
    DaoTxFlowHost(flow, remember(viewModel) { viewModel.flowActions() })
}

/** Open votes per DAO bulla, as seen from [tip]. */
private fun openVotesByDao(
    daos: List<DarkfiDaoSummary>,
    proposals: List<DarkfiDaoProposalSummary>,
    tip: Long?,
): Map<String, Int> {
    val open = proposals.filter { DaoProposalPhase.of(it, tip) is DaoProposalPhase.Voting }
    return daos.associate { dao -> dao.bullaB58 to open.count { it.daoBullaB58 == dao.bullaB58 } }
}

@Composable
private fun DaoList(
    daos: List<DarkfiDaoSummary>,
    openVotes: Map<String, Int>,
    onSelectDao: (String) -> Unit,
) {
    val imported = daos.filterNot { it.isUnimported }
    val seen = daos.filter { it.isUnimported }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (imported.isEmpty()) {
            DaoCard {
                TitleMedium(text = stringResource(R.string.ns_dao_empty_title))
                DaoHint(stringResource(R.string.ns_dao_empty_body))
            }
        }
        imported.forEach { dao ->
            DaoSummaryCard(dao, openVotes[dao.bullaB58] ?: 0) { onSelectDao(dao.name) }
        }
        if (seen.isNotEmpty()) SeenOnChain(seen)
    }
}

@Composable
private fun DaoSummaryCard(
    dao: DarkfiDaoSummary,
    openVotes: Int,
    onClick: () -> Unit,
) {
    DaoCard(onClick = onClick) {
        TitleMedium(text = dao.name)
        BodySmall(text = dao.roleSummary())
        DaoHint(dao.rulesSummary())
        when {
            openVotes > 0 -> {
                DaoPill(pluralStringResource(R.plurals.ns_dao_open_votes, openVotes, openVotes), highlight = true)
            }

            dao.mintHeight == null -> {
                DaoPill(stringResource(R.string.ns_dao_phase_pending), highlight = false)
            }
        }
    }
}

@Composable
private fun SeenOnChain(daos: List<DarkfiDaoSummary>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TitleMedium(text = stringResource(R.string.ns_dao_seen_on_chain))
        DaoHint(stringResource(R.string.ns_dao_seen_on_chain_hint))
        daos.forEach { BodySmall(text = it.bullaB58, color = WalletTheme.colors.secondaryTitleText) }
    }
}

/** Token actions the hub offers: create (alias, amount, recipient), issue more (token, amount, recipient), freeze. */
private data class TokenActions(
    val create: (String?, String, String) -> Unit,
    val issueMore: (String, String, String) -> Unit,
    val freeze: (String) -> Unit,
)

@Composable
private fun GovernanceTokens(
    authorities: List<DarkfiMintAuthority>,
    names: DaoTokenNames,
    busy: Boolean,
    actions: TokenActions,
) {
    var showCreate by remember { mutableStateOf(false) }
    var issueTarget by remember { mutableStateOf<DarkfiMintAuthority?>(null) }
    var freezeTarget by remember { mutableStateOf<DarkfiMintAuthority?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TitleMedium(text = stringResource(R.string.ns_dao_governance_tokens))
        DaoHint(stringResource(R.string.ns_dao_governance_tokens_hint))
        authorities.forEach { auth ->
            TokenCard(
                label = names.label(auth.tokenId),
                frozen = auth.frozen,
                busy = busy,
                onIssue = { issueTarget = auth },
                onFreeze = { freezeTarget = auth },
            )
        }
        SecondaryButton(
            onClick = { showCreate = true },
            text = stringResource(R.string.ns_dao_create_token),
            enabled = !busy,
        )
    }
    if (showCreate) {
        CreateTokenDialog(busy = busy, onDismiss = { showCreate = false }) { alias, amount, recipient ->
            showCreate = false
            actions.create(alias, amount, recipient)
        }
    }
    issueTarget?.let { auth ->
        IssueMoreDialog(names.label(auth.tokenId), busy, onDismiss = { issueTarget = null }) { amount, recipient ->
            issueTarget = null
            actions.issueMore(auth.tokenId, amount, recipient)
        }
    }
    freezeTarget?.let { auth ->
        FreezeSupplyDialog(names.label(auth.tokenId), onDismiss = { freezeTarget = null }) {
            freezeTarget = null
            actions.freeze(auth.tokenId)
        }
    }
}

@Composable
private fun TokenCard(
    label: String,
    frozen: Boolean,
    busy: Boolean,
    onIssue: () -> Unit,
    onFreeze: () -> Unit,
) {
    DaoCard {
        BodyMedium(text = label)
        DaoHint(stringResource(if (frozen) R.string.ns_dao_supply_frozen_short else R.string.ns_dao_you_can_issue))
        if (!frozen) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DaoTextButton(stringResource(R.string.ns_dao_issue_more), enabled = !busy, onClick = onIssue)
                DaoTextButton(stringResource(R.string.ns_dao_freeze_supply), enabled = !busy, onClick = onFreeze)
            }
        }
    }
}

// ── One DAO ─────────────────────────────────────────────────────────────

@Composable
fun DaoDetailScreen(
    viewModel: DaoViewModel,
    onBack: () -> Unit,
    onSelectProposal: (String) -> Unit,
) {
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val dao by viewModel.selectedDao.collectAsStateWithLifecycle()
    val proposals by viewModel.proposals.collectAsStateWithLifecycle()
    val treasury by viewModel.treasury.collectAsStateWithLifecycle()
    val names by viewModel.tokenNames.collectAsStateWithLifecycle()
    val tip by viewModel.chainTip.collectAsStateWithLifecycle()
    val busy by viewModel.actionInProgress.collectAsStateWithLifecycle()
    val result by viewModel.actionResult.collectAsStateWithLifecycle()
    val roleExport by viewModel.roleExport.collectAsStateWithLifecycle()
    val flow by viewModel.flow.collectAsStateWithLifecycle()

    DaoScaffold(title = dao?.name ?: stringResource(R.string.ns_dao_hub_title), onBack = onBack) {
        val group = dao
        when {
            loading -> {
                DaoLoading()
            }

            error != null -> {
                DaoMessage(error.orEmpty())
            }

            group == null -> {
                DaoMessage(stringResource(R.string.ns_dao_proposal_missing))
            }

            else -> {
                BodySmall(text = group.roleSummary())
                Spacer(modifier = Modifier.height(12.dp))
                TreasuryCard(group, treasury, names, onPropose = viewModel::startPropose, onFund = viewModel::startFund)
                Spacer(modifier = Modifier.height(20.dp))
                val phased = proposals.map { it to DaoProposalPhase.of(it, tip) }
                ProposalGroups(group.canPropose, phased, names, onSelectProposal)
                Spacer(modifier = Modifier.height(12.dp))
                AboutDao(group)
                ShareAccess(busy, viewModel::exportRole)
                ActionResultBanner(busy, result, viewModel::clearActionResult)
            }
        }
    }
    roleExport?.let { RoleExportDialog(payload = it, onDismiss = viewModel::clearRoleExport) }
    DaoTxFlowHost(flow, remember(viewModel) { viewModel.flowActions() })
}

@Composable
private fun TreasuryCard(
    dao: DarkfiDaoSummary,
    treasury: DaoTreasury?,
    names: DaoTokenNames,
    onPropose: () -> Unit,
    onFund: () -> Unit,
) {
    val confirmed = dao.mintHeight != null
    DaoCard {
        DaoHint(stringResource(R.string.ns_dao_treasury))
        if (treasury == null) {
            DaoLoading(height = 48)
        } else {
            treasury.balances.forEach { balance ->
                TitleLarge(text = "${balance.amount.trimDecimal()} ${names.label(balance.token)}")
            }
            treasury.note?.let { BodyMedium(text = treasuryNote(it)) }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (dao.canPropose) {
                PrimaryButton(
                    onClick = onPropose,
                    text = stringResource(R.string.ns_dao_propose_payment),
                    enabled = confirmed && treasury != null,
                )
            }
            SecondaryButton(onClick = onFund, text = stringResource(R.string.ns_dao_add_funds), enabled = confirmed)
        }
        if (!confirmed) {
            DaoHint(stringResource(R.string.ns_dao_pending_hint))
        }
    }
}

private val phaseGroups: List<Pair<Int, (DaoProposalPhase) -> Boolean>> =
    listOf(
        R.string.ns_dao_group_voting to { it is DaoProposalPhase.Voting },
        R.string.ns_dao_group_ended to { it == DaoProposalPhase.Ended },
        R.string.ns_dao_group_pending to { it == DaoProposalPhase.Pending },
        R.string.ns_dao_group_paid to { it == DaoProposalPhase.Paid },
    )

@Composable
private fun ProposalGroups(
    canPropose: Boolean,
    proposals: List<Pair<DarkfiDaoProposalSummary, DaoProposalPhase>>,
    names: DaoTokenNames,
    onSelectProposal: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TitleMedium(text = stringResource(R.string.ns_dao_proposals))
        if (proposals.isEmpty()) {
            val empty = if (canPropose) R.string.ns_dao_no_proposals_can_propose else R.string.ns_dao_no_proposals
            DaoHint(stringResource(empty))
        }
        phaseGroups.forEach { (titleRes, matches) ->
            val items = proposals.filter { matches(it.second) }
            if (items.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                DaoHint(stringResource(titleRes).uppercase())
                items.forEach { (proposal, phase) ->
                    ProposalCard(proposal, phase, names) { onSelectProposal(proposal.proposalBullaB58) }
                }
            }
        }
    }
}

@Composable
private fun ProposalCard(
    proposal: DarkfiDaoProposalSummary,
    phase: DaoProposalPhase,
    names: DaoTokenNames,
    onClick: () -> Unit,
) {
    DaoCard(onClick = onClick) {
        BodyMedium(text = paymentTitle(proposal, names))
        DaoPayment.parse(proposal.summaryLine)?.let {
            DaoHint(stringResource(R.string.ns_dao_to_recipient, it.recipientShort))
        }
        val color =
            if (phase is DaoProposalPhase.Voting) {
                WalletTheme.colors.onBackgroundHeader
            } else {
                WalletTheme.colors.secondaryTitleText
            }
        BodySmall(text = phaseDetail(phase), color = color)
    }
}

@Composable
private fun AboutDao(dao: DarkfiDaoSummary) {
    val context = LocalContext.current
    DaoDisclosure(stringResource(R.string.ns_dao_about)) {
        DetailLine(stringResource(R.string.ns_dao_passes_when), dao.rulesSummary())
        DetailLine(
            stringResource(R.string.ns_dao_proposer_minimum),
            stringResource(R.string.ns_dao_tokens_amount, dao.proposerLimitDisplay)
        )
        CopyableDetailLine(context, stringResource(R.string.ns_dao_governance_token), dao.govTokenId)
        CopyableDetailLine(context, stringResource(R.string.ns_dao_id), dao.bullaB58)
        BlockLine(R.string.ns_dao_on_chain_since, dao.mintHeight)
    }
}

private val shareRoles =
    listOf(
        Triple(R.string.ns_dao_share_proposer, R.string.ns_dao_share_proposer_hint, "proposer"),
        Triple(R.string.ns_dao_share_voter, R.string.ns_dao_share_voter_hint, "voter"),
        Triple(R.string.ns_dao_share_executor, R.string.ns_dao_share_executor_hint, "executor"),
        Triple(R.string.ns_dao_share_all, R.string.ns_dao_share_all_hint, "all"),
    )

@Composable
private fun ShareAccess(
    busy: Boolean,
    onExport: (String) -> Unit,
) {
    DaoDisclosure(stringResource(R.string.ns_dao_share_access)) {
        DaoHint(stringResource(R.string.ns_dao_share_hint))
        shareRoles.forEach { (title, hint, role) ->
            Spacer(modifier = Modifier.height(8.dp))
            DaoCard(onClick = if (busy) null else ({ onExport(role) })) {
                BodyMedium(text = stringResource(title))
                DaoHint(stringResource(hint))
            }
        }
    }
}

// ── One proposal ────────────────────────────────────────────────────────

@Composable
fun DaoProposalDetailScreen(
    viewModel: DaoViewModel,
    onBack: () -> Unit,
) {
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val detail by viewModel.proposalDetail.collectAsStateWithLifecycle()
    val names by viewModel.tokenNames.collectAsStateWithLifecycle()
    val dao by viewModel.selectedDao.collectAsStateWithLifecycle()
    val tip by viewModel.chainTip.collectAsStateWithLifecycle()
    val flow by viewModel.flow.collectAsStateWithLifecycle()

    DaoScaffold(title = stringResource(R.string.ns_dao_proposal_title), onBack = onBack) {
        val current = detail
        when {
            loading -> {
                DaoLoading()
            }

            error != null -> {
                DaoMessage(error.orEmpty())
            }

            current == null -> {
                DaoMessage(stringResource(R.string.ns_dao_proposal_missing))
            }

            else -> {
                val phase = DaoProposalPhase.of(current.summary, tip)
                ProposalHeader(current.summary, phase, names, current.hasPlaintextData)
                ProposalActions(
                    roles =
                        ProposalRoles(
                            canVote = dao?.canVote == true,
                            canExec = dao?.canExec == true,
                            hasPaymentDetails = current.hasPlaintextData,
                        ),
                    phase = phase,
                    onVote = viewModel::startVote,
                    onPayOut = viewModel::startPayOut,
                )
                ProposalDetails(current)
            }
        }
    }
    DaoTxFlowHost(flow, remember(viewModel) { viewModel.flowActions() })
}

@Composable
private fun ProposalHeader(
    proposal: DarkfiDaoProposalSummary,
    phase: DaoProposalPhase,
    names: DaoTokenNames,
    hasPaymentDetails: Boolean,
) {
    Column {
        TitleLarge(text = paymentTitle(proposal, names))
        DaoPayment.parse(proposal.summaryLine)?.let {
            DaoHint(stringResource(R.string.ns_dao_to_recipient, it.recipientShort))
        }
        if (!hasPaymentDetails) {
            DaoHint(stringResource(R.string.ns_dao_no_payment_details))
        }
        DaoHint(proposal.daoName)
        Spacer(modifier = Modifier.height(16.dp))
        DaoCard {
            TitleMedium(text = phaseTitle(phase))
            DaoHint(phaseDetail(phase))
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

/** Which keys this wallet holds for the proposal's DAO. */
private data class ProposalRoles(
    val canVote: Boolean,
    val canExec: Boolean,
    /** Paying out needs the proposal's plaintext calls, which only some wallets hold. */
    val hasPaymentDetails: Boolean,
)

@Composable
private fun ProposalActions(
    roles: ProposalRoles,
    phase: DaoProposalPhase,
    onVote: (Boolean) -> Unit,
    onPayOut: () -> Unit,
) {
    val voting = phase is DaoProposalPhase.Voting
    val ended = phase == DaoProposalPhase.Ended
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 16.dp)) {
        if (roles.canVote && voting) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PrimaryButton(onClick = { onVote(true) }, text = stringResource(R.string.ns_dao_vote_yes))
                SecondaryButton(onClick = { onVote(false) }, text = stringResource(R.string.ns_dao_vote_no))
            }
            DaoHint(stringResource(R.string.ns_dao_vote_hint))
        }
        if (roles.canExec && (voting || ended)) {
            PayOutAction(hasPaymentDetails = roles.hasPaymentDetails, ended = ended, onPayOut = onPayOut)
        }
        if (!roles.canVote && !roles.canExec && phase != DaoProposalPhase.Paid) {
            DaoHint(stringResource(R.string.ns_dao_follow_only))
        }
    }
}

/** Pay out once voting ends, or early with the early key. Needs the proposal's payment details. */
@Composable
private fun PayOutAction(
    hasPaymentDetails: Boolean,
    ended: Boolean,
    onPayOut: () -> Unit,
) {
    when {
        !hasPaymentDetails -> {
            DaoHint(stringResource(R.string.ns_dao_pay_out_needs_details))
        }

        ended -> {
            PrimaryButton(onClick = onPayOut, text = stringResource(R.string.ns_dao_pay_out))
            DaoHint(stringResource(R.string.ns_dao_pay_out_hint))
        }

        else -> {
            SecondaryButton(onClick = onPayOut, text = stringResource(R.string.ns_dao_pay_out_early))
            DaoHint(stringResource(R.string.ns_dao_pay_out_early_hint))
        }
    }
}

@Composable
private fun ProposalDetails(detail: DarkfiDaoProposalDetail) {
    val context = LocalContext.current
    val proposal = detail.summary
    DaoDisclosure(stringResource(R.string.ns_dao_details)) {
        CopyableDetailLine(context, stringResource(R.string.ns_dao_proposal_id), proposal.proposalBullaB58)
        DetailLine(stringResource(R.string.ns_dao_voting_time), windowsText(proposal.durationBlockwindows))
        BlockLine(R.string.ns_dao_proposed_at, proposal.mintHeight)
        BlockLine(R.string.ns_dao_voting_closes, DaoVotingClock.endHeight(proposal))
        BlockLine(R.string.ns_dao_paid_at, proposal.execHeight)
        detail.proposeTxHash?.let { CopyableDetailLine(context, stringResource(R.string.ns_dao_propose_tx), it) }
        detail.execTxHash?.let { CopyableDetailLine(context, stringResource(R.string.ns_dao_exec_tx), it) }
    }
}

/** "Label: block N", skipped when the height is unknown. */
@Composable
private fun BlockLine(
    @StringRes label: Int,
    height: Long?,
) {
    height?.let { DetailLine(stringResource(label), stringResource(R.string.ns_dao_block, it)) }
}

// ── Scaffold ────────────────────────────────────────────────────────────

@Composable
private fun DaoScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val margin = dimensionResource(id = R.dimen.screen_standard_margin)
    // Root DAO hub matches Dex / Settings title inset (standard margin + wordmark clearance).
    val wordmarkClearance =
        if (onBack == null && LocalCyberpunkChrome.current) {
            dimensionResource(id = R.dimen.wallpaper_wordmark_clearance)
        } else {
            0.dp
        }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = margin, end = margin, bottom = margin, top = margin + wordmarkClearance),
    ) {
        if (onBack != null) {
            NighthawkTopBar(onLeadingClick = onBack, leading = NighthawkTopBarLeading.Back, title = title)
            Spacer(modifier = Modifier.height(16.dp))
        } else {
            // Same TitleMedium placement as DexComingSoonView / SettingsView.
            TitleMedium(text = title.uppercase())
            Spacer(modifier = Modifier.height(12.dp))
        }
        content()
    }
}

private fun String.trimDecimal(): String = toBigDecimalOrNull()?.stripTrailingZeros()?.toPlainString() ?: this

@Preview
@Composable
private fun DaoHubPreview() {
    WalletTheme(darkTheme = false) {
        Surface {
            Column(Modifier.padding(16.dp)) {
                TitleLarge(stringResource(R.string.ns_dao_hub_title))
                BodySmall(stringResource(R.string.ns_dao_hub_intro))
            }
        }
    }
}

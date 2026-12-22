@file:Suppress("TooManyFunctions")

package com.nighthawkapps.lib.android.ui.screen.dao.view

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoNextStep
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoPayment
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoProposalPhase
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoStanding
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoTokenNames
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoTreasury
import com.nighthawkapps.lib.android.ui.screen.dao.model.isUnimported
import com.nighthawkapps.lib.android.ui.screen.dao.model.nextStepFor
import com.nighthawkapps.lib.android.ui.screen.dao.viewmodel.DaoViewModel

// ── Hub ─────────────────────────────────────────────────────────────────

@Composable
fun DaoHubScreen(
    viewModel: DaoViewModel,
    onSelectDao: (String) -> Unit,
    onSelectProposal: (String) -> Unit,
    onBack: (() -> Unit)? = null,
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
        DaoButtons {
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
            loading -> {
                DaoLoading()
            }

            error != null -> {
                DaoMessage(error.orEmpty())
            }

            else -> {
                NeedsYou(waitingItems(daos, allProposals, tip), names, onSelectProposal)
                DaoList(daos, openVotesByDao(daos, allProposals, tip), onSelectDao)
            }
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

/** A proposal that waits for this member. */
private data class WaitingItem(
    val dao: DarkfiDaoSummary,
    val proposal: DarkfiDaoProposalSummary,
    val step: DaoNextStep,
)

/** Votes and payouts that wait for this member, over all DAOs. */
private fun waitingItems(
    daos: List<DarkfiDaoSummary>,
    proposals: List<DarkfiDaoProposalSummary>,
    tip: Long?,
): List<WaitingItem> =
    daos.flatMap { dao ->
        proposals.filter { it.daoBullaB58 == dao.bullaB58 }.mapNotNull { proposal ->
            nextStepFor(dao, proposal, DaoProposalPhase.of(proposal, tip))?.let { WaitingItem(dao, proposal, it) }
        }
    }

@Composable
private fun NeedsYou(
    items: List<WaitingItem>,
    names: DaoTokenNames,
    onSelectProposal: (String) -> Unit,
) {
    if (items.isEmpty()) return
    DaoCard(highlight = true) {
        TitleMedium(text = stringResource(R.string.ns_dao_needs_you))
        items.forEach { (dao, proposal, step) ->
            val action =
                stringResource(
                    if (step == DaoNextStep.Vote) R.string.ns_dao_needs_vote else R.string.ns_dao_needs_payout,
                )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable { onSelectProposal(proposal.proposalBullaB58) }
                        .padding(vertical = 8.dp),
            ) {
                StarSignArt(dao.bullaB58, size = 36.dp)
                Column(modifier = Modifier.weight(1f)) {
                    BodyMedium(text = paymentTitle(proposal, names))
                    DaoHint("${dao.name} · $action")
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(16.dp))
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
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            StarSignArt(dao.bullaB58)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                TitleMedium(text = dao.name)
                BodySmall(text = dao.roleSummary())
                DaoHint(dao.rulesSummary())
                when {
                    openVotes > 0 -> {
                        DaoPill(
                            pluralStringResource(R.plurals.ns_dao_open_votes, openVotes, openVotes),
                            highlight = true,
                        )
                    }

                    dao.mintHeight == null -> {
                        DaoPill(stringResource(R.string.ns_dao_phase_pending), highlight = false)
                    }
                }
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
                DaoIntro(group.bullaB58) {
                    BodySmall(text = group.roleSummary())
                    DaoHint(group.rulesSummary())
                }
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

/** The star sign of a DAO next to what is said about it. */
@Composable
internal fun DaoIntro(
    bullaB58: String,
    content: @Composable () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        StarSignArt(bullaB58)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) { content() }
    }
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
        DaoButtons {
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

private typealias PhasedProposal = Pair<DarkfiDaoProposalSummary, DaoProposalPhase>

private val PhasedProposal.lost: Boolean get() = DaoStanding.of(second, first.tally) == DaoStanding.Failed

private val phaseGroups: List<Pair<Int, (PhasedProposal) -> Boolean>> =
    listOf(
        R.string.ns_dao_group_voting to { it.second is DaoProposalPhase.Voting },
        R.string.ns_dao_group_ended to { it.second == DaoProposalPhase.Ended && !it.lost },
        R.string.ns_dao_group_pending to { it.second == DaoProposalPhase.Pending },
        R.string.ns_dao_group_paid to { it.second == DaoProposalPhase.Paid },
        R.string.ns_dao_not_passed to { it.lost },
    )

@Composable
private fun ProposalGroups(
    canPropose: Boolean,
    proposals: List<PhasedProposal>,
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
            val items = proposals.filter(matches)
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
        val standing = DaoStanding.of(phase, proposal.tally)
        if (standing != DaoStanding.None) {
            proposal.tally?.let { VoteBar(it) }
            val ownVote = ownVoteText(proposal.tally)
            BodySmall(text = listOfNotNull(standingText(standing, proposal.tally), ownVote).joinToString(" · "))
        }
        if (standing != DaoStanding.Passed && standing != DaoStanding.Failed) DaoHint(phaseDetail(phase))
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

/** "Label: block N", skipped when the height is unknown. */
@Composable
internal fun BlockLine(
    @StringRes label: Int,
    height: Long?,
) {
    height?.let { DetailLine(stringResource(label), stringResource(R.string.ns_dao_block, it)) }
}

// ── Scaffold ────────────────────────────────────────────────────────────

@Composable
internal fun DaoScaffold(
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

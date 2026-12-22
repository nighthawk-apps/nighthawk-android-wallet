package com.nighthawkapps.lib.android.ui.screen.dao.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoProposalDetail
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoProposalSummary
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoSummary
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoTally
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.component.BodyMedium
import com.nighthawkapps.lib.android.ui.design.component.BodySmall
import com.nighthawkapps.lib.android.ui.design.component.PrimaryButton
import com.nighthawkapps.lib.android.ui.design.component.SecondaryButton
import com.nighthawkapps.lib.android.ui.design.component.TitleLarge
import com.nighthawkapps.lib.android.ui.design.component.TitleMedium
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoPayment
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoProposalPhase
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoStanding
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoTokenNames
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoVotingClock
import com.nighthawkapps.lib.android.ui.screen.dao.model.canPayOut
import com.nighthawkapps.lib.android.ui.screen.dao.viewmodel.DaoViewModel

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
                ProposalHeader(current.summary, names, current.hasPlaintextData)
                ProposalResult(current.summary, phase)
                dao?.let { ProposalActions(it, current, phase, viewModel::startVote, viewModel::startPayOut) }
                ProposalDetails(current)
            }
        }
    }
    DaoTxFlowHost(flow, remember(viewModel) { viewModel.flowActions() })
}

@Composable
private fun ProposalHeader(
    proposal: DarkfiDaoProposalSummary,
    names: DaoTokenNames,
    hasPaymentDetails: Boolean,
) {
    Column(modifier = Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DaoIntro(proposal.daoBullaB58) {
            TitleLarge(text = paymentTitle(proposal, names))
            val recipient =
                DaoPayment.parse(proposal.summaryLine)?.let {
                    stringResource(R.string.ns_dao_to_recipient, it.recipientShort)
                }
            DaoHint(listOfNotNull(proposal.daoName, recipient).joinToString(" · "))
        }
        if (!hasPaymentDetails) DaoHint(stringResource(R.string.ns_dao_no_payment_details))
    }
}

/** Where the proposal is on its way, and how the vote stands. */
@Composable
private fun ProposalResult(
    proposal: DarkfiDaoProposalSummary,
    phase: DaoProposalPhase,
) {
    val tally = proposal.tally
    val standing = DaoStanding.of(phase, tally)
    DaoCard {
        ProposalPath(phase, tally)
        Spacer(modifier = Modifier.height(8.dp))
        if (standing != DaoStanding.None) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
                VoteDial(phase, tally, proposal.durationBlockwindows)
            }
        }
        when (standing) {
            DaoStanding.Passed -> {
                TitleMedium(text = standingText(standing, tally))
                DaoHint(stringResource(R.string.ns_dao_needs_payout))
            }

            DaoStanding.Failed -> {
                TitleMedium(text = standingText(standing, tally))
            }

            else -> {
                TitleMedium(text = phaseTitle(phase))
                DaoHint(phaseDetail(phase))
                if (standing != DaoStanding.None) BodySmall(text = standingText(standing, tally))
            }
        }
        if (tally != null && standing != DaoStanding.None) VoteCounts(tally)
        ownVoteText(tally)?.let { DaoPill(it, highlight = true) }
    }
    Spacer(modifier = Modifier.height(16.dp))
}

@Composable
private fun VoteCounts(tally: DarkfiDaoTally) {
    val counts =
        listOf(
            R.string.ns_dao_vote_yes_label to tally.yesDisplay,
            R.string.ns_dao_vote_no_label to tally.noDisplay,
            R.string.ns_dao_quorum to tally.quorumDisplay,
        )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 4.dp)) {
        counts.forEach { (label, value) ->
            Column(modifier = Modifier.weight(1f)) {
                DaoHint(stringResource(label))
                BodyMedium(text = value)
            }
        }
    }
}

@Composable
private fun ProposalActions(
    dao: DarkfiDaoSummary,
    detail: DarkfiDaoProposalDetail,
    phase: DaoProposalPhase,
    onVote: (Boolean) -> Unit,
    onPayOut: () -> Unit,
) {
    val proposal = detail.summary
    val voting = phase is DaoProposalPhase.Voting
    val mayVote = dao.canVote && voting && proposal.tally?.ownVote == null
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 16.dp)) {
        if (mayVote) {
            DaoButtons {
                PrimaryButton(onClick = { onVote(true) }, text = stringResource(R.string.ns_dao_vote_yes))
                SecondaryButton(onClick = { onVote(false) }, text = stringResource(R.string.ns_dao_vote_no))
            }
            DaoHint(stringResource(R.string.ns_dao_vote_hint))
        }
        when {
            canPayOut(dao, proposal, phase) -> {
                PayOutAction(early = voting, onPayOut = onPayOut)
            }

            dao.canExec && !detail.hasPlaintextData && phase != DaoProposalPhase.Paid -> {
                DaoHint(stringResource(R.string.ns_dao_pay_out_needs_details))
            }

            dao.canExec && voting && !mayVote -> {
                DaoHint(stringResource(R.string.ns_dao_pay_after_pass))
            }
        }
        if (!dao.canVote && !dao.canExec && phase != DaoProposalPhase.Paid) {
            DaoHint(stringResource(R.string.ns_dao_follow_only))
        }
    }
}

/** Pay out once the vote passed, or early with the early key. */
@Composable
private fun PayOutAction(
    early: Boolean,
    onPayOut: () -> Unit,
) {
    if (early) {
        SecondaryButton(onClick = onPayOut, text = stringResource(R.string.ns_dao_pay_out_early))
        DaoHint(stringResource(R.string.ns_dao_pay_out_early_hint))
    } else {
        PrimaryButton(onClick = onPayOut, text = stringResource(R.string.ns_dao_pay_out))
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

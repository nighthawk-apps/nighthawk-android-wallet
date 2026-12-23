package com.nighthawkapps.lib.android.ui.screen.dao.view

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoProposalSummary
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoSummary
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoDuration
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoPayment
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoProposalPhase
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoTokenNames
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoTreasury
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoVotingClock
import kotlin.math.roundToInt

/** "3 days", "1 day 4 hours", "8 hours", "1 hour". */
@Composable
internal fun durationText(duration: DaoDuration): String {
    val hours = duration.hours.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val days = duration.days.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val shownHours = if (days == 0) hours.coerceAtLeast(1) else hours
    return when {
        days == 0 -> {
            pluralStringResource(R.plurals.ns_dao_hours, shownHours, shownHours)
        }

        hours == 0 -> {
            pluralStringResource(R.plurals.ns_dao_days, days, days)
        }

        else -> {
            stringResource(
                R.string.ns_dao_days_hours,
                pluralStringResource(R.plurals.ns_dao_days, days, days),
                pluralStringResource(R.plurals.ns_dao_hours, hours, hours),
            )
        }
    }
}

@Composable
internal fun windowsText(windows: Long): String = durationText(DaoVotingClock.duration(windows))

@Composable
internal fun phaseTitle(phase: DaoProposalPhase): String =
    stringResource(
        when (phase) {
            DaoProposalPhase.Pending -> R.string.ns_dao_phase_pending
            is DaoProposalPhase.Voting -> R.string.ns_dao_phase_voting
            DaoProposalPhase.Ended -> R.string.ns_dao_phase_ended
            DaoProposalPhase.Paid -> R.string.ns_dao_phase_paid
        },
    )

@Composable
internal fun phaseDetail(phase: DaoProposalPhase): String =
    when (phase) {
        DaoProposalPhase.Pending -> {
            stringResource(R.string.ns_dao_phase_pending_detail)
        }

        is DaoProposalPhase.Voting -> {
            phase.secondsLeft?.let {
                stringResource(R.string.ns_dao_phase_voting_detail, durationText(DaoDuration.ofSeconds(it)))
            } ?: stringResource(R.string.ns_dao_phase_voting_unknown)
        }

        DaoProposalPhase.Ended -> {
            stringResource(R.string.ns_dao_phase_ended_detail)
        }

        DaoProposalPhase.Paid -> {
            stringResource(R.string.ns_dao_phase_paid_detail)
        }
    }

/** "Pay 2.5 DRK", or "1 payment · 7db3Bx…" when this wallet cannot read the transfer. */
@Composable
internal fun paymentTitle(
    proposal: DarkfiDaoProposalSummary,
    names: DaoTokenNames,
): String =
    DaoPayment.parse(proposal.summaryLine)?.let {
        stringResource(R.string.ns_dao_pay_title, it.amount, names.label(it.tokenId))
    } ?: "${stringResource(R.string.ns_dao_one_payment)} · ${proposal.proposalBullaB58.take(6)}…"

@Composable
internal fun DarkfiDaoSummary.roleSummary(): String {
    val roles =
        listOfNotNull(
            stringResource(R.string.ns_dao_role_propose).takeIf { canPropose },
            stringResource(R.string.ns_dao_role_vote).takeIf { canVote },
            stringResource(R.string.ns_dao_role_pay).takeIf { canExec },
        )
    return if (roles.isEmpty()) {
        stringResource(R.string.ns_dao_view_only)
    } else {
        stringResource(R.string.ns_dao_you_can, roles.joinToString(" · "))
    }
}

@Composable
internal fun DarkfiDaoSummary.rulesSummary(): String =
    stringResource(R.string.ns_dao_rules_summary, quorumDisplay, approvalRatioPercent.roundToInt().toString())

@Composable
internal fun treasuryNote(note: DaoTreasury.Note): String =
    when (note) {
        DaoTreasury.Note.Empty -> stringResource(R.string.ns_dao_treasury_empty)
        DaoTreasury.Note.Pending -> stringResource(R.string.ns_dao_treasury_pending)
        DaoTreasury.Note.NoKey -> stringResource(R.string.ns_dao_treasury_no_key)
        is DaoTreasury.Note.Text -> note.text
    }

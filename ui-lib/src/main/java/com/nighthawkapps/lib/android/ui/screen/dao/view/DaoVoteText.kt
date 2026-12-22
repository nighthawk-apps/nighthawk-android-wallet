package com.nighthawkapps.lib.android.ui.screen.dao.view

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoTally
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoStanding
import java.math.BigDecimal

/** "60", "82.8". */
internal fun percentText(percent: Double): String = BigDecimal.valueOf(percent).stripTrailingZeros().toPlainString()

/** One sentence for where the vote stands; empty when there is nothing to say. */
@Composable
internal fun standingText(
    standing: DaoStanding,
    tally: DarkfiDaoTally?,
): String =
    when (standing) {
        DaoStanding.None -> ""
        DaoStanding.Hidden -> stringResource(R.string.ns_dao_votes_hidden)
        DaoStanding.NoVotes -> stringResource(R.string.ns_dao_no_votes_yet)
        DaoStanding.Short -> stringResource(R.string.ns_dao_votes_missing, tally?.missingDisplay.orEmpty())
        DaoStanding.Passing -> stringResource(R.string.ns_dao_passing)
        DaoStanding.Behind -> stringResource(R.string.ns_dao_not_passing)
        DaoStanding.Passed -> stringResource(R.string.ns_dao_passed)
        DaoStanding.Failed -> stringResource(R.string.ns_dao_not_passed)
    }

/** How this wallet voted, or null when it did not. */
@Composable
internal fun ownVoteText(tally: DarkfiDaoTally?): String? {
    val vote = tally?.ownVote ?: return null
    return stringResource(
        when {
            tally.ownVotePending -> R.string.ns_dao_vote_waiting
            vote -> R.string.ns_dao_you_voted_yes
            else -> R.string.ns_dao_you_voted_no
        },
    )
}

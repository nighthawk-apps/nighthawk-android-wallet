package com.nighthawkapps.lib.android.ui.screen.dao.model

import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoProposalSummary
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoSummary
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoTally
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

private val tally =
    DarkfiDaoTally(
        yesDisplay = "3",
        noDisplay = "1",
        quorumDisplay = "4",
        missingDisplay = "0",
        yesPercent = 75.0,
        neededPercent = 60.0,
        turnoutPercent = 100.0,
        passing = true,
        passingEarly = false,
        ownVote = null,
        ownVotePending = false,
    )
private val nobody = tally.copy(yesDisplay = "0", noDisplay = "0", missingDisplay = "4", passing = false)
private val voting = DaoProposalPhase.Voting(3_600L)

private fun member(
    canVote: Boolean = true,
    canExec: Boolean = true,
) = DarkfiDaoSummary(
    name = "Guild",
    bullaB58 = "bulla-guild",
    govTokenId = "VOTE",
    quorumDisplay = "4",
    proposerLimitDisplay = "1",
    approvalRatioPercent = 60.0,
    mintHeight = 1L,
    canPropose = true,
    canVote = canVote,
    canExec = canExec,
)

private fun proposal(
    tally: DarkfiDaoTally?,
    summaryLine: String = "Open · Pay 2.5 DRK to abcdef…",
) = DarkfiDaoProposalSummary(
    proposalBullaB58 = "p1",
    daoName = "Guild",
    daoBullaB58 = "bulla-guild",
    authCallCount = 1,
    durationBlockwindows = 18,
    creationBlockwindow = 800,
    mintHeight = 96_000,
    execHeight = null,
    isExecuted = false,
    summaryLine = summaryLine,
    tally = tally,
)

class DaoVisualsTest {
    /** Desktop and iOS test the same numbers, so a DAO looks alike everywhere. */
    @Test
    fun a_star_sign_is_the_same_on_every_platform() {
        val sign = DaoStarSign.of(BULLA)
        val stars = sign.stars.map { (it.x * 1000).roundToInt() to (it.y * 1000).roundToInt() }
        assertEquals(listOf(467 to 82, 877 to 478, 715 to 785, 377 to 799, 230 to 377), stars)
        assertEquals(listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 0 to 3), sign.lines)
        assertEquals(3, sign.bright)
        assertNotEquals(sign, DaoStarSign.of(BULLA.dropLast(1) + "z"))
    }

    @Test
    fun a_vote_is_described_by_phase_and_count() {
        assertEquals(DaoStanding.None, DaoStanding.of(DaoProposalPhase.Pending, tally))
        assertEquals(DaoStanding.None, DaoStanding.of(DaoProposalPhase.Paid, tally))
        assertEquals(DaoStanding.Hidden, DaoStanding.of(voting, null))
        assertEquals(DaoStanding.NoVotes, DaoStanding.of(voting, nobody))
        assertEquals(DaoStanding.Short, DaoStanding.of(voting, tally.copy(missingDisplay = "2", passing = false)))
        assertEquals(DaoStanding.Behind, DaoStanding.of(voting, tally.copy(passing = false)))
        assertEquals(DaoStanding.Passing, DaoStanding.of(voting, tally))
        assertEquals(DaoStanding.Passed, DaoStanding.of(DaoProposalPhase.Ended, tally))
        assertEquals(DaoStanding.Failed, DaoStanding.of(DaoProposalPhase.Ended, nobody))
    }

    @Test
    fun a_member_is_asked_only_for_what_they_can_do() {
        val ended = DaoProposalPhase.Ended
        assertEquals(DaoNextStep.Vote, nextStepFor(member(), proposal(tally), voting))
        assertNull(nextStepFor(member(), proposal(tally.copy(ownVote = false)), voting))
        assertNull(nextStepFor(member(canVote = false), proposal(tally), voting))
        assertEquals(DaoNextStep.PayOut, nextStepFor(member(), proposal(tally), ended))
        assertNull(nextStepFor(member(), proposal(tally, "Open · 1 payment · Guild"), ended))
        assertNull(nextStepFor(member(), proposal(nobody), ended))
        assertNull(nextStepFor(member(), proposal(null), voting))
    }

    @Test
    fun a_payout_is_offered_only_when_the_network_would_accept_it() {
        val ended = DaoProposalPhase.Ended
        assertFalse(canPayOut(member(), proposal(tally), voting))
        assertTrue(canPayOut(member(), proposal(tally.copy(passingEarly = true)), voting))
        assertTrue(canPayOut(member(), proposal(tally), ended))
        assertFalse(canPayOut(member(), proposal(tally.copy(passing = false)), ended))
        assertFalse(canPayOut(member(canExec = false), proposal(tally), ended))
        assertFalse(canPayOut(member(), proposal(tally), DaoProposalPhase.Paid))
    }

    @Test
    fun the_last_clock_mark_goes_out_when_voting_closes() {
        val window = DaoVotingClock.WINDOW_SECONDS

        fun left(
            windows: Long,
            seconds: Long?,
        ) = DaoClockMarks.of(windows, DaoProposalPhase.Voting(seconds))
        assertEquals(DaoClockMarks(18, 18), left(18, 18 * window))
        assertEquals(DaoClockMarks(18, 2), left(18, window + 1))
        assertEquals(DaoClockMarks(1, 1), left(1, 60))
        assertEquals(DaoClockMarks(24, 12), left(42, 21 * window))
        assertEquals(DaoClockMarks(18, 18), left(18, null))
        assertEquals(DaoClockMarks(18, 0), DaoClockMarks.of(18, DaoProposalPhase.Ended))
    }

    private companion object {
        const val BULLA = "AWnAra8wXPxKfJ6qBqXt3Kto83RLCrC32wWZCZUMfwgy"
    }
}

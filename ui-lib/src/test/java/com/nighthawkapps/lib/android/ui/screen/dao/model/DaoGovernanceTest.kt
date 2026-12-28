package com.nighthawkapps.lib.android.ui.screen.dao.model

import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoProposalSummary
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoSummary
import com.nighthawkapps.lib.android.sdk.dao.DarkfiMintAuthority
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

private fun dao(
    canPropose: Boolean = true,
    canVote: Boolean = true,
    canExec: Boolean = true,
    govTokenId: String = "VOTE",
) = DarkfiDaoSummary(
    name = "Guild",
    bullaB58 = "bulla-guild",
    govTokenId = govTokenId,
    quorumDisplay = "1",
    proposerLimitDisplay = "1",
    approvalRatioPercent = 51.0,
    mintHeight = 1_234,
    canPropose = canPropose,
    canVote = canVote,
    canExec = canExec,
)

/** Created at window 800, votes for 18 windows (3 days); voting closes at block 98 160. */
private fun proposal(
    mintHeight: Long? = 96_000,
    isExecuted: Boolean = false,
) = DarkfiDaoProposalSummary(
    proposalBullaB58 = "p1",
    daoName = "Guild",
    daoBullaB58 = "bulla-guild",
    authCallCount = 1,
    durationBlockwindows = 18,
    creationBlockwindow = 800,
    mintHeight = mintHeight,
    execHeight = null,
    isExecuted = isExecuted,
    summaryLine = "Open · Pay 2.5 DRK to abcdef…",
)

class DaoGovernanceTest {
    @Test
    fun phase_followsChainTip() {
        assertEquals(DaoProposalPhase.Pending, DaoProposalPhase.of(proposal(mintHeight = null), 96_000))
        assertEquals(DaoProposalPhase.Voting(null), DaoProposalPhase.of(proposal(), null))
        assertEquals(DaoProposalPhase.Voting(2_159L * 120), DaoProposalPhase.of(proposal(), 96_000))
        assertEquals(DaoProposalPhase.Voting(120), DaoProposalPhase.of(proposal(), 98_158))
        assertEquals(DaoProposalPhase.Ended, DaoProposalPhase.of(proposal(), 98_159))
        assertEquals(DaoProposalPhase.Paid, DaoProposalPhase.of(proposal(isExecuted = true), 96_000))
    }

    @Test
    fun duration_splitsDaysAndHours() {
        assertEquals(DaoDuration(0, 4), DaoVotingClock.duration(1))
        assertEquals(DaoDuration(1, 0), DaoVotingClock.duration(6))
        assertEquals(DaoDuration(2, 23), DaoDuration.ofSeconds(2_159L * 120))
    }

    @Test
    fun payment_parsesSummaryLine() {
        val payment = DaoPayment.parse("Open · Pay 2.5 DRK to abcdef…")
        assertEquals("2.5", payment?.amount)
        assertEquals("DRK", payment?.tokenId)
        assertEquals("abcdef…", payment?.recipientShort)
        assertNull(DaoPayment.parse("Open · Generic proposal"))
    }

    @Test
    fun treasury_parsesBalancesAndNotes() {
        assertEquals(
            listOf("DRK", "tok-abc"),
            DaoTreasury.parse("1.5 DRK\n0 VOTE\n2 tok-abc").balances.map { it.token },
        )
        assertEquals(DaoTreasury.Note.Empty, DaoTreasury.parse("0 DRK").note)
        assertEquals(DaoTreasury.Note.Pending, DaoTreasury.parse("Waiting for the group to be confirmed on chain").note)
        assertEquals(DaoTreasury.Note.NoKey, DaoTreasury.parse("No key to see the treasury").note)
        assertEquals(DaoTreasury.Note.Text("Not scanned yet"), DaoTreasury.parse("Not scanned yet").note)
    }

    @Test
    fun tokenNames_preferAliasThenShortId() {
        val names = DaoTokenNames.from(authorities = listOf(DarkfiMintAuthority("tok-vote", "VOTE", false)))
        assertEquals("DRK", names.label("DRK"))
        assertEquals("VOTE", names.label("tok-vote"))
        assertEquals("abcdef…wxyz", names.label("abcdefghijklmnopqrstuvwxyz"))
        assertTrue(names.isNative(null))
        assertFalse(names.isNative("tok-vote"))
    }

    @Test
    fun unimportedDao_hasNoKeysAndUnknownToken() {
        assertTrue(dao(canPropose = false, canVote = false, canExec = false, govTokenId = "unknown").isUnimported)
        assertFalse(dao().isUnimported)
    }

    @Test
    fun amounts_rejectExtraDecimals() {
        assertEquals("2.5", positiveDaoAmount("2.50")?.plainAmount())
        assertNull(positiveDaoAmount("0"))
        assertNull(positiveDaoAmount("1.123456789"))
        assertNull(positiveDaoAmount("1.2.3"))
    }

    /** `1e999999999` passed the scale check and was then written out with a billion zeros. */
    @Test
    fun amounts_rejectAnExponentOrASign() {
        listOf("1e2", "1E+2", "+1", "1e999999999").forEach { assertNull(it, positiveDaoAmount(it)) }
    }
}

class DaoVotingClockTest {
    @Test
    fun closeHeight_countsFromTheStartOfTheProposalWindow() {
        // Mined at 119 (window 0): one window closes at 120, a block later.
        assertEquals(120L, DaoVotingClock.closeHeightIfProposedAfter(118, 1))
        // Mined at 120 (window 1): one window closes at 240.
        assertEquals(240L, DaoVotingClock.closeHeightIfProposedAfter(119, 1))
        assertEquals(840L, DaoVotingClock.closeHeightIfProposedAfter(123, 6))
    }

    @Test
    fun votingTime_isShortenedByTheElapsedPartOfTheWindow() {
        // Late in a window, "4 hours" gives almost nothing.
        assertEquals(DaoDuration(0, 0), DaoVotingClock.votingTimeIfProposedAfter(118, 1))
        // At the start of a window it gives the full 4 hours.
        assertEquals(DaoDuration(0, 4), DaoVotingClock.votingTimeIfProposedAfter(119, 1))
        assertEquals(DaoDuration(0, 23), DaoVotingClock.votingTimeIfProposedAfter(123, 6))
    }
}

class DaoTxFlowStateTest {
    @Test
    fun propose_walksStepsOnlyWithValidInput() {
        val treasury = DaoTreasury.parse("5 DRK")
        var flow =
            DaoTxFlowState(
                kind = DaoTxKind.Propose,
                dao = dao(),
                tokens = DaoTxFlowState.treasuryChoices(treasury, DaoTokenNames()),
            )
        assertEquals(DaoTxStep.Amount, flow.step)
        assertSame(flow, flow.next())

        flow = flow.copy(amountInput = "2.50").next()
        assertEquals(DaoTxStep.Recipient, flow.step)
        assertEquals("2.5", flow.amount)

        assertSame(flow, flow.next())
        flow = flow.copy(recipient = "addr", recipientValid = true).next()
        assertEquals(DaoTxStep.Duration, flow.step)
        flow = flow.copy(durationWindows = 6).next()
        assertEquals(DaoTxStep.Review, flow.step)
        assertEquals("DRK", flow.selectedToken?.tokenArg)
    }

    @Test
    fun propose_blocksMoreThanTheTreasuryHolds() {
        fun flow(
            treasury: String,
            amount: String
        ) = DaoTxFlowState(
            kind = DaoTxKind.Propose,
            tokens = DaoTxFlowState.treasuryChoices(DaoTreasury.parse(treasury), DaoTokenNames()),
            amountInput = amount,
        )
        assertTrue(flow("1 DRK", "3").amountExceedsAvailable)
        assertFalse(flow("1 DRK", "3").canContinue)
        assertTrue(flow("1 DRK", "1").canContinue)
        assertFalse(flow("0 DRK", "1").canContinue)
    }

    @Test
    fun fund_blocksMoreThanWalletHolds() {
        val flow =
            DaoTxFlowState(
                kind = DaoTxKind.Fund,
                tokens = listOf(DaoTokenChoice(null, "DRK", "1.5")),
                amountInput = "2",
            )
        assertFalse(flow.canContinue)
        assertTrue(flow.copy(amountInput = "1.5").canContinue)
    }

    @Test
    fun twoTokensWithOneNameStayApart() {
        val flow =
            DaoTxFlowState(
                kind = DaoTxKind.Fund,
                tokens =
                    listOf(
                        DaoTokenChoice(null, "DRK", "1"),
                        DaoTokenChoice("tokenA", "GOV", "5"),
                        DaoTokenChoice("tokenB", "GOV", "9"),
                    ),
                selectedTokenArg = "tokenB",
                amountInput = "7",
            )
        assertEquals("tokenB", flow.selectedToken?.tokenArg)
        assertEquals("GOV", flow.selectedTokenLabel)
        assertTrue(flow.canContinue)
        assertEquals("DRK", flow.copy(selectedTokenArg = null).selectedTokenLabel)
    }

    @Test
    fun emptyTreasury_stillOffersDrk() {
        val choices = DaoTxFlowState.treasuryChoices(DaoTreasury.parse("0 DRK"), DaoTokenNames())
        assertEquals(listOf(DaoTokenChoice(null, "DRK", null)), choices)
    }

    @Test
    fun back_walksStepsThenCloses() {
        val flow = DaoTxFlowState(kind = DaoTxKind.Propose, step = DaoTxStep.Duration)
        assertEquals(DaoTxStep.Recipient, flow.back()?.step)
        assertEquals(DaoTxStep.Amount, flow.back()?.back()?.step)
        assertNull(flow.back()?.back()?.back())
    }

    @Test
    fun back_ignoredWhileSendingAndFailedReturnsToReview() {
        val sending = DaoTxFlowState(kind = DaoTxKind.Exec, step = DaoTxStep.Sending)
        assertSame(sending, sending.back())
        assertEquals(DaoTxStep.Review, sending.copy(step = DaoTxStep.Failed).back()?.step)
    }

    @Test
    fun aTransactionThatMayStillLandIsNotOfferedAgain() {
        val failed = DaoTxFlowState(kind = DaoTxKind.Exec, step = DaoTxStep.Failed, errorMessage = "no route")
        assertEquals(DaoTxStep.Review, failed.retry().step)
        val unknown = failed.copy(errorMessage = "timed out. The payment may still go through. Check your history")
        assertSame(unknown, unknown.retry())
        assertNull(unknown.back())
    }

    @Test
    fun voteAndExec_openOnReview() {
        assertEquals(DaoTxStep.Review, DaoTxFlowState(kind = DaoTxKind.Vote(true)).step)
        assertEquals(DaoTxStep.Review, DaoTxFlowState(kind = DaoTxKind.Exec).step)
    }

    @Test
    fun create_validatesRules() {
        var flow = DaoTxFlowState(kind = DaoTxKind.Create)
        assertFalse(flow.canContinue)
        flow = flow.copy(name = "Guild", governanceToken = "tok-vote").next()
        assertEquals(DaoTxStep.Rules, flow.step)

        flow = flow.copy(quorum = "10", earlyQuorum = "5")
        assertNull("Early quorum below the quorum is refused", flow.earlyValue)
        assertFalse(flow.canContinue)

        flow = flow.copy(earlyQuorum = "20", yesSharePercent = "150")
        assertNull(flow.yesShare)
        assertFalse(flow.canContinue)

        // The chain keeps whole percents: 66.5 would become a rule nobody entered.
        flow = flow.copy(yesSharePercent = "66.5")
        assertNull(flow.yesShare)
        flow = flow.copy(yesSharePercent = "100")
        assertEquals(1.0, flow.yesShare!!, 0.0)
        flow = flow.copy(yesSharePercent = "67.0")
        assertEquals(0.67, flow.yesShare!!, 0.0)
        assertEquals(DaoTxStep.Review, flow.next().step)
        assertEquals("10", flow.quorumValue)
        assertEquals("20", flow.earlyValue)
    }

    @Test
    fun create_blankEarlyQuorumUsesQuorum() {
        assertEquals("3", DaoTxFlowState(kind = DaoTxKind.Create, quorum = "3").earlyValue)
    }

    @Test
    fun trimmed_dropsTrailingZeros() {
        assertEquals("12.5", DaoTxFlowState.trimmed("12.50000000"))
        assertEquals("3", DaoTxFlowState.trimmed("3.00000000"))
    }
}

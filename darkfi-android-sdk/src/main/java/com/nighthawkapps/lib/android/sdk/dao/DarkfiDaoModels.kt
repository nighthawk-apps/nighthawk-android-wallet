package com.nighthawkapps.lib.android.sdk.dao

/**
 * Wallet-imported DAO (read-only M1).
 */
data class DarkfiDaoSummary(
    val name: String,
    val bullaB58: String,
    val govTokenId: String,
    val quorumDisplay: String,
    val proposerLimitDisplay: String,
    val approvalRatioPercent: Double,
    val mintHeight: Long?,
    val canPropose: Boolean,
    val canVote: Boolean,
    val canExec: Boolean,
)

/** How the vote on a proposal stands. Amounts are governance tokens, percentages 0 to 100. */
data class DarkfiDaoTally(
    val yesDisplay: String,
    val noDisplay: String,
    val quorumDisplay: String,
    /** Votes still needed to reach the quorum. */
    val missingDisplay: String,
    /** Share of yes votes, rounded down to a tenth. */
    val yesPercent: Double,
    val neededPercent: Double,
    /** Votes cast, in percent of the quorum, at most 100. */
    val turnoutPercent: Double,
    /** The treasury would pay if voting closed now. */
    val passing: Boolean,
    /** The votes also reach the early pay-out quorum. */
    val passingEarly: Boolean,
    /** How this wallet voted; null when it did not. */
    val ownVote: Boolean?,
    /** This wallet's vote was sent and is not in a block yet. */
    val ownVotePending: Boolean,
)

data class DarkfiDaoProposalSummary(
    val proposalBullaB58: String,
    val daoName: String,
    val daoBullaB58: String,
    val authCallCount: Int,
    val durationBlockwindows: Long,
    val creationBlockwindow: Long,
    val mintHeight: Long?,
    val execHeight: Long?,
    val isExecuted: Boolean,
    val summaryLine: String,
    /** Null when the wallet does not hold the key that reads the votes. */
    val tally: DarkfiDaoTally? = null,
) {
    val statusLabel: String
        get() =
            when {
                isExecuted -> "Paid"
                mintHeight != null -> "Open"
                else -> "Waiting"
            }

    /** Payment line when the summary has payout text. Otherwise a generic proposal. */
    val paymentTitle: String
        get() {
            val rest = summaryLine.substringAfter("· ", summaryLine).trim()
            return if (rest.startsWith("Pay ")) rest else "Generic proposal"
        }
}

data class DarkfiMintAuthority(
    val tokenId: String,
    val alias: String?,
    val frozen: Boolean,
)

data class DarkfiDaoProposalDetail(
    val summary: DarkfiDaoProposalSummary,
    val proposeTxHash: String?,
    val execTxHash: String?,
    val hasPlaintextData: Boolean,
)

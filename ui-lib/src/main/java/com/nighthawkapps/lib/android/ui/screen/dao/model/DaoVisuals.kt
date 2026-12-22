package com.nighthawkapps.lib.android.ui.screen.dao.model

import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoProposalSummary
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoSummary
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoTally
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/*
 * What the DAO pictures show, without the drawing. Desktop (`dao-visuals.ts`)
 * and iOS (`DaoVisuals.swift`) compute the same values; the tests share vectors.
 */

/** A point in a unit square, 0 to 1. */
data class DaoStar(
    val x: Double,
    val y: Double,
)

/**
 * The small constellation of a DAO, computed from its id. It is the same on
 * every device, so a member can tell two DAOs with one name apart.
 */
data class DaoStarSign(
    val stars: List<DaoStar>,
    /** Pairs of star indexes joined by a line. */
    val lines: List<Pair<Int, Int>>,
    /** Index of the brightest star. */
    val bright: Int,
) {
    companion object {
        private const val MIN_STARS = 5
        private const val EXTRA_STARS = 4
        private const val CENTER = 0.5
        private const val TURN_JITTER = 0.7
        private const val MIN_RADIUS = 0.18
        private const val RADIUS_RANGE = 0.26

        fun of(id: String): DaoStarSign {
            val numbers = Numbers(id)
            val count = MIN_STARS + numbers.below(EXTRA_STARS)
            val stars =
                List(count) { index ->
                    val turn = (index + (numbers.fraction() - CENTER) * TURN_JITTER) / count
                    val radius = MIN_RADIUS + numbers.fraction() * RADIUS_RANGE
                    DaoStar(CENTER + radius * sin(turn * 2 * PI), CENTER - radius * cos(turn * 2 * PI))
                }
            // An open line through the stars, with one branch across.
            val branch = numbers.below(2) to BRANCH_FROM + numbers.below(count - BRANCH_FROM)
            val lines = (0 until count - 1).map { it to it + 1 } + branch
            return DaoStarSign(stars, lines, numbers.below(count))
        }

        private const val BRANCH_FROM = 3
    }

    /** FNV-1a over the id, then xorshift32: 32-bit steps every platform repeats exactly. */
    private class Numbers(
        id: String,
    ) {
        private var state =
            id
                .fold(FNV_OFFSET) { hash, char -> (hash xor char.code.toUInt()) * FNV_PRIME }
                .takeIf { it != 0u } ?: 1u

        private fun next(): UInt {
            state = state xor (state shl SHIFT_A)
            state = state xor (state shr SHIFT_B)
            state = state xor (state shl SHIFT_C)
            return state
        }

        fun below(limit: Int): Int = (next() % limit.toUInt()).toInt()

        fun fraction(): Double = below(HUNDRED) / HUNDRED.toDouble()

        private companion object {
            const val FNV_OFFSET = 0x811c9dc5u
            const val FNV_PRIME = 0x01000193u
            const val SHIFT_A = 13
            const val SHIFT_B = 17
            const val SHIFT_C = 5
            const val HUNDRED = 100
        }
    }
}

/** Where a vote stands. */
enum class DaoStanding {
    /** Not on chain yet, or paid: there is no result to show. */
    None,

    /** The wallet does not hold the key that reads votes. */
    Hidden,
    NoVotes,

    /** Fewer votes than the quorum. */
    Short,
    Passing,
    Behind,
    Passed,
    Failed,
    ;

    companion object {
        fun of(
            phase: DaoProposalPhase,
            tally: DarkfiDaoTally?,
        ): DaoStanding =
            when {
                phase == DaoProposalPhase.Pending || phase == DaoProposalPhase.Paid -> None
                tally == null -> Hidden
                phase == DaoProposalPhase.Ended -> if (tally.passing) Passed else Failed
                else -> open(tally)
            }

        private fun open(tally: DarkfiDaoTally): DaoStanding =
            when {
                tally.passing -> Passing
                !tally.hasVotes -> NoVotes
                tally.missingDisplay == "0" -> Behind
                else -> Short
            }
    }
}

val DarkfiDaoTally.hasVotes: Boolean get() = yesDisplay != "0" || noDisplay != "0"

/** What a member can do next about a proposal. */
enum class DaoNextStep { Vote, PayOut }

/** What waits for this member: a missing vote, or a proposal that passed and is not paid. */
fun nextStepFor(
    dao: DarkfiDaoSummary,
    proposal: DarkfiDaoProposalSummary,
    phase: DaoProposalPhase,
): DaoNextStep? {
    val tally = proposal.tally ?: return null
    return when {
        phase is DaoProposalPhase.Voting && dao.canVote && tally.ownVote == null -> DaoNextStep.Vote
        phase == DaoProposalPhase.Ended && canPayOut(dao, proposal, phase) -> DaoNextStep.PayOut
        else -> null
    }
}

/** Whether to offer the payout. The network refuses it unless the vote passed. */
fun canPayOut(
    dao: DarkfiDaoSummary,
    proposal: DarkfiDaoProposalSummary,
    phase: DaoProposalPhase,
): Boolean {
    val tally = proposal.tally?.takeIf { dao.canExec && DaoPayment.parse(proposal.summaryLine) != null }
    return when {
        tally == null -> false
        phase == DaoProposalPhase.Ended -> tally.passing
        else -> phase is DaoProposalPhase.Voting && tally.passingEarly
    }
}

/**
 * Marks around the vote dial, one for each 4-hour window up to [MAX_MARKS], and
 * how many are still ahead. A window that has begun counts, so the last mark
 * goes out only when voting closes.
 */
data class DaoClockMarks(
    val marks: Int,
    val left: Int,
) {
    companion object {
        const val MAX_MARKS = 24

        fun of(
            durationWindows: Long,
            phase: DaoProposalPhase,
        ): DaoClockMarks {
            val marks = durationWindows.coerceIn(1L, MAX_MARKS.toLong()).toInt()
            val left =
                when (phase) {
                    DaoProposalPhase.Pending -> {
                        marks
                    }

                    is DaoProposalPhase.Voting -> {
                        phase.secondsLeft?.let { marksLeft(it, durationWindows, marks) } ?: marks
                    }

                    DaoProposalPhase.Ended, DaoProposalPhase.Paid -> {
                        0
                    }
                }
            return DaoClockMarks(marks, left)
        }

        private fun marksLeft(
            seconds: Long,
            durationWindows: Long,
            marks: Int,
        ): Int {
            val share = seconds.toDouble() / (durationWindows * DaoVotingClock.WINDOW_SECONDS)
            return ceil(share * marks).toInt().coerceIn(1, marks)
        }
    }
}

/** The step a proposal is at: 0 proposed, 1 voting, 2 result, 3 paid. */
val DaoProposalPhase.pathStep: Int
    get() =
        when (this) {
            DaoProposalPhase.Pending -> 0
            is DaoProposalPhase.Voting -> 1
            DaoProposalPhase.Ended -> 2
            DaoProposalPhase.Paid -> LAST_PATH_STEP
        }

const val LAST_PATH_STEP = 3

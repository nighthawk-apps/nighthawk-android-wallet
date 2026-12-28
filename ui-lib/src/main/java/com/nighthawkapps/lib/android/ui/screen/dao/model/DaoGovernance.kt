package com.nighthawkapps.lib.android.ui.screen.dao.model

import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoProposalSummary
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoSummary
import com.nighthawkapps.lib.android.sdk.dao.DarkfiMintAuthority
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiTokenBalance
import com.nighthawkapps.lib.android.ui.common.typedDecimal
import java.math.BigDecimal

/**
 * Voting-window math from the DarkFi DAO contract (`blockwindow`). A window is
 * 4 hours of blocks. The FFI does not report the block target, so DarkFi's 120 s
 * target is assumed and times derived from it are estimates.
 */
object DaoVotingClock {
    const val BLOCK_TARGET_SECONDS = 120L
    const val WINDOW_SECONDS = 14_400L
    const val BLOCKS_PER_WINDOW = WINDOW_SECONDS / BLOCK_TARGET_SECONDS

    private const val FOUR_HOURS = 1L
    private const val ONE_DAY = 6L
    private const val THREE_DAYS = 18L
    private const val ONE_WEEK = 42L

    /** Voting lengths offered when proposing, in windows: 4 hours, 1 day, 3 days, 1 week. */
    val presets = listOf(FOUR_HOURS, ONE_DAY, THREE_DAYS, ONE_WEEK)
    const val DEFAULT_WINDOWS = THREE_DAYS
    const val MAX_WINDOWS = 540L

    fun window(height: Long): Long = height * BLOCK_TARGET_SECONDS / WINDOW_SECONDS

    /** First block height after voting closes. */
    fun endHeight(proposal: DarkfiDaoProposalSummary): Long =
        (proposal.creationBlockwindow + proposal.durationBlockwindows) * BLOCKS_PER_WINDOW

    fun duration(windows: Long): DaoDuration = DaoDuration.ofSeconds(windows * WINDOW_SECONDS)

    /**
     * First block height after voting closes for a proposal mined in the block
     * after [tip]. The chain counts [windows] from the start of the window that
     * block falls in, not from the block itself.
     */
    fun closeHeightIfProposedAfter(
        tip: Long,
        windows: Long,
    ): Long = (window(tip + 1) + windows) * BLOCKS_PER_WINDOW

    /**
     * Voting time a proposal mined in the block after [tip] really gets. It is
     * shorter than [duration] by however much of the current window has passed.
     */
    fun votingTimeIfProposedAfter(
        tip: Long,
        windows: Long,
    ): DaoDuration {
        val blocks = (closeHeightIfProposedAfter(tip, windows) - (tip + 1)).coerceAtLeast(0L)
        return DaoDuration.ofSeconds(blocks * BLOCK_TARGET_SECONDS)
    }
}

/** Whole days and leftover hours, for "3 days", "1 day 4 hours", "8 hours". */
data class DaoDuration(
    val days: Long,
    val hours: Long,
) {
    companion object {
        fun ofSeconds(seconds: Long): DaoDuration {
            val totalHours = seconds.coerceAtLeast(0L) / SECONDS_PER_HOUR
            return DaoDuration(totalHours / HOURS_PER_DAY, totalHours % HOURS_PER_DAY)
        }

        private const val SECONDS_PER_HOUR = 3_600L
        private const val HOURS_PER_DAY = 24L
    }
}

/** Where a proposal stands, from the wallet's view of the chain. */
sealed interface DaoProposalPhase {
    /** The propose transaction is not on chain yet. */
    data object Pending : DaoProposalPhase

    /** Members can vote. [secondsLeft] is null when the chain tip is unknown. */
    data class Voting(
        val secondsLeft: Long?,
    ) : DaoProposalPhase

    /** Voting has closed and the treasury has not paid. */
    data object Ended : DaoProposalPhase

    data object Paid : DaoProposalPhase

    companion object {
        fun of(
            proposal: DarkfiDaoProposalSummary,
            tip: Long?,
        ): DaoProposalPhase =
            when {
                proposal.isExecuted -> Paid
                proposal.mintHeight == null -> Pending
                tip == null || tip <= 0L -> Voting(null)
                else -> onChain(proposal, tip + 1)
            }

        /** Phase of a confirmed, unpaid proposal as seen by the block after the tip. */
        private fun onChain(
            proposal: DarkfiDaoProposalSummary,
            next: Long,
        ): DaoProposalPhase {
            val closes = proposal.creationBlockwindow + proposal.durationBlockwindows
            if (DaoVotingClock.window(next) >= closes) return Ended
            val blocksLeft = (DaoVotingClock.endHeight(proposal) - next).coerceAtLeast(0L)
            return Voting(blocksLeft * DaoVotingClock.BLOCK_TARGET_SECONDS)
        }
    }
}

/**
 * The payout a transfer proposal commits to, read from its summary line
 * ("<status> · Pay <amount> <token id> to <address prefix>…").
 */
data class DaoPayment(
    val amount: String,
    val tokenId: String,
    val recipientPrefix: String,
) {
    val recipientShort: String get() = "$recipientPrefix…"

    companion object {
        fun parse(summaryLine: String): DaoPayment? {
            val start = summaryLine.indexOf(PAY)
            val words = if (start < 0) emptyList() else summaryLine.substring(start + PAY.length).trim().split(' ')
            val valid = words.size >= MIN_WORDS && words[TO_WORD] == "to"
            return if (valid) DaoPayment(words[0], words[1], words[RECIPIENT_WORD].removeSuffix("…")) else null
        }

        private const val PAY = "Pay "
        private const val TO_WORD = 2
        private const val RECIPIENT_WORD = 3
        private const val MIN_WORDS = RECIPIENT_WORD + 1
    }
}

/** Token names the wallet knows: DRK, aliases, then a short id. */
data class DaoTokenNames(
    val aliases: Map<String, String> = emptyMap(),
) {
    fun label(tokenId: String): String {
        val id = tokenId.trim()
        return when {
            id.isEmpty() || id.equals(NATIVE, ignoreCase = true) -> NATIVE
            id in aliases -> aliases.getValue(id)
            id.length > SHORT_ID_MIN -> "${id.take(SHORT_HEAD)}…${id.takeLast(SHORT_TAIL)}"
            else -> id
        }
    }

    fun isNative(tokenId: String?): Boolean = tokenId.isNullOrBlank() || label(tokenId) == NATIVE

    companion object {
        const val NATIVE = "DRK"
        private const val SHORT_ID_MIN = 12
        private const val SHORT_HEAD = 6
        private const val SHORT_TAIL = 4

        fun from(
            balances: List<DarkfiTokenBalance> = emptyList(),
            authorities: List<DarkfiMintAuthority> = emptyList(),
        ): DaoTokenNames {
            val aliases = mutableMapOf<String, String>()
            balances.forEach { balance ->
                balance.displayLabel?.takeIf { it.isNotBlank() }?.let { aliases[balance.tokenId] = it }
            }
            authorities.forEach { authority ->
                authority.alias?.takeIf { it.isNotBlank() }?.let { aliases[authority.tokenId] = it }
            }
            return DaoTokenNames(aliases)
        }
    }
}

/** One token the treasury holds. [token] is the alias or id `dao_treasury` prints; propose accepts it. */
data class DaoTreasuryBalance(
    val amount: String,
    val token: String,
)

/** `dao_treasury` output: one "<amount> <token>" line per token, or a status sentence. */
data class DaoTreasury(
    val balances: List<DaoTreasuryBalance> = emptyList(),
    val note: Note? = null,
) {
    sealed interface Note {
        data object Empty : Note

        /** The network has not confirmed the DAO yet. */
        data object Pending : Note

        /** This wallet's DAO file has no key for the treasury, as a voter's file. */
        data object NoKey : Note

        /** A message from the wallet core, shown as is. */
        data class Text(
            val text: String,
        ) : Note
    }

    companion object {
        fun parse(text: String): DaoTreasury {
            val balances = mutableListOf<DaoTreasuryBalance>()
            for (line in text.lines().filter { it.isNotBlank() }) {
                val parts = line.trim().split(' ', limit = 2)
                val amount = parts.firstOrNull()?.toBigDecimalOrNull()
                if (parts.size != 2 || amount == null) {
                    val sentence = text.trim()
                    // blackhawk reports these two states with fixed English sentences.
                    val note =
                        when {
                            sentence.startsWith("Waiting for the group") -> Note.Pending
                            sentence.startsWith("No key to see the treasury") -> Note.NoKey
                            else -> Note.Text(sentence)
                        }
                    return DaoTreasury(note = note)
                }
                if (amount.signum() > 0) balances += DaoTreasuryBalance(parts[0], parts[1].trim())
            }
            return DaoTreasury(balances, if (balances.isEmpty()) Note.Empty else null)
        }
    }
}

/** A DAO the scanner saw on chain whose file this wallet has not imported. */
val DarkfiDaoSummary.isUnimported: Boolean
    get() = govTokenId == "unknown" && !canPropose && !canVote && !canExec

/** Amount the user typed, as a plain decimal string with at most 8 places; null when not positive. */
fun positiveDaoAmount(raw: String): BigDecimal? {
    val normalized =
        raw
            .trim()
            .typedDecimal()
            .takeIf { it.length <= MAX_AMOUNT_LENGTH && it.all { c -> c.isDigit() || c == '.' } }
            ?.let { runCatching { BigDecimal(it) }.getOrNull() }
            ?.stripTrailingZeros()
    return normalized?.takeIf { it.signum() > 0 && it.scale() <= DAO_AMOUNT_DECIMALS }
}

fun BigDecimal.plainAmount(): String = stripTrailingZeros().toPlainString()

const val DAO_AMOUNT_DECIMALS = 8

/** More digits than any amount has. An exponent such as `1e999999999` is refused with every other letter. */
private const val MAX_AMOUNT_LENGTH = 64

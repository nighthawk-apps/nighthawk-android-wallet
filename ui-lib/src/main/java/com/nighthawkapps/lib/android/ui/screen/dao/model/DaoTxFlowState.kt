package com.nighthawkapps.lib.android.ui.screen.dao.model

import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoProposalSummary
import com.nighthawkapps.lib.android.sdk.dao.DarkfiDaoSummary
import com.nighthawkapps.lib.android.sdk.wallet.mayStillLand
import java.math.BigDecimal

/** Which DAO transaction a [DaoTxFlowState] builds. */
sealed interface DaoTxKind {
    data object Propose : DaoTxKind

    data object Fund : DaoTxKind

    data class Vote(
        val yes: Boolean,
    ) : DaoTxKind

    data object Exec : DaoTxKind

    data object Create : DaoTxKind
}

enum class DaoTxStep {
    Amount,
    Recipient,
    Duration,
    Details,
    Rules,
    Review,
    Sending,
    Success,
    Failed,
}

/** A token the amount step can use. [tokenArg] is what the FFI takes; null is native DRK. */
data class DaoTokenChoice(
    val tokenArg: String?,
    val label: String,
    val available: String?,
)

/**
 * Step-by-step DAO transaction, shaped like the wallet send flow:
 * enter details → review → broadcast → result. Nothing is broadcast before
 * the review step's confirm button.
 */
data class DaoTxFlowState(
    val kind: DaoTxKind,
    val step: DaoTxStep = steps(kind).first(),
    val dao: DarkfiDaoSummary? = null,
    val proposal: DarkfiDaoProposalSummary? = null,
    val phase: DaoProposalPhase? = null,
    val tokenNames: DaoTokenNames = DaoTokenNames(),
    val tokens: List<DaoTokenChoice> = emptyList(),
    /** [DaoTokenChoice.tokenArg] of the chosen token; null is DRK. Labels can repeat: anyone can name a token. */
    val selectedTokenArg: String? = null,
    val amountInput: String = "",
    val recipient: String = "",
    val recipientValid: Boolean = false,
    val durationWindows: Long = DaoVotingClock.DEFAULT_WINDOWS,
    /** Wallet's chain tip when the flow opened, for real voting close times. */
    val chainTip: Long? = null,
    val name: String = "",
    val governanceToken: String = "",
    val knownTokens: List<DaoTokenChoice> = emptyList(),
    val yesSharePercent: String = "51",
    val quorum: String = "1",
    val proposerMinimum: String = "1",
    val earlyQuorum: String = "",
    val resultId: String? = null,
    val errorMessage: String? = null,
) {
    val selectedToken: DaoTokenChoice?
        get() =
            when (selectedTokenArg) {
                null -> tokens.firstOrNull { it.label == DaoTokenNames.NATIVE }
                else -> tokens.firstOrNull { it.tokenArg == selectedTokenArg }
            }

    val selectedTokenLabel: String get() = selectedToken?.label ?: selectedTokenArg ?: DaoTokenNames.NATIVE

    val amount: String? get() = positiveDaoAmount(amountInput)?.plainAmount()

    /** Funding cannot exceed the wallet balance, a proposal cannot exceed what the treasury holds: drk refuses both. */
    val amountExceedsAvailable: Boolean
        get() {
            val wanted = positiveDaoAmount(amountInput) ?: return false
            val have = selectedToken?.available?.toBigDecimalOrNull() ?: return kind == DaoTxKind.Propose
            return wanted > have
        }

    /** Yes share as a ratio (51 → 0.51), or null outside 1–100. The DAO stores whole percents only. */
    val yesShare: Double?
        get() {
            val percent = positiveDaoAmount(yesSharePercent)?.takeIf { it.scale() <= 0 && it <= HUNDRED }
            return percent?.movePointLeft(2)?.toDouble()
        }

    val quorumValue: String? get() = positiveDaoAmount(quorum)?.plainAmount()

    val proposerValue: String? get() = positiveDaoAmount(proposerMinimum)?.plainAmount()

    /** Early pay-out quorum; blank uses the quorum. Below the quorum is refused. */
    val earlyValue: String?
        get() {
            if (earlyQuorum.isBlank()) return quorumValue
            val early = positiveDaoAmount(earlyQuorum) ?: return null
            val base = positiveDaoAmount(quorum) ?: return null
            return if (early >= base) early.plainAmount() else null
        }

    val canContinue: Boolean
        get() =
            when (step) {
                DaoTxStep.Amount -> amount != null && !amountExceedsAvailable
                DaoTxStep.Recipient -> recipientValid
                DaoTxStep.Duration -> durationWindows > 0
                DaoTxStep.Details -> name.isNotBlank() && governanceToken.isNotBlank()
                DaoTxStep.Rules -> listOf(yesShare, quorumValue, proposerValue, earlyValue).all { it != null }
                else -> false
            }

    val isFirstStep: Boolean get() = steps(kind).firstOrNull() == step

    val payment: DaoPayment? get() = proposal?.let { DaoPayment.parse(it.summaryLine) }

    /** The next input step, or this state when there is none or input is missing. */
    fun next(): DaoTxFlowState {
        if (!canContinue) return this
        val order = steps(kind)
        val index = order.indexOf(step)
        return if (index in 0 until order.lastIndex) copy(step = order[index + 1]) else this
    }

    /** The transaction failed, but the network may have it. Sending it again could do it twice. */
    val mayHaveBeenSent: Boolean get() = step == DaoTxStep.Failed && mayStillLand(errorMessage)

    fun retry(): DaoTxFlowState = if (mayHaveBeenSent) this else copy(step = DaoTxStep.Review, errorMessage = null)

    /** The previous input step; null means close the flow. Ignored while sending or after success. */
    fun back(): DaoTxFlowState? =
        when (step) {
            DaoTxStep.Sending, DaoTxStep.Success -> {
                this
            }

            DaoTxStep.Failed -> {
                if (mayHaveBeenSent) null else copy(step = DaoTxStep.Review)
            }

            else -> {
                val order = steps(kind)
                val index = order.indexOf(step)
                if (index > 0) copy(step = order[index - 1]) else null
            }
        }

    companion object {
        private val HUNDRED = BigDecimal(100)

        fun steps(kind: DaoTxKind): List<DaoTxStep> =
            when (kind) {
                DaoTxKind.Propose -> listOf(DaoTxStep.Amount, DaoTxStep.Recipient, DaoTxStep.Duration, DaoTxStep.Review)
                DaoTxKind.Fund -> listOf(DaoTxStep.Amount, DaoTxStep.Review)
                is DaoTxKind.Vote, DaoTxKind.Exec -> listOf(DaoTxStep.Review)
                DaoTxKind.Create -> listOf(DaoTxStep.Details, DaoTxStep.Rules, DaoTxStep.Review)
            }

        /** Proposal tokens: what the treasury holds, with DRK always offered. */
        fun treasuryChoices(
            treasury: DaoTreasury,
            names: DaoTokenNames,
        ): List<DaoTokenChoice> {
            val held = treasury.balances.map { DaoTokenChoice(it.token, names.label(it.token), it.amount) }
            return if (held.any { it.label == DaoTokenNames.NATIVE }) {
                held
            } else {
                listOf(DaoTokenChoice(null, DaoTokenNames.NATIVE, null)) + held
            }
        }

        /** "12.50000000" → "12.5". */
        fun trimmed(decimal: String): String {
            val value = decimal.toBigDecimalOrNull() ?: return decimal
            return value.stripTrailingZeros().toPlainString()
        }
    }
}

/** What the flow screens can ask for; the view model supplies each one. */
data class DaoTxFlowActions(
    val edit: ((DaoTxFlowState) -> DaoTxFlowState) -> Unit,
    val setRecipient: (String) -> Unit,
    val next: () -> Unit,
    val back: () -> Unit,
    val confirm: () -> Unit,
    val retry: () -> Unit,
    val close: () -> Unit,
)

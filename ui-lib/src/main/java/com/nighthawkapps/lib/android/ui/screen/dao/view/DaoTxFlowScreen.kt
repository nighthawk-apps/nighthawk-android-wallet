@file:Suppress("TooManyFunctions")

package com.nighthawkapps.lib.android.ui.screen.dao.view

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.rememberLottieComposition
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.customColors
import com.nighthawkapps.lib.android.ui.common.pastePlainText
import com.nighthawkapps.lib.android.ui.design.component.BodyMedium
import com.nighthawkapps.lib.android.ui.design.component.BodySmall
import com.nighthawkapps.lib.android.ui.design.component.NighthawkCard
import com.nighthawkapps.lib.android.ui.design.component.NighthawkTopBar
import com.nighthawkapps.lib.android.ui.design.component.NighthawkTopBarLeading
import com.nighthawkapps.lib.android.ui.design.component.OutlinedTextField
import com.nighthawkapps.lib.android.ui.design.component.PrimaryButton
import com.nighthawkapps.lib.android.ui.design.component.RadioButton
import com.nighthawkapps.lib.android.ui.design.component.SecondaryButton
import com.nighthawkapps.lib.android.ui.design.component.TitleLarge
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.SketchGround
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoProposalPhase
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoTxFlowActions
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoTxFlowState
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoTxKind
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoTxStep
import com.nighthawkapps.lib.android.ui.screen.dao.model.DaoVotingClock
import com.nighthawkapps.lib.android.ui.screen.pin.view.spendCheck
import com.nighthawkapps.lib.android.ui.sketch.PaymentArt
import com.nighthawkapps.lib.android.ui.sketch.PaymentPhase
import com.nighthawkapps.lib.android.ui.sound.NighthawkSounds
import kotlinx.coroutines.launch

/** Shows the open DAO transaction flow full screen, the way the wallet send flow looks. */
@Composable
internal fun DaoTxFlowHost(
    flow: DaoTxFlowState?,
    actions: DaoTxFlowActions,
) {
    if (flow == null) return
    val spendCheck = spendCheck()
    val checked = actions.copy(confirm = { spendCheck(actions.confirm) })
    Dialog(
        onDismissRequest = actions.back,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnClickOutside = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        // The dialog has its own window: paint the screen background here or the
        // screen underneath shows through.
        val sketch = LocalSketch.current
        Box(modifier = Modifier.fillMaxSize()) {
            sketch?.let { SketchGround(it) }
            Surface(
                modifier = Modifier.fillMaxSize(),
                color =
                    if (sketch == null) {
                        MaterialTheme.colorScheme.background.copy(alpha = 1f)
                    } else {
                        Color.Transparent
                    },
            ) {
                BackHandler(onBack = actions.back)
                Box(modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                    when (flow.step) {
                        DaoTxStep.Sending, DaoTxStep.Success, DaoTxStep.Failed -> DaoTxResult(flow, actions)
                        else -> DaoTxInputScreen(flow, checked)
                    }
                }
            }
        }
    }
}

/** Broadcast progress and outcome, with the send flow's animations and sound. */
@Composable
private fun DaoTxResult(
    flow: DaoTxFlowState,
    actions: DaoTxFlowActions,
) {
    val context = LocalContext.current
    val animation =
        when (flow.step) {
            DaoTxStep.Sending -> R.raw.lottie_sending
            DaoTxStep.Success -> R.raw.lottie_send_success
            else -> R.raw.lottie_send_failure
        }
    LaunchedEffect(flow.step) {
        if (flow.step == DaoTxStep.Success) NighthawkSounds.sent(context)
    }
    val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(animation))
    Column(
        modifier = Modifier.fillMaxSize().padding(dimensionResource(id = R.dimen.screen_standard_margin)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(24.dp))
        TitleLarge(text = resultTitle(flow), textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(WalletTheme.dimens.spacingSmall))
        resultLines(flow).forEach { (text, danger) ->
            BodyMedium(
                text = text,
                textAlign = TextAlign.Center,
                color = if (danger) WalletTheme.colors.dangerous else WalletTheme.colors.secondaryTitleText,
            )
            Spacer(modifier = Modifier.height(WalletTheme.dimens.spacingSmall))
        }
        Spacer(modifier = Modifier.weight(1f))
        val sketch = LocalSketch.current
        if (sketch != null && !sketch.plain) {
            PaymentArt(
                sketch = sketch,
                phase =
                    when (flow.step) {
                        DaoTxStep.Sending -> PaymentPhase.SENDING
                        DaoTxStep.Success -> PaymentPhase.SENT
                        else -> PaymentPhase.FAILED
                    },
                modifier = Modifier.height(220.dp),
            )
        } else {
            LottieAnimation(
                composition = composition,
                iterations = if (flow.step == DaoTxStep.Sending) LottieConstants.IterateForever else 1,
                modifier = Modifier.height(220.dp),
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        ResultButtons(flow, actions)
    }
}

@Composable
private fun ResultButtons(
    flow: DaoTxFlowState,
    actions: DaoTxFlowActions,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        when (flow.step) {
            DaoTxStep.Success -> {
                FlowButton(stringResource(R.string.ns_dao_done), actions.close)
            }

            DaoTxStep.Failed -> {
                if (flow.mayHaveBeenSent) {
                    FlowButton(stringResource(R.string.ns_dao_close), actions.close)
                } else {
                    FlowButton(stringResource(R.string.ns_dao_try_again), actions.retry)
                    DaoTextButton(stringResource(R.string.ns_dao_close).uppercase(), onClick = actions.close)
                }
            }

            else -> {}
        }
    }
}

@Composable
private fun FlowButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    PrimaryButton(
        onClick = onClick,
        text = text.uppercase(),
        enabled = enabled,
        modifier =
            Modifier.sizeIn(
                minWidth = dimensionResource(id = R.dimen.button_min_width),
                minHeight = dimensionResource(id = R.dimen.button_height),
            ),
    )
}

@Composable
private fun resultTitle(flow: DaoTxFlowState): String =
    when (flow.step) {
        DaoTxStep.Sending -> sendingTitle(flow.kind)
        DaoTxStep.Success -> successTitle(flow.kind)
        else -> stringResource(R.string.ns_dao_failed_title)
    }

/** Body lines under the title; true marks an error line. */
@Composable
private fun resultLines(flow: DaoTxFlowState): List<Pair<String, Boolean>> =
    when (flow.step) {
        DaoTxStep.Sending -> {
            listOf(stringResource(R.string.ns_dao_proving_hint) to false)
        }

        DaoTxStep.Success -> {
            listOfNotNull(successBody(flow.kind) to false, resultLine(flow)?.let { it to false })
        }

        else -> {
            listOfNotNull(
                flow.errorMessage?.let { it to true },
                stringResource(R.string.ns_dao_failed_hint).takeUnless { flow.mayHaveBeenSent }?.let { it to false },
            )
        }
    }

@Composable
private fun DaoTxInputScreen(
    flow: DaoTxFlowState,
    actions: DaoTxFlowActions,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(horizontal = WalletTheme.dimens.spacingDefault)
                .padding(vertical = dimensionResource(id = R.dimen.screen_standard_margin)),
    ) {
        NighthawkTopBar(
            onLeadingClick = { actions.back() },
            leading = if (flow.isFirstStep) NighthawkTopBarLeading.Close else NighthawkTopBarLeading.Back,
            title = flowSubtitle(flow),
        )
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
        ) {
            Spacer(modifier = Modifier.height(WalletTheme.dimens.spacingDefault))
            TitleLarge(
                text = stepTitle(flow),
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(modifier = Modifier.height(WalletTheme.dimens.spacingLarge))
            when (flow.step) {
                DaoTxStep.Amount -> AmountStep(flow, actions)
                DaoTxStep.Recipient -> RecipientStep(flow, actions)
                DaoTxStep.Duration -> DurationStep(flow, actions)
                DaoTxStep.Details -> DetailsStep(flow, actions)
                DaoTxStep.Rules -> RulesStep(flow, actions)
                else -> ReviewStep(flow)
            }
        }
        Spacer(modifier = Modifier.height(WalletTheme.dimens.spacingDefault))
        val review = flow.step == DaoTxStep.Review
        PrimaryButton(
            onClick = { if (review) actions.confirm() else actions.next() },
            text = (if (review) confirmTitle(flow.kind) else stringResource(R.string.ns_dao_continue)).uppercase(),
            enabled = review || flow.canContinue,
            modifier =
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .sizeIn(
                        minWidth = dimensionResource(id = R.dimen.button_min_width),
                        minHeight = dimensionResource(id = R.dimen.button_height),
                    ),
        )
    }
}

// ── Input steps ─────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColumnScope.AmountStep(
    flow: DaoTxFlowState,
    actions: DaoTxFlowActions,
) {
    var menuOpen by remember { mutableStateOf(false) }
    if (flow.tokens.size > 1) {
        ExposedDropdownMenuBox(
            expanded = menuOpen,
            onExpandedChange = { menuOpen = it },
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedTextField(
                value = flow.selectedTokenLabel,
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.ns_dao_token)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = menuOpen) },
                colors = TextFieldDefaults.customColors(),
                modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            )
            ExposedDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                flow.tokens.forEach { token ->
                    DropdownMenuItem(
                        text = { Text(token.available?.let { "${token.label} · $it" } ?: token.label) },
                        onClick = {
                            actions.edit { it.copy(selectedTokenArg = token.tokenArg) }
                            menuOpen = false
                        },
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(WalletTheme.dimens.spacingDefault))
    }
    OutlinedTextField(
        value = flow.amountInput,
        onValueChange = { value -> actions.edit { it.copy(amountInput = value) } },
        singleLine = true,
        textStyle = TextStyle(fontSize = 32.sp, textAlign = TextAlign.Center),
        suffix = { Text(flow.selectedTokenLabel) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        colors = TextFieldDefaults.customColors(),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(modifier = Modifier.height(WalletTheme.dimens.spacingSmall))
    val over = flow.amountExceedsAvailable
    BodyMedium(
        text = amountHint(flow),
        textAlign = TextAlign.Center,
        color = if (over) WalletTheme.colors.dangerous else WalletTheme.colors.secondaryTitleText,
        modifier = Modifier.align(Alignment.CenterHorizontally),
    )
}

@Composable
private fun amountHint(flow: DaoTxFlowState): String {
    val label = flow.selectedTokenLabel
    val available = flow.selectedToken?.available
    return when {
        flow.kind == DaoTxKind.Fund && flow.amountExceedsAvailable -> {
            stringResource(R.string.ns_dao_more_than_you_have)
        }

        flow.kind == DaoTxKind.Fund -> {
            available?.let { stringResource(R.string.ns_dao_you_have, it, label) }
                ?: stringResource(R.string.ns_dao_fund_hint)
        }

        else -> {
            available?.let { stringResource(R.string.ns_dao_treasury_holds, it, label) }
                ?: stringResource(R.string.ns_dao_treasury_holds_none, label)
        }
    }
}

@Composable
private fun RecipientStep(
    flow: DaoTxFlowState,
    actions: DaoTxFlowActions,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val showError = flow.recipient.isNotBlank() && !flow.recipientValid
    Column {
        OutlinedTextField(
            value = flow.recipient,
            onValueChange = actions.setRecipient,
            label = { Text(stringResource(R.string.ns_dao_recipient_placeholder)) },
            isError = showError,
            supportingText = if (showError) ({ Text(stringResource(R.string.ns_dao_recipient_invalid)) }) else null,
            singleLine = true,
            colors = TextFieldDefaults.customColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(WalletTheme.dimens.spacingSmall))
        SecondaryButton(
            onClick = { scope.launch { clipboard.pastePlainText()?.let { actions.setRecipient(it.trim()) } } },
            text = stringResource(R.string.ns_dao_paste),
        )
        Spacer(modifier = Modifier.height(WalletTheme.dimens.spacingSmall))
        DaoHint(stringResource(R.string.ns_dao_recipient_hint))
    }
}

@Composable
private fun DurationStep(
    flow: DaoTxFlowState,
    actions: DaoTxFlowActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DaoVotingClock.presets.forEach { windows ->
            ChoiceRow(windowsText(windows), flow.durationWindows == windows, closesText(flow.chainTip, windows)) {
                actions.edit { it.copy(durationWindows = windows) }
            }
        }
        if (flow.durationWindows !in DaoVotingClock.presets) {
            ChoiceRow(
                stringResource(R.string.ns_dao_custom_duration, windowsText(flow.durationWindows)),
                true,
                closesText(flow.chainTip, flow.durationWindows),
            ) {}
        }
        DaoHint(stringResource(R.string.ns_dao_duration_hint))
    }
}

@Composable
private fun DetailsStep(
    flow: DaoTxFlowState,
    actions: DaoTxFlowActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = flow.name,
            onValueChange = { value -> actions.edit { it.copy(name = value) } },
            label = { Text(stringResource(R.string.ns_dao_name)) },
            placeholder = { Text(stringResource(R.string.ns_dao_name_placeholder)) },
            singleLine = true,
            colors = TextFieldDefaults.customColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        BodyMedium(text = stringResource(R.string.ns_dao_governance_token))
        flow.knownTokens.forEach { token ->
            ChoiceRow(token.label, flow.governanceToken == token.tokenArg) {
                actions.edit { it.copy(governanceToken = token.tokenArg.orEmpty()) }
            }
        }
        OutlinedTextField(
            value = flow.governanceToken,
            onValueChange = { value -> actions.edit { it.copy(governanceToken = value) } },
            label = { Text(stringResource(R.string.ns_dao_token_id)) },
            singleLine = true,
            colors = TextFieldDefaults.customColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        DaoHint(stringResource(R.string.ns_dao_governance_token_hint))
    }
}

@Composable
private fun RulesStep(
    flow: DaoTxFlowState,
    actions: DaoTxFlowActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RuleField(
            R.string.ns_dao_yes_share,
            R.string.ns_dao_yes_share_hint,
            flow.yesSharePercent,
            flow.yesShare == null,
        ) { value -> actions.edit { it.copy(yesSharePercent = value) } }
        RuleField(
            R.string.ns_dao_quorum,
            R.string.ns_dao_quorum_hint,
            flow.quorum,
            flow.quorumValue == null,
        ) { value -> actions.edit { it.copy(quorum = value) } }
        RuleField(
            R.string.ns_dao_proposer_minimum,
            R.string.ns_dao_proposer_minimum_hint,
            flow.proposerMinimum,
            flow.proposerValue == null,
        ) { value -> actions.edit { it.copy(proposerMinimum = value) } }
        RuleField(
            R.string.ns_dao_early_quorum,
            R.string.ns_dao_early_quorum_hint,
            flow.earlyQuorum,
            flow.earlyValue == null,
        ) { value -> actions.edit { it.copy(earlyQuorum = value) } }
    }
}

@Composable
private fun RuleField(
    labelRes: Int,
    hintRes: Int,
    value: String,
    invalid: Boolean,
    onValue: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        label = { Text(stringResource(labelRes)) },
        supportingText = { Text(stringResource(hintRes)) },
        isError = invalid,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        colors = TextFieldDefaults.customColors(),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ChoiceRow(
    title: String,
    selected: Boolean,
    detail: String? = null,
    onClick: () -> Unit,
) {
    NighthawkCard(
        color = MaterialTheme.colorScheme.background,
        border = if (selected) MaterialTheme.colorScheme.primary else WalletTheme.colors.divider,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            Column(modifier = Modifier.weight(1f).padding(vertical = 6.dp)) {
                BodyMedium(text = title)
                detail?.let { DaoHint(it) }
            }
            RadioButton(selected = selected, onClick = onClick)
        }
    }
}

// ── Review ──────────────────────────────────────────────────────────────

@Composable
private fun ColumnScope.ReviewStep(flow: DaoTxFlowState) {
    TitleLarge(
        text = reviewHeadline(flow),
        textAlign = TextAlign.Center,
        modifier = Modifier.align(Alignment.CenterHorizontally),
    )
    Spacer(modifier = Modifier.height(WalletTheme.dimens.spacingDefault))
    reviewLines(flow).forEach { (label, value) -> ReviewLine(label, value) }
    Spacer(modifier = Modifier.height(WalletTheme.dimens.spacingSmall))
    reviewNotes(flow).forEach { note ->
        DaoHint(note)
        Spacer(modifier = Modifier.height(WalletTheme.dimens.spacingSmall))
    }
}

@Composable
private fun ReviewLine(
    label: String,
    value: String,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = WalletTheme.dimens.spacingSmall)) {
        BodyMedium(text = label, color = WalletTheme.colors.secondaryTitleText)
        Spacer(modifier = Modifier.height(WalletTheme.dimens.spacingXtiny))
        BodyMedium(text = value)
    }
}

@Composable
private fun reviewHeadline(flow: DaoTxFlowState): String =
    when (val kind = flow.kind) {
        DaoTxKind.Propose, DaoTxKind.Fund -> "${flow.amount ?: flow.amountInput} ${flow.selectedTokenLabel}"
        is DaoTxKind.Vote -> stringResource(if (kind.yes) R.string.ns_dao_vote_yes else R.string.ns_dao_vote_no)
        DaoTxKind.Exec -> proposalTitle(flow)
        DaoTxKind.Create -> flow.name.trim()
    }

@Composable
private fun proposalTitle(flow: DaoTxFlowState): String =
    flow.proposal?.let { paymentTitle(it, flow.tokenNames) } ?: stringResource(R.string.ns_dao_one_payment)

@Composable
private fun reviewLines(flow: DaoTxFlowState): List<Pair<String, String>> {
    val daoName = flow.dao?.name.orEmpty()
    val fee = stringResource(R.string.ns_dao_network_fee) to stringResource(R.string.ns_dao_network_fee_value)
    val treasuryOf = stringResource(R.string.ns_dao_treasury_of, daoName)
    val phase = flow.phase?.let { stringResource(R.string.ns_dao_voting) to phaseDetail(it) }
    val payTo = flow.payment?.let { stringResource(R.string.ns_dao_pay_to) to it.recipientShort }
    return when (flow.kind) {
        DaoTxKind.Propose -> {
            listOfNotNull(
                stringResource(R.string.ns_dao_dao) to daoName,
                stringResource(R.string.ns_dao_pay_to) to flow.recipient.trim(),
                stringResource(R.string.ns_dao_voting_time) to
                    listOfNotNull(windowsText(flow.durationWindows), closesText(flow.chainTip, flow.durationWindows))
                        .joinToString(" · "),
                flow.dao?.let { stringResource(R.string.ns_dao_passes_when) to it.rulesSummary() },
                fee,
            )
        }

        DaoTxKind.Fund -> {
            listOf(stringResource(R.string.ns_dao_to) to treasuryOf, fee)
        }

        is DaoTxKind.Vote -> {
            listOfNotNull(
                stringResource(R.string.ns_dao_proposal_title) to proposalTitle(flow),
                payTo,
                stringResource(R.string.ns_dao_dao) to daoName,
                phase,
                flow.dao?.let {
                    stringResource(R.string.ns_dao_vote_weight) to
                        stringResource(R.string.ns_dao_vote_weight_value, flow.tokenNames.label(it.govTokenId))
                },
                fee,
            )
        }

        DaoTxKind.Exec -> {
            listOfNotNull(payTo, stringResource(R.string.ns_dao_from) to treasuryOf, phase, fee)
        }

        DaoTxKind.Create -> {
            listOf(
                stringResource(R.string.ns_dao_governance_token) to flow.tokenNames.label(flow.governanceToken),
                stringResource(R.string.ns_dao_yes_share) to "${flow.yesSharePercent.trim()}%",
                stringResource(R.string.ns_dao_quorum) to flow.quorumValue.orEmpty(),
                stringResource(R.string.ns_dao_proposer_minimum) to flow.proposerValue.orEmpty(),
                stringResource(R.string.ns_dao_early_quorum) to flow.earlyValue.orEmpty(),
                fee,
            )
        }
    }
}

@Composable
private fun reviewNotes(flow: DaoTxFlowState): List<String> =
    when (flow.kind) {
        DaoTxKind.Propose -> {
            listOf(stringResource(R.string.ns_dao_propose_note))
        }

        DaoTxKind.Fund -> {
            listOf(stringResource(R.string.ns_dao_fund_note))
        }

        is DaoTxKind.Vote -> {
            listOf(stringResource(R.string.ns_dao_vote_note))
        }

        DaoTxKind.Exec -> {
            listOf(
                stringResource(
                    if (flow.phase is DaoProposalPhase.Voting) {
                        R.string.ns_dao_exec_early_note
                    } else {
                        R.string.ns_dao_exec_note
                    },
                ),
            )
        }

        DaoTxKind.Create -> {
            listOf(stringResource(R.string.ns_dao_create_note))
        }
    }

// ── Copy ────────────────────────────────────────────────────────────────

@Composable
private fun flowTitle(kind: DaoTxKind): String =
    when (kind) {
        DaoTxKind.Propose -> stringResource(R.string.ns_dao_propose_payment)
        DaoTxKind.Fund -> stringResource(R.string.ns_dao_add_funds)
        is DaoTxKind.Vote -> stringResource(if (kind.yes) R.string.ns_dao_vote_yes else R.string.ns_dao_vote_no)
        DaoTxKind.Exec -> stringResource(R.string.ns_dao_pay_out)
        DaoTxKind.Create -> stringResource(R.string.ns_dao_start)
    }

@Composable
private fun flowSubtitle(flow: DaoTxFlowState): String {
    val title = flowTitle(flow.kind)
    val dao = flow.dao?.name
    return if (dao.isNullOrBlank()) title else "$title · $dao"
}

@Composable
private fun stepTitle(flow: DaoTxFlowState): String =
    stringResource(
        when (flow.step) {
            DaoTxStep.Amount -> {
                if (flow.kind == DaoTxKind.Fund) R.string.ns_dao_how_much_add else R.string.ns_dao_how_much_pay
            }

            DaoTxStep.Recipient -> {
                R.string.ns_dao_who_paid
            }

            DaoTxStep.Duration -> {
                R.string.ns_dao_how_long
            }

            DaoTxStep.Details -> {
                R.string.ns_dao_name_and_token
            }

            DaoTxStep.Rules -> {
                R.string.ns_dao_voting_rules
            }

            else -> {
                R.string.ns_dao_review
            }
        },
    )

@Composable
private fun confirmTitle(kind: DaoTxKind): String =
    when (kind) {
        DaoTxKind.Propose -> stringResource(R.string.ns_dao_confirm_propose)
        DaoTxKind.Create -> stringResource(R.string.ns_dao_create_dao)
        else -> flowTitle(kind)
    }

@Composable
private fun sendingTitle(kind: DaoTxKind): String =
    stringResource(
        when (kind) {
            DaoTxKind.Propose -> R.string.ns_dao_sending_propose
            DaoTxKind.Fund -> R.string.ns_dao_sending_fund
            is DaoTxKind.Vote -> R.string.ns_dao_sending_vote
            DaoTxKind.Exec -> R.string.ns_dao_sending_exec
            DaoTxKind.Create -> R.string.ns_dao_sending_create
        },
    )

@Composable
private fun successTitle(kind: DaoTxKind): String =
    stringResource(
        when (kind) {
            DaoTxKind.Propose -> R.string.ns_dao_success_propose
            DaoTxKind.Fund -> R.string.ns_dao_success_fund
            is DaoTxKind.Vote -> R.string.ns_dao_success_vote
            DaoTxKind.Exec -> R.string.ns_dao_success_exec
            DaoTxKind.Create -> R.string.ns_dao_success_create
        },
    )

@Composable
private fun successBody(kind: DaoTxKind): String =
    stringResource(
        when (kind) {
            DaoTxKind.Propose -> R.string.ns_dao_success_propose_body
            DaoTxKind.Fund -> R.string.ns_dao_success_fund_body
            is DaoTxKind.Vote -> R.string.ns_dao_success_vote_body
            DaoTxKind.Exec -> R.string.ns_dao_success_exec_body
            DaoTxKind.Create -> R.string.ns_dao_success_create_body
        },
    )

@Composable
private fun resultLine(flow: DaoTxFlowState): String? {
    val id = flow.resultId?.takeIf { it.isNotBlank() } ?: return null
    return stringResource(
        when (flow.kind) {
            DaoTxKind.Propose -> R.string.ns_dao_result_proposal

            // Creating a DAO returns its name; the mint transaction id is not exposed.
            DaoTxKind.Create -> R.string.ns_dao_result_dao

            else -> R.string.ns_dao_result_tx
        },
        id,
    )
}

/** "Closes in about 23 hours, at block 840" for a proposal sent now, or null without a chain tip. */
@Composable
private fun closesText(
    tip: Long?,
    windows: Long,
): String? {
    val chainTip = tip?.takeIf { it > 0L } ?: return null
    val left = DaoVotingClock.votingTimeIfProposedAfter(chainTip, windows)
    val block = DaoVotingClock.closeHeightIfProposedAfter(chainTip, windows).toString()
    return if (left.days == 0L && left.hours == 0L) {
        stringResource(R.string.ns_dao_closes_soon, block)
    } else {
        stringResource(R.string.ns_dao_closes_in, durationText(left), block)
    }
}

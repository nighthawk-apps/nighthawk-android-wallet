package com.nighthawkapps.lib.android.ui.screen.onboarding.nighthawk.view

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.component.BodyMedium
import com.nighthawkapps.lib.android.ui.design.component.BodySmall
import com.nighthawkapps.lib.android.ui.design.component.Checkbox
import com.nighthawkapps.lib.android.ui.design.component.NighthawkTopBar
import com.nighthawkapps.lib.android.ui.design.component.NighthawkTopBarLeading
import com.nighthawkapps.lib.android.ui.design.component.OutlinedTextField
import com.nighthawkapps.lib.android.ui.design.component.PrimaryButton
import com.nighthawkapps.lib.android.ui.design.component.TertiaryButton
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList

/** [content] scrolls; [footer] stays at the bottom of the screen, above the keyboard. */
@Composable
private fun SeedPage(
    onBack: (() -> Unit)?,
    footer: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .imePadding()
                .padding(horizontal = WalletTheme.dimens.spacingDefault)
                .padding(vertical = dimensionResource(id = R.dimen.screen_standard_margin)),
    ) {
        if (onBack != null) {
            NighthawkTopBar(
                onLeadingClick = onBack,
                leading = NighthawkTopBarLeading.Back,
                title = null,
            )
        }
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            content = content,
        )
        footer()
    }
}

/** Without [onBack] the page belongs to a new wallet and there is nothing to go back to. */
@Composable
internal fun SeedWordsPage(
    seedWords: ImmutableList<String>,
    birthday: Long?,
    onBack: (() -> Unit)?,
    onExport: () -> Unit,
    footer: @Composable ColumnScope.() -> Unit,
) {
    SeedPage(onBack = onBack, footer = footer) {
        BodyMedium(
            text = stringResource(id = R.string.ns_create_wallet_title),
            color = WalletTheme.colors.secondaryTitleText,
        )
        Spacer(modifier = Modifier.height(11.dp))
        BodySmall(text = stringResource(id = R.string.ns_create_wallet_text))
        Spacer(modifier = Modifier.height(25.dp))
        for (i in seedWords.indices step 2) {
            val end = (i + 2).coerceAtMost(seedWords.size)
            SeedItemRow(startingIndex = i, seedItems = seedWords.subList(i, end).toPersistentList())
        }
        Spacer(modifier = Modifier.height(20.dp))
        BodyMedium(text = stringResource(id = R.string.ns_wallet_birthday, "${birthday ?: ""}"))
        Spacer(modifier = Modifier.height(20.dp))
        val exportText = stringResource(id = R.string.ns_export_as_pdf).uppercase()
        val exportModifier =
            Modifier
                .align(Alignment.CenterHorizontally)
                .heightIn(min = dimensionResource(id = R.dimen.button_height))
        if (onBack != null) {
            PrimaryButton(onClick = onExport, text = exportText, modifier = exportModifier)
        } else {
            TertiaryButton(onClick = onExport, text = exportText, modifier = exportModifier)
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
internal fun SeedConfirmationPage(
    seedWords: ImmutableList<String>,
    challengeIndices: List<Int>,
    answers: SnapshotStateMap<Int, String>,
    onContinue: () -> Unit,
    onBack: () -> Unit,
) {
    SeedPage(
        onBack = onBack,
        footer = {
            SeedPageButton(
                text = stringResource(id = R.string.ns_continue),
                enabled = isSeedChallengeSatisfied(seedWords, challengeIndices, answers),
                onClick = onContinue,
            )
        },
    ) {
        SeedWordConfirmationSection(
            seedWords = seedWords,
            challengeIndices = challengeIndices,
            answers = answers,
        )
    }
}

@Composable
internal fun WordsWrittenCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .toggleable(
                    value = checked,
                    role = Role.Checkbox,
                    onValueChange = onCheckedChange,
                ).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            modifier = Modifier.size(24.dp),
            uncheckedColor = MaterialTheme.colorScheme.onSurface,
        )
        BodyMedium(
            text = stringResource(id = R.string.ns_create_wallet_confirm_text),
            modifier = Modifier.padding(start = 11.dp),
        )
    }
}

@Composable
internal fun ColumnScope.SeedPageButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    PrimaryButton(
        onClick = onClick,
        text = text.uppercase(),
        modifier =
            Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 8.dp)
                .sizeIn(
                    minWidth = dimensionResource(id = R.dimen.button_min_width),
                    minHeight = dimensionResource(id = R.dimen.button_height),
                ),
        enabled = enabled,
    )
}

@Composable
private fun SeedWordConfirmationSection(
    seedWords: ImmutableList<String>,
    challengeIndices: List<Int>,
    answers: SnapshotStateMap<Int, String>,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        BodySmall(text = stringResource(id = R.string.ns_seed_confirm_challenge_prompt))
        Spacer(modifier = Modifier.height(8.dp))
        challengeIndices.forEach { wordIndex ->
            val answer = answers[wordIndex].orEmpty()
            val expectedWord = seedWords.getOrNull(wordIndex).orEmpty()
            val showMismatch =
                answer.isNotBlank() &&
                    !answer.trim().equals(expectedWord.trim(), ignoreCase = true)
            OutlinedTextField(
                value = answer,
                onValueChange = { answers[wordIndex] = it },
                label = {
                    Text(text = stringResource(id = R.string.ns_seed_confirm_word_label, wordIndex + 1))
                },
                // Keeps the words out of the keyboard's suggestions and learned words, as in Restore.
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password,
                    ),
                isError = showMismatch,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors =
                    OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        focusedLabelColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedLabelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    ),
            )
            if (showMismatch) {
                BodySmall(
                    text = stringResource(id = R.string.ns_seed_confirm_mismatch, wordIndex + 1),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

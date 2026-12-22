package com.nighthawkapps.lib.android.ui.screen.onboarding.nighthawk.view

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.global.PdfUtil
import com.nighthawkapps.lib.android.sdk.wallet.PersistableDarkfiWallet
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.SecureScreen
import com.nighthawkapps.lib.android.ui.design.component.BodyMedium
import com.nighthawkapps.lib.android.ui.design.component.BodySmall
import com.nighthawkapps.lib.android.ui.design.component.NighthawkTopBar
import com.nighthawkapps.lib.android.ui.design.component.NighthawkTopBarLeading
import com.nighthawkapps.lib.android.ui.design.component.PrimaryButton
import com.nighthawkapps.lib.android.ui.design.component.TertiaryButton
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.fixture.PersistableDarkfiWalletFixture
import com.nighthawkapps.lib.android.ui.pdf.EncryptedPdfDialog
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList

private val previewSeedWords by lazy {
    PersistableDarkfiWalletFixture.validMnemonicWords().toPersistentList()
}

@Preview
@Composable
fun SeedFeedBackPreview() {
    WalletTheme(darkTheme = false) {
        Surface {
            SeedBackupContent(
                seedWords = previewSeedWords,
                birthday = null,
                navigationFromSettings = true,
                onContinue = {},
                onBack = {},
            )
        }
    }
}

@Composable
internal fun SeedBackup(
    persistableWallet: PersistableDarkfiWallet,
    navigationFromSettings: Boolean = false,
    onBackupComplete: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    SeedBackupContent(
        seedWords = persistableWallet.seedPhrase.toPersistentList(),
        birthday = persistableWallet.birthdayHeight,
        navigationFromSettings = navigationFromSettings,
        onContinue = onBackupComplete,
        onBack = onBack,
    )
}

@Composable
fun SeedBackupContent(
    seedWords: ImmutableList<String>,
    birthday: Long?,
    navigationFromSettings: Boolean,
    onContinue: () -> Unit,
    onBack: () -> Unit,
) {
    SecureScreen()
    val showEncryptedPdfDialog = remember { mutableStateOf(false) }
    Box(contentAlignment = Alignment.Center) {
        val scrollState = rememberScrollState()
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = WalletTheme.dimens.spacingDefault)
                    .padding(vertical = dimensionResource(id = R.dimen.screen_standard_margin))
                    .verticalScroll(scrollState),
        ) {
            val checkedState = remember { mutableStateOf(false) }
            val challengeIndices = remember(seedWords) { pickSeedChallengeIndices(seedWords.size) }
            val challengeAnswers = remember(seedWords) { mutableStateMapOf<Int, String>() }
            val challengeSatisfied =
                isSeedChallengeSatisfied(
                    seedWords = seedWords,
                    challengeIndices = challengeIndices,
                    answers = challengeAnswers,
                )

            if (navigationFromSettings) {
                NighthawkTopBar(
                    onLeadingClick = onBack,
                    leading = NighthawkTopBarLeading.Back,
                    title = null,
                )
            } else {
                Spacer(modifier = Modifier.height(44.dp))
            }
            BodyMedium(
                text = stringResource(id = R.string.ns_create_wallet_title),
                color = WalletTheme.colors.secondaryTitleText,
            )
            Spacer(modifier = Modifier.height(11.dp))
            BodySmall(text = stringResource(id = R.string.ns_create_wallet_text))
            Spacer(modifier = Modifier.height(25.dp))
            val seedList = seedWords
            for (i in seedList.indices step 2) {
                val end = (i + 2).coerceAtMost(seedList.size)
                SeedItemRow(startingIndex = i, seedItems = seedList.subList(i, end).toPersistentList())
            }
            Spacer(modifier = Modifier.height(20.dp))
            BodyMedium(
                text =
                    stringResource(
                        id = R.string.ns_wallet_birthday,
                        "${birthday ?: ""}",
                    ),
            )
            Spacer(modifier = Modifier.height(20.dp))
            if (!navigationFromSettings) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = checkedState.value,
                                role = Role.Checkbox,
                                onValueChange = { checkedState.value = it },
                            ).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = checkedState.value,
                        onCheckedChange = null,
                        modifier = Modifier.size(24.dp),
                        colors =
                            CheckboxDefaults.colors(
                                uncheckedColor = MaterialTheme.colorScheme.onSurface,
                            ),
                    )
                    BodyMedium(
                        text = stringResource(id = R.string.ns_create_wallet_confirm_text),
                        modifier = Modifier.padding(start = 11.dp),
                    )
                }
                if (challengeIndices.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    SeedWordConfirmationSection(
                        seedWords = seedWords,
                        challengeIndices = challengeIndices,
                        answers = challengeAnswers,
                    )
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
            if (!navigationFromSettings) {
                PrimaryButton(
                    onClick = onContinue,
                    text = stringResource(id = R.string.ns_continue).uppercase(),
                    modifier =
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .sizeIn(
                                minWidth = dimensionResource(id = R.dimen.button_min_width),
                                minHeight = dimensionResource(id = R.dimen.button_height),
                            ),
                    enabled = checkedState.value && challengeSatisfied,
                )
            }
            val onExportClick = {
                showEncryptedPdfDialog.value = true
            }
            val exportText = stringResource(id = R.string.ns_export_as_pdf).uppercase()
            val exportModifier =
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .heightIn(min = dimensionResource(id = R.dimen.button_height))
            if (navigationFromSettings) {
                PrimaryButton(onClick = onExportClick, text = exportText, modifier = exportModifier)
            } else {
                TertiaryButton(
                    onClick = onExportClick,
                    text = exportText,
                    modifier = exportModifier,
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
        }

        if (showEncryptedPdfDialog.value) {
            val context = LocalContext.current
            Box(modifier = Modifier.background(color = WalletTheme.colors.overlay)) {
                EncryptedPdfDialog(
                    onDismissRequest = {
                        showEncryptedPdfDialog.value = false
                    },
                    onExportPdf = {
                        PdfUtil.exportPasswordProtectedPdf(
                            context = context,
                            password = it,
                            seedWords = seedWords,
                            birthDay = birthday,
                        )
                        showEncryptedPdfDialog.value = false
                    },
                )
            }
        }
    }
}

@Composable
internal fun SeedItemRow(
    startingIndex: Int,
    seedItems: ImmutableList<String>
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        seedItems.forEachIndexed { seedIndex, seedWord ->
            SeedItem(
                modifier = Modifier.weight(1f),
                seedIndex = startingIndex + seedIndex + 1,
                seedWord = seedWord,
            )
        }
        if (seedItems.size == 1) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
    Spacer(modifier = Modifier.height(8.dp))
}

@Composable
internal fun SeedItem(
    modifier: Modifier = Modifier,
    seedIndex: Int,
    seedWord: String
) {
    Row(modifier = modifier, verticalAlignment = Alignment.Top) {
        Text(
            text = "$seedIndex.",
            style = MaterialTheme.typography.bodyMedium,
            color = WalletTheme.colors.secondaryTitleText,
            modifier = Modifier.wrapContentWidth(),
            softWrap = false,
            maxLines = 1,
        )
        Text(
            text = seedWord,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier =
                Modifier
                    .weight(1f)
                    .padding(start = 4.dp),
            softWrap = true,
            overflow = TextOverflow.Visible,
            maxLines = 2,
        )
    }
}

private const val SEED_CHALLENGE_WORD_COUNT = 3

internal fun pickSeedChallengeIndices(
    wordCount: Int,
    count: Int = SEED_CHALLENGE_WORD_COUNT,
): List<Int> {
    if (wordCount <= 0 || count <= 0) return emptyList()
    val targetCount = count.coerceAtMost(wordCount)
    return (0 until wordCount).shuffled().take(targetCount).sorted()
}

internal fun isSeedChallengeSatisfied(
    seedWords: List<String>,
    challengeIndices: List<Int>,
    answers: Map<Int, String>,
): Boolean {
    if (seedWords.isEmpty()) return true
    if (challengeIndices.isEmpty()) return false
    return challengeIndices.all { index ->
        val expected = seedWords.getOrNull(index) ?: return@all false
        answers[index]?.trim().equals(expected.trim(), ignoreCase = true)
    }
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

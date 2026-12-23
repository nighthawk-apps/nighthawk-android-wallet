package com.nighthawkapps.lib.android.ui.screen.onboarding.nighthawk.view

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.global.PdfUtil
import com.nighthawkapps.lib.android.sdk.wallet.PersistableDarkfiWallet
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.SecureScreen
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

/**
 * From Settings: the words. For a new wallet: the words, then a page that asks for three of them
 * while they are hidden. What the user has to do next is always on screen, however small it is.
 */
@Composable
fun SeedBackupContent(
    seedWords: ImmutableList<String>,
    birthday: Long?,
    navigationFromSettings: Boolean,
    onContinue: () -> Unit,
    onBack: () -> Unit,
) {
    SecureScreen()
    var showEncryptedPdfDialog by remember { mutableStateOf(false) }
    var wordsWritten by remember(seedWords) { mutableStateOf(false) }
    var askingForWords by remember(seedWords) { mutableStateOf(false) }
    val challengeIndices = remember(seedWords) { pickSeedChallengeIndices(seedWords.size) }
    val challengeAnswers = remember(seedWords) { mutableStateMapOf<Int, String>() }
    Box(contentAlignment = Alignment.Center) {
        if (askingForWords) {
            BackHandler { askingForWords = false }
            SeedConfirmationPage(
                seedWords = seedWords,
                challengeIndices = challengeIndices,
                answers = challengeAnswers,
                onContinue = onContinue,
                onBack = { askingForWords = false },
            )
        } else {
            SeedWordsPage(
                seedWords = seedWords,
                birthday = birthday,
                onBack = onBack.takeIf { navigationFromSettings },
                onExport = { showEncryptedPdfDialog = true },
            ) {
                if (!navigationFromSettings) {
                    WordsWrittenCheckbox(checked = wordsWritten, onCheckedChange = { wordsWritten = it })
                    SeedPageButton(
                        text = stringResource(id = R.string.ns_continue),
                        enabled = wordsWritten,
                        onClick = { askingForWords = true },
                    )
                }
            }
        }

        if (showEncryptedPdfDialog) {
            val context = LocalContext.current
            Box(modifier = Modifier.background(color = WalletTheme.colors.overlay)) {
                EncryptedPdfDialog(
                    onDismissRequest = { showEncryptedPdfDialog = false },
                    onExportPdf = {
                        PdfUtil.exportPasswordProtectedPdf(
                            context = context,
                            password = it,
                            seedWords = seedWords,
                            birthDay = birthday,
                        )
                        showEncryptedPdfDialog = false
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

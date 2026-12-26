package com.nighthawkapps.lib.android.ui.screen.onboarding.nighthawk.view

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.screen.restore.model.SeedPhraseValidation
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class RestoreTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(validation: SeedPhraseValidation) =
        compose.setContent {
            WalletTheme(darkTheme = true) {
                Restore(validation = validation, onSeedValueChanged = {}, onContinue = { _, _ -> }, onBack = {})
            }
        }

    private fun text(
        id: Int,
        vararg args: Any,
    ) = RuntimeEnvironment.getApplication().getString(id, *args)

    @Test
    fun a_misspelled_word_is_named() {
        show(SeedPhraseValidation.BadWord("zebar"))
        compose.onNodeWithText(text(R.string.ns_restore_unknown_word, "zebar")).assertExists()
    }

    @Test
    fun a_wrong_word_order_is_explained() {
        show(SeedPhraseValidation.FailedChecksum)
        compose.onNodeWithText(text(R.string.ns_restore_bad_checksum)).assertExists()
    }
}

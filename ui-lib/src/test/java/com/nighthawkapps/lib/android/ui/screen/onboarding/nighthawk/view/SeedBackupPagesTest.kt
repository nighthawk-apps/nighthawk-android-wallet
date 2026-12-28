package com.nighthawkapps.lib.android.ui.screen.onboarding.nighthawk.view

import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import kotlinx.collections.immutable.toPersistentList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w320dp-h480dp")
class SeedBackupPagesTest {
    @get:Rule
    val compose = createComposeRule()

    private val words = List(22) { "word${it + 1}" }.toPersistentList()

    private fun text(
        id: Int,
        vararg args: Any
    ) = RuntimeEnvironment.getApplication().getString(id, *args)

    /** On a small screen the next step is visible without scrolling, and the words are hidden during the check. */
    @Test
    fun a_new_wallet_is_confirmed_on_its_own_page_with_the_words_hidden() {
        var done = 0
        compose.setContent {
            WalletTheme(darkTheme = true) {
                SeedBackupContent(
                    seedWords = words,
                    birthday = 5,
                    navigationFromSettings = false,
                    onContinue = { done++ },
                    onBack = {},
                )
            }
        }
        val next = text(R.string.ns_continue).uppercase()
        compose.onNodeWithText(next).assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithText(text(R.string.ns_create_wallet_confirm_text)).assertIsDisplayed().performClick()
        compose.onNodeWithText(next).assertIsEnabled().performClick()

        words.forEach { compose.onAllNodesWithText(it).assertCountEquals(0) }
        compose.onNodeWithText(next).assertIsDisplayed().assertIsNotEnabled()
        words.forEachIndexed { index, word ->
            val field = hasText(text(R.string.ns_seed_confirm_word_label, index + 1)) and hasSetTextAction()
            if (compose.onAllNodes(field).fetchSemanticsNodes().isNotEmpty()) {
                compose.onNode(field).performScrollTo().performTextInput(word)
            }
        }
        assertEquals(0, done)
        compose.onNodeWithText(next).assertIsEnabled().performClick()
        assertEquals(1, done)
    }

    /** The keyboard is told that this is a password, so it neither suggests nor learns the words. */
    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun the_keyboard_does_not_learn_the_words() {
        var asked: EditorInfo? = null
        compose.setContent {
            WalletTheme(darkTheme = true) {
                InterceptPlatformTextInput(
                    interceptor = { request, nextHandler ->
                        asked = EditorInfo().also { request.createInputConnection(it) }
                        nextHandler.startInputMethod(request)
                    },
                ) {
                    SeedConfirmationPage(
                        seedWords = words,
                        challengeIndices = listOf(0),
                        answers = mutableStateMapOf(),
                        onContinue = {},
                        onBack = {},
                    )
                }
            }
        }
        compose.onNode(hasSetTextAction()).performClick()
        compose.waitForIdle()
        val type = checkNotNull(asked) { "no keyboard was asked for" }.inputType
        assertEquals(InputType.TYPE_TEXT_VARIATION_PASSWORD, type and InputType.TYPE_MASK_VARIATION)
        assertEquals(0, type and InputType.TYPE_TEXT_FLAG_AUTO_CORRECT)
    }
}

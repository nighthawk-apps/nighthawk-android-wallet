package com.nighthawkapps.lib.android.ui.screen.home.view

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.WalletRecovery.State
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class WalletRecoveryDialogTest {
    @get:Rule
    val compose = createComposeRule()

    private var state by mutableStateOf(State.Offered)
    private var confirmed = 0

    private fun node(id: Int) = compose.onNodeWithText(RuntimeEnvironment.getApplication().getString(id))

    private fun show(initial: State = State.Offered) {
        state = initial
        compose.setContent {
            WalletTheme(darkTheme = true) {
                WalletRecoveryDialog(state) { confirmed++ }
            }
        }
    }

    @Test
    fun onlyTheSecondQuestionStartsTheRecovery() {
        show()
        node(R.string.wallet_recovery_body).assertExists()
        node(R.string.wallet_recovery_continue).performClick()
        node(R.string.wallet_recovery_confirm_body).assertExists()
        assertEquals(0, confirmed)

        node(R.string.wallet_recovery_confirm).performClick()
        compose.waitForIdle()
        assertEquals(1, confirmed)
    }

    @Test
    fun cancelAndCloseStartNothing() {
        show()
        node(R.string.wallet_recovery_continue).performClick()
        node(R.string.ns_cancel).performClick()
        node(R.string.wallet_recovery_title).assertExists()
        node(R.string.ns_close).performClick()
        node(R.string.wallet_recovery_title).assertDoesNotExist()
        assertEquals(0, confirmed)
    }

    @Test
    fun aHealthyOrRunningWalletShowsNothingAndAFailureIsExplained() {
        show(State.NotNeeded)
        node(R.string.wallet_recovery_title).assertDoesNotExist()
        state = State.Running
        node(R.string.wallet_recovery_title).assertDoesNotExist()
        state = State.Failed
        node(R.string.wallet_recovery_failed).assertExists()
    }
}

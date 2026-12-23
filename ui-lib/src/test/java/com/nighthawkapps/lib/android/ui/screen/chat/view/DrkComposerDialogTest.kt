package com.nighthawkapps.lib.android.ui.screen.chat.view

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class DrkComposerDialogTest {
    @get:Rule
    val compose = createComposeRule()

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun button(id: Int) = compose.onNodeWithText(text(id))

    private fun field(id: Int) = compose.onNode(hasText(text(id)) and hasSetTextAction())

    @Test
    fun a_wrong_amount_sends_nothing() {
        val requests = mutableListOf<String>()
        val payments = mutableListOf<DrkPayment>()
        compose.setContent {
            WalletTheme(darkTheme = true) {
                DrkComposerDialog(
                    receiveAddress = "myAddress",
                    payToAddress = "",
                    onRequest = { requests += it },
                    onSend = { payment, _ -> payments += payment },
                    onDismiss = {},
                )
            }
        }
        field(R.string.ns_request_amount_hint).performTextInput("cake")
        button(R.string.ns_chat_attach_request).assertIsNotEnabled()

        field(R.string.ns_request_amount_hint).performTextReplacement("1.5")
        button(R.string.ns_chat_attach_request).assertIsEnabled().performClick()
        assertEquals(listOf("drk:myAddress?amount=1.5"), requests)

        // Paying also needs an address.
        button(R.string.ns_chat_tip).assertIsNotEnabled()
        field(R.string.ns_chat_drk_address).performTextInput("theirAddress")
        button(R.string.ns_chat_tip).assertIsEnabled().performClick()
        assertEquals(listOf(DrkPayment("theirAddress", "1.5", "Tip")), payments)
    }
}

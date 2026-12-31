package com.nighthawkapps.lib.android.ui.screen.send.nighthawk.view

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w320dp-h480dp")
class SendFormLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    private fun text(
        id: Int,
        vararg args: Any,
    ) = RuntimeEnvironment.getApplication().getString(id, *args)

    @Test
    fun enter_amount_lays_out_without_weight_inside_scroll() {
        compose.setContent {
            WalletTheme(darkTheme = true) {
                EnterAmount(
                    amountText = "1.0",
                    spendableBalanceLabel = "1 DRK",
                    tokenBalances = emptyList(),
                    selectedTokenId = null,
                    isContinueEnabled = true,
                    errorMessage = null,
                    onBack = {},
                    onAmountChanged = {},
                    onTokenSelected = {},
                    onContinue = {},
                    onScanPaymentRequest = {},
                )
            }
        }
        compose.onNodeWithText(text(R.string.ns_continue).uppercase()).assertIsDisplayed()
    }

    @Test
    fun enter_memo_lays_out_without_weight_inside_scroll() {
        compose.setContent {
            WalletTheme(darkTheme = true) {
                EnterMemo(
                    memoText = "",
                    isUnifOmrActive = false,
                    onBack = {},
                    onMemoChanged = {},
                    onContinue = {},
                    onSkip = {},
                )
            }
        }
        compose.onNodeWithText(text(R.string.ns_continue).uppercase()).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.ns_skip).uppercase()).assertIsDisplayed()
    }

    @Test
    fun review_send_lays_out_without_weight_inside_scroll() {
        compose.setContent {
            WalletTheme(darkTheme = true) {
                ReviewSend(
                    amountLabel = "1.0",
                    assetUnit = "DRK",
                    recipient = "recipient",
                    memo = null,
                    feeLabel = "0.001",
                    isEstimatingFee = false,
                    isSendEnabled = true,
                    errorMessage = null,
                    onBack = {},
                    onSend = {},
                )
            }
        }
        compose.onNodeWithText(text(R.string.ns_send_asset, "DRK").uppercase()).assertIsDisplayed()
    }
}

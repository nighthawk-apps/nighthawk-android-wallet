package com.nighthawkapps.lib.android.ui.screen.wallet.view

import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.fixture.WalletSnapshotFixture
import com.nighthawkapps.lib.android.ui.screen.fiatcurrency.model.FiatCurrency
import com.nighthawkapps.lib.android.ui.screen.fiatcurrency.model.FiatCurrencyUiState
import com.nighthawkapps.lib.android.ui.screen.wallet.WalletTag
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class WalletHomeActionsAndTestnetBadgeTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun walletHomeActionsAreOrderedSendReceiveRequest() {
        setWalletHome(showTestnetBadge = false)
        val send = boundsLeft(R.string.ns_wallet_action_send)
        val receive = boundsLeft(R.string.ns_wallet_action_receive)
        val request = boundsLeft(R.string.ns_wallet_action_request)
        assertTrue("Send should sit left of Receive", send < receive)
        assertTrue("Receive should sit left of Request", receive < request)
    }

    @Test
    fun testnetBadgeShowsOnTestnet() {
        setWalletHome(showTestnetBadge = true)
        compose.onNodeWithTag(WalletTag.TESTNET_BADGE).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.ns_wallet_testnet_badge), substring = false).assertIsDisplayed()
    }

    @Test
    fun testnetBadgeHidesOnMainnet() {
        setWalletHome(showTestnetBadge = false)
        compose.onNodeWithTag(WalletTag.TESTNET_BADGE).assertDoesNotExist()
        compose
            .onNodeWithText(text(R.string.ns_wallet_testnet_badge), substring = false)
            .assertDoesNotExist()
    }

    private fun setWalletHome(showTestnetBadge: Boolean) {
        compose.setContent {
            WalletTheme(darkTheme = true) {
                WalletView(
                    walletSnapshot = WalletSnapshotFixture.new(),
                    transactionSnapshot = persistentListOf(),
                    isKeepScreenOnWhileSyncing = false,
                    isFiatCurrencyPreferred = false,
                    fiatCurrencyUiState = FiatCurrencyUiState(FiatCurrency.OFF, null),
                    onAddressQrCodes = {},
                    onTransactionDetail = {},
                    onViewTransactionHistory = {},
                    onLongItemClick = {},
                    onFlipCurrency = {},
                    onScanToSend = {},
                    showTestnetBadge = showTestnetBadge,
                )
            }
        }
    }

    private fun boundsLeft(id: Int) =
        compose
            .onNodeWithText(text(id), substring = false)
            .getUnclippedBoundsInRoot()
            .left
            .value

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)
}

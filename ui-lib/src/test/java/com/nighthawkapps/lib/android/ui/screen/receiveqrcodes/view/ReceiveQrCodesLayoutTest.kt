package com.nighthawkapps.lib.android.ui.screen.receiveqrcodes.view

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.screen.receiveqrcodes.QRAddressPagerItem
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w320dp-h480dp")
class ReceiveQrCodesLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun qr_card_lays_out_without_weight_inside_scroll() {
        compose.setContent {
            WalletTheme(darkTheme = true) {
                QrAddressCardUi(
                    qrAddressPagerItem =
                        QRAddressPagerItem.PRIVATE_ADDRESS(
                            addressType = "Private",
                            address = "preview_default_address",
                            btnText = "Copy",
                            id = R.drawable.ic_icon_biometric,
                            backGroundColor = MaterialTheme.colorScheme.primary,
                        ),
                    onCopyAddress = {},
                )
            }
        }
        compose.onNodeWithText("COPY").assertIsDisplayed()
        compose.onNodeWithText("preview_default_address").assertIsDisplayed()
    }
}

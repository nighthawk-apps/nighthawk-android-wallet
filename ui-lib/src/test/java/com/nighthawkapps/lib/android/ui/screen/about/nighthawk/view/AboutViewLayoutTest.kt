package com.nighthawkapps.lib.android.ui.screen.about.nighthawk.view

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
class AboutViewLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun about_lays_out_without_weight_inside_scroll() {
        compose.setContent {
            WalletTheme(darkTheme = true) {
                AboutView(onBack = {}, onViewSource = {}, onViewLicence = {})
            }
        }
        val licences =
            RuntimeEnvironment.getApplication().getString(R.string.ns_view_licences).uppercase()
        compose.onNodeWithText(licences).assertIsDisplayed()
    }
}

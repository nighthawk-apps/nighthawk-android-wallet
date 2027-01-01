package com.nighthawkapps.lib.android.ui.screen.onboarding.nighthawk.view

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.theme.AppThemeVariant
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Volla Phone Quintus is 1080×2400 at about 388 dpi, with the finding's 1.8 font scale. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w445dp-h990dp")
class GetStartedTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun large_type_keeps_the_landing_copy_and_both_buttons_reachable() {
        showGetStarted()
        val landing = text(R.string.ns_landing_text)
        val create = text(R.string.ns_create_wallet).uppercase()
        val restore = text(R.string.ns_restore_from_backup).uppercase()

        compose.onNodeWithText(landing).assertTextEquals(landing)
        assertFullyShown(text(R.string.ns_get_started))
        assertFullyShown(landing)
        assertFullyShown(text(R.string.ns_landing_footer))
        assertFullyShown(create)
        assertFullyShown(restore)
        assertEquals(TextAlign.Center, textAlign(create))
        assertEquals(TextAlign.Center, textAlign(restore))
    }

    @Test
    fun buttons_stay_inset_in_every_theme() {
        var theme by mutableStateOf(AppThemeVariant.entries.first())
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, FONT_SCALE)) {
                WalletTheme(themeVariant = theme) {
                    GetStarted(onCreateWallet = {}, onRestore = {})
                }
            }
        }
        val create = text(R.string.ns_create_wallet).uppercase()
        val restore = text(R.string.ns_restore_from_backup).uppercase()
        AppThemeVariant.entries.forEach { variant ->
            theme = variant
            compose.waitForIdle()
            assertInset(create, variant)
            assertInset(restore, variant)
        }
    }

    private fun showGetStarted() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, FONT_SCALE)) {
                WalletTheme(themeVariant = AppThemeVariant.CYBERPUNK) {
                    GetStarted(onCreateWallet = {}, onRestore = {})
                }
            }
        }
    }

    private fun assertInset(
        label: String,
        variant: AppThemeVariant,
    ) {
        val node = compose.onNodeWithText(label)
        node.performScrollTo()
        node.assertIsDisplayed()
        val bounds = node.getBoundsInRoot()
        val root = compose.onRoot().getBoundsInRoot()
        assertTrue(
            "$variant $label is not inset: bounds=$bounds root=$root",
            bounds.left >= BUTTON_INSET && bounds.right <= root.right - BUTTON_INSET,
        )
        assertTrue(
            "$variant $label is as wide as the screen: bounds=$bounds root=$root",
            bounds.width < root.width,
        )
    }

    private fun assertFullyShown(label: String) {
        val node = compose.onNodeWithText(label)
        node.performScrollTo()
        node.assertIsDisplayed()
        val shown = node.getBoundsInRoot()
        val full = node.getUnclippedBoundsInRoot()
        assertTrue(
            "$label is clipped: shown=$shown full=$full",
            shown.height.value + 0.5f >= full.height.value && shown.width.value + 0.5f >= full.width.value,
        )
    }

    private fun textAlign(label: String): TextAlign {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(label, useUnmergedTree = true).performSemanticsAction(
            SemanticsActions.GetTextLayoutResult,
        ) { getter ->
            getter(layouts)
        }
        return layouts
            .single()
            .layoutInput
            .style
            .textAlign
    }

    private fun text(
        id: Int,
        vararg args: Any,
    ) = RuntimeEnvironment.getApplication().getString(id, *args)

    private companion object {
        const val FONT_SCALE = 1.8f
        val BUTTON_INSET = 16.dp
    }
}

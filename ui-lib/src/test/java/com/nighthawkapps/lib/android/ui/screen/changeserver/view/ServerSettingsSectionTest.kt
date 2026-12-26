package com.nighthawkapps.lib.android.ui.screen.changeserver.view

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiEndpoint
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.screen.changeserver.model.CUSTOM_DARKFI_ENDPOINT_LABEL
import com.nighthawkapps.lib.android.ui.screen.changeserver.model.DarkfiEndpointPreset
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ServerSettingsSectionTest {
    @get:Rule
    val compose = createComposeRule()

    private val saved = mutableListOf<DarkfiEndpointPreset?>()

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun field(id: Int) = compose.onNode(hasText(text(id)) and hasSetTextAction())

    private fun showSection() =
        compose.setContent {
            WalletTheme(darkTheme = true) {
                ServerSettingsSection(
                    presetOptionList = persistentListOf(preset),
                    selectedPreset = preset,
                    onPresetSelect = { saved += it },
                )
            }
        }

    @Test
    fun nothing_is_saved_until_the_restart_is_confirmed() {
        showSection()
        compose.onNodeWithText(text(R.string.ns_network_server_save)).performClick()
        compose.onNodeWithText(text(R.string.daemon_restart_dialog_title)).assertIsDisplayed()

        compose.onNodeWithText(text(R.string.daemon_restart_dialog_cancel)).performClick()
        compose.onNodeWithText(text(R.string.daemon_restart_dialog_title)).assertDoesNotExist()
        assertEquals(emptyList<DarkfiEndpointPreset?>(), saved)
    }

    @Test
    fun a_wrong_custom_server_is_explained() {
        showSection()
        compose.onNodeWithText(CUSTOM_DARKFI_ENDPOINT_LABEL).performClick()
        field(R.string.ns_host).performTextInput("example.org")
        compose.onNodeWithText(text(R.string.ns_network_server_save)).performClick()

        compose.onNodeWithText(text(R.string.ns_network_server_invalid)).assertExists()
        compose.onNodeWithText(text(R.string.daemon_restart_dialog_title)).assertDoesNotExist()
        assertEquals(emptyList<DarkfiEndpointPreset?>(), saved)
    }

    private companion object {
        val preset =
            DarkfiEndpointPreset(
                label = "Test server",
                endpoint = DarkfiEndpoint(host = "127.0.0.1", port = 9067, isTls = false),
            )
    }
}

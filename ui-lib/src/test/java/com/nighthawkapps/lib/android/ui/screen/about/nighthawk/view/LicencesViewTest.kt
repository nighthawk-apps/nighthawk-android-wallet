package com.nighthawkapps.lib.android.ui.screen.about.nighthawk.view

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.mikepenz.aboutlibraries.Libs
import com.mikepenz.aboutlibraries.util.withJson
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LicencesViewTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun every_library_names_its_licence() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val list = Libs.Builder().withJson(context, R.raw.aboutlibraries).build()
        val libraries = list.libraries
        assertTrue(libraries.isNotEmpty())
        assertEquals(emptyList<String>(), libraries.filter { it.licenses.isEmpty() }.map { it.uniqueId })
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun the_screen_lists_the_libraries() {
        compose.setContent { WalletTheme { LicencesView() } }
        compose.waitUntilAtLeastOneExists(hasText("Apache License 2.0"), timeoutMillis = 10_000)
    }
}

package com.nighthawkapps.lib.android.sdk.chat

import android.app.Application
import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DarkfiChatPreferencesUnifomrV4Test {
    private val app: Application
        get() = RuntimeEnvironment.getApplication() as Application

    private fun sharedPrefs() = app.getSharedPreferences("darkfi_chat_transport", Context.MODE_PRIVATE)

    @Before
    fun clearPrefs() {
        sharedPrefs().edit().clear().commit()
    }

    @Test
    fun unifomrV4_defaultsToFalse() {
        val prefs = DarkfiChatPreferences(app)
        assertFalse(prefs.unifomrV4Enabled)
    }

    @Test
    fun legacyStrictOmrOnly_isDeletedWithoutMigration() {
        sharedPrefs()
            .edit()
            .putBoolean("darkfi_strict_omr_only", true)
            .commit()

        val prefs = DarkfiChatPreferences(app)

        assertFalse(prefs.unifomrV4Enabled)
        assertFalse(sharedPrefs().contains("darkfi_strict_omr_only"))
    }

    @Test
    fun unifomrV4_persistsUnderNewKey() {
        val prefs = DarkfiChatPreferences(app)
        prefs.unifomrV4Enabled = true

        assertTrue(sharedPrefs().getBoolean("darkfi_unifomr_v4", false))
        assertTrue(DarkfiChatPreferences(app).unifomrV4Enabled)
    }
}

package com.nighthawkapps.lib.android.configuration.internal.intent

import android.content.Intent
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.nighthawkapps.lib.android.configuration.model.entry.ConfigKey
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentProviderTest {
    @Test
    @SmallTest
    fun testInsertValue() {
        val key = ConfigKey("test")
        assertFalse(IntentConfigurationProvider.peekConfiguration().hasKey(key))

        // The receiver ignores broadcasts without a debuggable app context; the test APK is debuggable.
        IntentConfigurationReceiver().onReceive(
            InstrumentationRegistry.getInstrumentation().targetContext,
            Intent().apply {
                putExtra(ConfigurationIntent.EXTRA_STRING_KEY, key.key)
                putExtra(ConfigurationIntent.EXTRA_STRING_VALUE, "test")
            }
        )

        assertTrue(IntentConfigurationProvider.peekConfiguration().hasKey(key))
    }
}

package com.nighthawkapps.lib.android.ui.screen.chat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PaymentNoticeRescanTest {
    /** Payment-notice Rescan must leave UnifOMR v4 on when the user had it on. */
    @Test
    fun unifomrV4EnabledAfter_preservesEnabled() {
        assertTrue(PaymentNoticeRescan.unifomrV4EnabledAfter(currentlyEnabled = true))
    }

    /** Payment-notice Rescan must leave UnifOMR v4 off when the user had it off. */
    @Test
    fun unifomrV4EnabledAfter_preservesDisabled() {
        assertFalse(PaymentNoticeRescan.unifomrV4EnabledAfter(currentlyEnabled = false))
    }

    /** Chat payment-notice Rescan must not silently turn UnifOMR v4 off. */
    @Test
    fun androidChat_paymentNoticeRescanDoesNotDisableUnifomrV4() {
        val source =
            listOf(File("src/main"), File("ui-lib/src/main"))
                .first(File::isDirectory)
                .resolve("java/com/nighthawkapps/lib/android/ui/screen/chat/AndroidChat.kt")
                .readText()
        assertFalse(source.contains("setUnifomrV4Enabled(false)"))
        assertTrue(source.contains("PaymentNoticeRescan.unifomrV4EnabledAfter"))
    }
}

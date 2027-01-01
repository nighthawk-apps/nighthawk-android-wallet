package com.nighthawkapps.lib.android.ui.screen.chat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PaymentNoticeRescanTest {
    /**
     * Chat payment-notice Rescan must start a chain rescan and must not turn UnifOMR v4 off.
     * The previous helper only returned its argument and discarded that value at the call site.
     */
    @Test
    fun androidChat_paymentNoticeRescanDoesNotDisableUnifomrV4() {
        val source = readMain("java/com/nighthawkapps/lib/android/ui/screen/chat/AndroidChat.kt")
        val rescanBlock =
            source
                .substringAfter("onRescanForNotice = {")
                .substringBefore("},")
        assertTrue(rescanBlock.contains("walletViewModel.rescanBlockchain()"))
        assertFalse(rescanBlock.contains("setUnifomrV4Enabled"))
        assertFalse(source.contains("setUnifomrV4Enabled(false)"))
    }

    /** Native rescan rebuilds history from the birthday and does not change UnifOMR v4. */
    @Test
    fun nativeRescan_doesNotDisableUnifomrV4() {
        val source =
            readSdk("java/com/nighthawkapps/lib/android/sdk/wallet/NativeDarkfiSynchronizer.kt")
        val rescanBody =
            source
                .substringAfter("override suspend fun rescan()")
                .substringBefore("override suspend fun refreshNow()")
        assertTrue(rescanBody.contains("handle.rescan()"))
        assertFalse(rescanBody.contains("setUnifomrV4Enabled"))
    }

    private fun readMain(relative: String): String =
        listOf(File("src/main"), File("ui-lib/src/main"))
            .first(File::isDirectory)
            .resolve(relative)
            .readText()

    private fun readSdk(relative: String): String =
        listOf(File("../darkfi-android-sdk/src/main"), File("darkfi-android-sdk/src/main"))
            .first(File::isDirectory)
            .resolve(relative)
            .readText()
}

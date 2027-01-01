package com.nighthawkapps.lib.android.ui.screen.chat

import com.nighthawkapps.lib.android.ui.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class NativeUserErrorTest {
    private val hostileNative =
        "UniFFI error: failed to open /data/user/0/com.nighthawkwallet.android/files/wallet.db " +
            "via https://testnet.lightwalletd.com:443 (os error 13)"

    @Test
    fun paymentNoticeFailureMapsToLocalizedSafeCopy() {
        assertEquals(
            R.string.chat_payment_notice_send_failed,
            NativeUserError.paymentNoticeFailed(),
        )
        assertEquals(
            R.string.chat_payment_notice_send_failed,
            NativeUserError.paymentNoticeFailed(),
        )
        val shown = english("chat_payment_notice_send_failed")
        assertEquals(
            "The payment was broadcast, but the payment notice could not be sent.",
            shown,
        )
        assertUserSafe(shown)
        assertFalse(shown.contains(hostileNative))
    }

    @Test
    fun clueKeyShareFailureMapsToLocalizedSafeCopy() {
        assertEquals(
            R.string.chat_share_clue_key_failed,
            NativeUserError.clueKeyShareFailed(),
        )
        assertEquals(
            R.string.chat_share_clue_key_failed,
            NativeUserError.clueKeyShareFailed(),
        )
        val shown = english("chat_share_clue_key_failed")
        assertEquals("Could not share the private pay key.", shown)
        assertUserSafe(shown)
        assertFalse(shown.contains(hostileNative))
    }

    @Test
    fun sendAndChatToastsDoNotShowRawNativeFailureText() {
        val send =
            File(
                mainRoot(),
                "java/com/nighthawkapps/lib/android/ui/screen/send/nighthawk/AndroidSend.kt",
            ).readText()
        val chat =
            File(
                mainRoot(),
                "java/com/nighthawkapps/lib/android/ui/screen/chat/AndroidChat.kt",
            ).readText()
        assertTrue(send.contains("NativeUserError.paymentNoticeFailed()"))
        assertFalse(send.contains("Toast.makeText(activity, result.message"))
        assertTrue(chat.contains("NativeUserError.clueKeyShareFailed()"))
        assertFalse(chat.contains("result.message\n                    }"))
    }

    private fun assertUserSafe(text: String) {
        val lower = text.lowercase()
        assertFalse(text.contains('/'))
        assertFalse(text.contains('\\'))
        assertFalse(lower.contains("uniffi"))
        assertFalse(lower.contains("http"))
        assertFalse(lower.contains("lightwalletd"))
        assertFalse(lower.contains("os error"))
        assertFalse(lower.contains("/data/"))
    }

    private fun english(name: String): String {
        val file = File(mainRoot(), "res/ui/restore/values/strings.xml")
        val nodes =
            DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(file)
                .getElementsByTagName("string")
        for (index in 0 until nodes.length) {
            val node = nodes.item(index)
            if (node.attributes.getNamedItem("name").nodeValue == name) {
                return node.textContent
            }
        }
        error("missing $name")
    }

    private fun mainRoot(): File = listOf(File("src/main"), File("ui-lib/src/main")).first(File::isDirectory)
}

package com.nighthawkapps.lib.android.sdk.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class SplitMessageTargetTest {
    private fun split(arg: String) = DmChannelMatcher.splitMessageTarget(arg, listOf("Friend", "Friend B", ""))

    @Test
    fun a_contact_name_may_have_spaces() {
        assertEquals("Friend B" to "via msg", split("Friend B via msg"))
        assertEquals("Friend B" to "via msg", split("\"Friend B\" via msg"))
        assertEquals("Friend B" to "via msg", split("friend b\nvia msg"))
        assertEquals("Friend B" to "", split("Friend B"))
    }

    @Test
    fun other_targets_are_one_word() {
        assertEquals("Friend" to "Bob hi", split("Friend Bob hi"))
        assertEquals("#dev" to "two  words", split("#dev  two  words"))
        assertEquals("" to "", split("  "))
    }
}

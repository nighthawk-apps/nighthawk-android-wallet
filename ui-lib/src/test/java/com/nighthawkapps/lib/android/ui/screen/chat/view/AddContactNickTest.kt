package com.nighthawkapps.lib.android.ui.screen.chat.view

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AddContactNickTest {
    /** Pasting Alice then Bob must leave the nick as Bob, matching the new card. */
    @Test
    fun replacingSignedCard_updatesAutofilledNick() {
        var nick = ""
        var autofilled: String? = null

        fun paste(cardNick: String) {
            val previousNick = nick
            nick = nickAfterContactCardChange(nick, autofilled, cardNick)
            autofilled =
                autofilledNickAfterContactCardChange(previousNick, autofilled, nick, cardNick)
        }

        paste("Alice")
        assertEquals("Alice", nick)
        paste("Bob")
        assertEquals("Bob", nick)
        assertEquals("Bob", autofilled)
    }

    /** A blank nick still autofills from the first pasted card. */
    @Test
    fun blankNick_autofillsFromParsedCard() {
        assertEquals("Alice", nickAfterContactCardChange("", null, "Alice"))
        assertEquals(
            "Alice",
            autofilledNickAfterContactCardChange("", null, "Alice", "Alice"),
        )
    }

    /** A nick the user typed is kept when a different card is pasted. */
    @Test
    fun userTypedNick_isKeptWhenCardChanges() {
        assertEquals(
            "Alice work",
            nickAfterContactCardChange("Alice work", "Alice", "Bob"),
        )
        assertEquals(
            "Alice",
            autofilledNickAfterContactCardChange("Alice work", "Alice", "Alice work", "Bob"),
        )
    }

    /**
     * A nick typed before paste stays user-owned when it matches the first card,
     * so a later card must not overwrite it.
     *
     * Reproduction: type Alice, paste Alice's card, paste Bob's card. The field
     * must remain Alice. The unfixed helper marked Alice as autofill because it
     * equalled the first card nick, then Bob replaced it.
     */
    @Test
    fun userTypedNickMatchingFirstCard_isKeptWhenSecondCardArrives() {
        var nick = "Alice"
        var autofilled: String? = null

        fun paste(cardNick: String) {
            val previousNick = nick
            nick = nickAfterContactCardChange(nick, autofilled, cardNick)
            autofilled =
                autofilledNickAfterContactCardChange(previousNick, autofilled, nick, cardNick)
        }

        paste("Alice")
        assertEquals("Alice", nick)
        assertNull(autofilled)

        paste("Bob")
        assertEquals("Alice", nick)
        assertNull(autofilled)
    }

    /** Matching the pasted card must not promote a kept typed nick to autofill. */
    @Test
    fun userTypedNickMatchingCard_isNotMarkedAutofill() {
        val nextNick = nickAfterContactCardChange("Alice", null, "Alice")
        assertEquals("Alice", nextNick)
        assertNull(autofilledNickAfterContactCardChange("Alice", null, nextNick, "Alice"))
    }

    /** An unsigned or unparsed paste must not wipe the nick already in the field. */
    @Test
    fun missingCardNick_leavesCurrentNick() {
        assertEquals("Alice", nickAfterContactCardChange("Alice", "Alice", null))
        assertEquals("Alice", nickAfterContactCardChange("Alice", "Alice", "  "))
        assertEquals(
            "Alice",
            autofilledNickAfterContactCardChange("Alice", "Alice", "Alice", null),
        )
    }

    /** Add contact must replace an autofilled nick when the card field changes. */
    @Test
    fun addContactDialog_replacesAutofilledNickOnCardChange() {
        val source =
            listOf(File("src/main"), File("ui-lib/src/main"))
                .first(File::isDirectory)
                .resolve("java/com/nighthawkapps/lib/android/ui/screen/chat/view/ChatE2eCryptoSettings.kt")
                .readText()
        assertTrue(source.contains("nickAfterContactCardChange"))
        assertTrue(source.contains("autofilledNickAfterContactCardChange"))
        assertTrue(source.contains("autofilledNick = null"))
        assertFalse(source.contains("if (nick.isBlank() && !parsedNick.isNullOrBlank())"))
        assertFalse(source.contains("onValueChange = { nick = it }"))
    }
}

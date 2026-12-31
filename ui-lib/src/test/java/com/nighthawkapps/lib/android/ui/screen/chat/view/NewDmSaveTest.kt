package com.nighthawkapps.lib.android.ui.screen.chat.view

import com.nighthawkapps.lib.android.sdk.chat.darkirc.ParsedDmCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NewDmSaveTest {
    private val card =
        ParsedDmCard(
            publicKeyBase58 = "PeerKeyBase58Value",
            nick = "alice",
            nhId = "nhid1example",
            dmEpoch = 3,
            capabilities = listOf("dm"),
            signatureVerified = true,
            pqPublicB64 = "pq-key",
        )

    @Test
    fun a_null_card_yields_no_save_fields() {
        assertNull(newDmSaveFieldsOrNull(null))
    }

    @Test
    fun a_card_without_a_public_key_yields_no_save_fields() {
        assertNull(newDmSaveFieldsOrNull(card.copy(publicKeyBase58 = "")))
        assertNull(newDmSaveFieldsOrNull(card.copy(publicKeyBase58 = "   ")))
    }

    @Test
    fun a_parsed_card_copies_the_save_fields() {
        val fields = checkNotNull(newDmSaveFieldsOrNull(card))
        assertEquals("PeerKeyBase58Value", fields.publicKeyBase58)
        assertEquals("pq-key", fields.pqPublicB64)
        assertEquals("nhid1example", fields.nhId)
        assertEquals(3, fields.dmEpoch)
        assertEquals(listOf("dm"), fields.capabilities)
        assertTrue(fields.signatureVerified)
    }

    @Test
    fun start_stays_disabled_when_the_card_is_missing() {
        assertFalse(
            canStartNewDm(
                busy = false,
                label = "alice",
                card = null,
                cardErrorPresent = false,
            ),
        )
        assertFalse(
            canStartNewDm(
                busy = false,
                label = "alice",
                card = card,
                cardErrorPresent = true,
            ),
        )
        assertFalse(
            canStartNewDm(
                busy = true,
                label = "alice",
                card = card,
                cardErrorPresent = false,
            ),
        )
        assertFalse(
            canStartNewDm(
                busy = false,
                label = "#channel",
                card = card,
                cardErrorPresent = false,
            ),
        )
        assertTrue(
            canStartNewDm(
                busy = false,
                label = "alice",
                card = card,
                cardErrorPresent = false,
            ),
        )
    }

    @Test
    fun the_new_dm_sheet_guards_a_null_card_before_save() {
        val source = readUiSource("screen/chat/view/ChatNewDmSheet.kt")
        assertTrue(source.contains("newDmSaveFieldsOrNull(parsedCard)"))
        assertFalse(source.contains("card.pqPublicB64"))
        assertFalse(source.contains("card!!"))
        assertFalse(source.contains("parsedCard!!"))
    }

    private fun readUiSource(relativeUnderScreen: String): String {
        val roots =
            listOf(
                File("src/main/java/com/nighthawkapps/lib/android/ui"),
                File("ui-lib/src/main/java/com/nighthawkapps/lib/android/ui"),
            )
        val file = roots.map { File(it, relativeUnderScreen) }.first { it.isFile }
        return file.readText()
    }
}

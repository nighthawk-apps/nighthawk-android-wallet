package com.nighthawkapps.lib.android.sdk.chat

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircContactCryptoConfig
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircCryptoBundle
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircCryptoStore
import com.nighthawkapps.lib.android.sdk.chat.dm.DmConversationMeta
import com.nighthawkapps.lib.android.sdk.chat.dm.DmConversationStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DmCaseInsensitiveIdentityTest {
    private val app: Application
        get() = RuntimeEnvironment.getApplication() as Application

    private lateinit var storeFile: File

    @Before
    fun setUp() {
        storeFile = File(app.filesDir, "test_dm_case_${System.nanoTime()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(produceFile = { storeFile })
        DarkfiChatSecureStore.setDataStoreForTesting(dataStore)
        NighthawkContactStore.invalidate()
    }

    @After
    fun tearDown() {
        DarkfiChatSecureStore.setDataStoreForTesting(null)
        NighthawkContactStore.invalidate()
        runCatching { storeFile.delete() }
    }

    @Test
    fun dmConversationStore_matchesAliceAndLowercaseAliceCaseInsensitively() {
        val aliceKey = "AliceDmKey111111111111111111111111111111111"
        val aliceNhid = "nhid1alice00000000000000000000000000000000"

        DmConversationStore.upsert(
            app,
            DmConversationMeta(contactLabel = "Alice", peerPublicKeyBase58 = aliceKey, nhId = aliceNhid),
        )
        DmConversationStore.touchMessage(
            app,
            contactLabel = "alice",
            preview = "Alice: hi",
            atMs = 1_000L,
            incrementUnread = true,
        )

        val afterTouch = DmConversationStore.loadAll(app)
        assertEquals(1, afterTouch.size)
        assertEquals(1, afterTouch.single().unreadCount)
        assertEquals(aliceNhid, afterTouch.single().nhId)

        DmConversationStore.markRead(app, "ALICE")
        assertEquals(0, DmConversationStore.loadAll(app).single().unreadCount)

        DmConversationStore.upsert(
            app,
            DmConversationMeta(contactLabel = "alice", peerPublicKeyBase58 = aliceKey, nhId = aliceNhid),
        )
        assertEquals(1, DmConversationStore.loadAll(app).size)
        assertEquals("alice", DmConversationStore.loadAll(app).single().contactLabel)

        DmConversationStore.remove(app, "Alice")
        assertTrue(DmConversationStore.loadAll(app).isEmpty())
    }

    @Test
    fun legacyCaseVariantsWithDifferentKeysStaySeparatePeople() {
        val keyA = "AliceKeyA111111111111111111111111111111111"
        val keyB = "AliceKeyB222222222222222222222222222222222"
        val upper =
            DmConversationMeta(contactLabel = "Alice", peerPublicKeyBase58 = keyA, nhId = "nhid1a", unreadCount = 3)
        val lower =
            DmConversationMeta(contactLabel = "alice", peerPublicKeyBase58 = keyB, nhId = "nhid1b", unreadCount = 1)
        DmConversationStore.saveAll(app, listOf(upper, lower))

        DmConversationStore.touchMessage(app, "alice", preview = "alice: hi", atMs = 5L, incrementUnread = true)
        assertEquals(upper, row("Alice"))
        assertEquals(lower.copy(lastMessagePreview = "alice: hi", lastMessageAtMs = 5L, unreadCount = 2), row("alice"))

        DmConversationStore.markRead(app, "alice")
        assertEquals(3, row("Alice").unreadCount)
        assertEquals(0, row("alice").unreadCount)

        DmConversationStore.upsert(app, upper.copy(nhId = "nhid1a2"))
        assertEquals("nhid1a2", row("Alice").nhId)
        assertEquals(keyB, row("alice").peerPublicKeyBase58)

        // Neither person is meant by a third spelling, so nothing is touched.
        DmConversationStore.remove(app, "ALICE")
        assertEquals(2, DmConversationStore.loadAll(app).size)
        DmConversationStore.remove(app, "alice")
        assertEquals("Alice", DmConversationStore.loadAll(app).single().contactLabel)
    }

    @Test
    fun aMessageForAContactWithNoRowDoesNotTakeOverACaseVariantWithAnotherKey() {
        val keyA = "AliceKeyA111111111111111111111111111111111"
        val keyB = "1".repeat(31) + "2"
        DmConversationStore.saveAll(
            app,
            listOf(DmConversationMeta(contactLabel = "Alice", peerPublicKeyBase58 = keyA, nhId = "nhid1a")),
        )
        DarkircCryptoStore.save(
            app,
            DarkircCryptoBundle(
                contacts =
                    listOf(
                        DarkircContactCryptoConfig(
                            nick = "alice",
                            dmChachaPublicBase58 = keyB,
                            myDmChachaSecretBase58 = "11111111111111111111111111111111",
                        ),
                    ),
            ),
        )

        DmConversationStore.touchMessage(app, "alice", preview = "alice: hi", atMs = 5L, incrementUnread = true)

        assertEquals("nhid1a", row("Alice").nhId)
        assertEquals(0, row("Alice").unreadCount)
        assertEquals(1, row("alice").unreadCount)
        assertNull(row("alice").nhId)
    }

    @Test
    fun aMessageAfterACaseOnlyRenameMovesTheRowToTheNewLabel() {
        val key = "AliceKeyA111111111111111111111111111111111"
        DmConversationStore.saveAll(
            app,
            listOf(
                DmConversationMeta(contactLabel = "Alice", peerPublicKeyBase58 = key, nhId = "nhid1a", unreadCount = 2),
            ),
        )

        DmConversationStore.touchMessage(app, "alice", preview = "alice: hi", atMs = 5L, incrementUnread = true)

        // The chat list looks rows up by the contact's exact label.
        val moved = DmConversationStore.loadAll(app).single()
        assertEquals("alice", moved.contactLabel)
        assertEquals(3, moved.unreadCount)
        assertEquals("nhid1a", moved.nhId)
    }

    private fun row(label: String) = DmConversationStore.loadAll(app).single { it.contactLabel == label }

    @Test
    fun forgetIdentityOfPreviousKey_clearsAllCaseInsensitiveConversationRowsAndContact() {
        val oldKey = "AliceOldKey1111111111111111111111111111111"
        val newKey = "AliceNewKey2222222222222222222222222222222"
        val oldNhid = "nhid1aliceold00000000000000000000000000000"
        val mySecret = "11111111111111111111111111111111"

        NighthawkContactStore.upsert(
            app,
            NighthawkContact(
                id = "alice",
                nickname = "Alice",
                dmPublicKey = oldKey,
                walletAddress = null,
                nhId = oldNhid,
                dmEpoch = 2,
                capabilities = listOf("dm", "pq"),
            ),
            myDmSecret = mySecret,
        )
        // Seed legacy case-variant duplicates to verify ALL matching rows are cleared.
        DmConversationStore.saveAll(
            app,
            listOf(
                DmConversationMeta(contactLabel = "Alice", peerPublicKeyBase58 = oldKey, nhId = oldNhid),
                DmConversationMeta(contactLabel = "alice", peerPublicKeyBase58 = oldKey, nhId = oldNhid),
                DmConversationMeta(contactLabel = "Bob", peerPublicKeyBase58 = oldKey, nhId = "nhid1bob"),
            ),
        )

        forgetIdentityOfPreviousKey(
            context = app,
            nick = "alice",
            newKey = newKey,
            myDmSecret = mySecret,
        )

        val contact = NighthawkContactStore.findByNick(app, "Alice")!!
        assertEquals(newKey, contact.dmPublicKey)
        assertNull(contact.nhId)
        assertNull(contact.dmEpoch)
        assertTrue(contact.capabilities.isEmpty())

        val convs = DmConversationStore.loadAll(app)
        val aliceRows = convs.filter { it.contactLabel.equals("alice", ignoreCase = true) }
        assertEquals(2, aliceRows.size)
        aliceRows.forEach { row ->
            assertEquals(newKey, row.peerPublicKeyBase58)
            assertNull(row.nhId)
        }
        val bobRow = convs.single { it.contactLabel == "Bob" }
        assertEquals("nhid1bob", bobRow.nhId)
    }
}

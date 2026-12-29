package com.nighthawkapps.lib.android.sdk.util

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.AeadConfig
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatOutgoingQueueStore
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatSecureStore
import com.nighthawkapps.lib.android.sdk.chat.NighthawkContactStore
import com.nighthawkapps.lib.android.sdk.chat.PendingOutgoingChatRecord
import com.nighthawkapps.lib.android.sdk.chat.read
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

/** Contacts, keys and messages that cannot be read must not be gone after the next save. */
@RunWith(RobolectricTestRunner::class)
class UnreadableStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app get() = RuntimeEnvironment.getApplication()
    private val key = stringPreferencesKey("nhid_root_b64")

    @After
    fun tearDown() {
        DarkfiChatSecureStore.setDataStoreForTesting(null)
        NighthawkContactStore.invalidate()
    }

    @Test
    fun anEncryptedStoreThatCannotBeReadIsKeptWhenItStartsOver() =
        runBlocking {
            val file = File(folder.root, "secure.preferences_pb")
            val damaged = byteArrayOf(1, 2, 3, 4)
            file.writeBytes(damaged)

            val store = DarkfiChatSecureStore.createStore(file, aead())
            assertNull(store.data.first()[key])
            store.edit { it[key] = "new" }

            assertEquals("new", store.data.first()[key])
            assertArrayEquals(damaged, File(folder.root, "secure.preferences_pb.unreadable").readBytes())
        }

    /** Unlike the wallet key, chat works on when the copy fails. */
    @Test
    fun aChatStoreStartsOverWhenTheCopyFails() =
        runBlocking {
            val file = File(folder.root, "secure.preferences_pb").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
            assertTrue(File(folder.root, "secure.preferences_pb.unreadable/occupied").mkdirs())

            val store = DarkfiChatSecureStore.createStore(file, aead())
            store.edit { it[key] = "new" }

            assertEquals("new", store.data.first()[key])
        }

    @Test
    fun theFirstCopyStays() {
        val file = File(folder.root, "store")
        file.writeText("everything")
        file.keepUnreadableCopy()
        file.writeText("almost nothing")
        file.keepUnreadableCopy()
        assertEquals("everything", File(folder.root, "store.unreadable").readText())
    }

    @Test
    fun aDamagedContactListIsKeptNextToTheNewOne() {
        DarkfiChatSecureStore.setDataStoreForTesting(
            PreferenceDataStoreFactory.create(produceFile = { File(folder.root, "chat.preferences_pb") }),
        )
        DarkfiChatSecureStore.putString(app, "list", "{broken")
        repeat(2) { assertNull(DarkfiChatSecureStore.read(app, "list") { error("not JSON: $it") }) }
        DarkfiChatSecureStore.putString(app, "list", "[]")
        assertEquals("{broken", DarkfiChatSecureStore.getString(app, "list_unreadable"))
        assertEquals("[]", DarkfiChatSecureStore.read(app, "list") { it })
    }

    @Test
    fun aDamagedQueueIsKeptAndNewMessagesStillWait() {
        val file = File(folder.root, "queue.json")
        file.writeText("{broken")
        val queue = DarkfiChatOutgoingQueueStore(file)
        assertTrue(queue.loadAll().isEmpty())
        queue.enqueue(PendingOutgoingChatRecord(channelNormalized = "bob", textSanitized = "hi", queuedAtEpochMs = 1L))
        assertEquals(listOf("hi"), queue.loadAll().map { it.textSanitized })
        assertEquals("{broken", File(folder.root, "queue.json.unreadable").readText())
    }

    private fun aead(): Aead {
        AeadConfig.register()
        return KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM")).getPrimitive(Aead::class.java)
    }
}

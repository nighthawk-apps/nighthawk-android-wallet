package com.nighthawkapps.lib.android.sdk.chat

import android.app.Application
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.AeadConfig
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatReadMark
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class ChatHistoryStoreTest {
    private val context: Application
        get() = RuntimeEnvironment.getApplication() as Application

    @Before
    fun setUp() {
        AeadConfig.register()
        val aead =
            KeysetHandle
                .generateNew(KeyTemplates.get("AES256_GCM"))
                .getPrimitive(Aead::class.java)
        ChatHistoryStore.aeadOverride = aead
        File(context.filesDir, "chat_history_v1.enc").delete()
        File(context.filesDir, "chat_history_v1.json").delete()
    }

    @After
    fun tearDown() {
        ChatHistoryStore.aeadOverride = null
        File(context.filesDir, "chat_history_v1.enc").delete()
        File(context.filesDir, "chat_history_v1.json").delete()
    }

    /** After a restart the thread must show one bubble per sent DM, not "Sending" plus "Delivered". */
    @Test
    fun realEchoReplacesTheOptimisticLineOnDisk() {
        fun msg(
            id: String,
            text: String = "hello",
            ts: Long = 1_000L,
        ) = ChatChannelMessage(
            eventId = id,
            channel = "alice",
            nick = "me",
            text = text,
            timestampMs = ts,
            isOutgoing = true,
        )

        ChatHistoryStore.append(context, msg("local-1"))
        ChatHistoryStore.append(context, msg("local-2", text = "other"))
        ChatHistoryStore.append(context, msg("nhmsg:0123456789abcdef", ts = 1_500L))

        val thread = ChatHistoryStore.load(context).getValue("alice")
        assertEquals(listOf("local-2", "nhmsg:0123456789abcdef"), thread.map { it.eventId })
    }

    @Test
    fun appendAndLoad_encryptsOnDisk_andNeverWritesPlaintextJson() {
        val secretText = "ultra_secret_dm_payload_987654"
        ChatHistoryStore.append(
            context,
            ChatChannelMessage(
                eventId = "evt-1",
                channel = "alice",
                nick = "bob",
                text = secretText,
                timestampMs = 1_000L,
                isOutgoing = false,
            ),
        )

        val encFile = File(context.filesDir, "chat_history_v1.enc")
        val plainFile = File(context.filesDir, "chat_history_v1.json")
        assertTrue(encFile.exists())
        assertFalse(plainFile.exists())
        val rawCiphertext = encFile.readBytes().decodeToString()
        assertFalse(rawCiphertext.contains(secretText))

        val loaded = ChatHistoryStore.load(context)
        assertEquals(1, loaded["alice"]?.size)
        assertEquals(secretText, loaded["alice"]?.single()?.text)
    }

    @Test
    fun append_whenCiphertextCannotBeDecrypted_leavesOriginalFileUntouched() {
        val goodAead = ChatHistoryStore.aeadOverride!!
        ChatHistoryStore.append(
            context,
            ChatChannelMessage(
                eventId = "evt-orig",
                channel = "alice",
                nick = "bob",
                text = "preserved history line",
                timestampMs = 1_000L,
                isOutgoing = false,
            ),
        )
        val encFile = File(context.filesDir, "chat_history_v1.enc")
        assertTrue(encFile.exists())
        val originalBytes = encFile.readBytes()

        // Failing decrypt while encrypt still succeeds proves append() refuses to overwrite on ReadResult.Unavailable.
        ChatHistoryStore.aeadOverride =
            object : Aead {
                override fun encrypt(
                    plaintext: ByteArray,
                    associatedData: ByteArray?,
                ): ByteArray = goodAead.encrypt(plaintext, associatedData)

                override fun decrypt(
                    ciphertext: ByteArray,
                    associatedData: ByteArray?,
                ): ByteArray = throw java.security.GeneralSecurityException("keystore temporarily unavailable")
            }

        assertTrue(ChatHistoryStore.load(context).isEmpty())
        ChatHistoryStore.append(
            context,
            ChatChannelMessage(
                eventId = "evt-new",
                channel = "alice",
                nick = "me",
                text = "must not wipe old history",
                timestampMs = 2_000L,
                isOutgoing = true,
            ),
        )

        assertTrue(originalBytes.contentEquals(encFile.readBytes()))

        // Once the real AEAD is available again, original history is completely intact.
        ChatHistoryStore.aeadOverride = goodAead
        val restored = ChatHistoryStore.load(context)["alice"].orEmpty()
        assertEquals(listOf("evt-orig"), restored.map { it.eventId })
    }

    @Test
    fun removingAContactForgetsItsMessagesOnly() {
        listOf("Alice", "bob").forEach { name ->
            ChatHistoryStore.append(
                context,
                ChatChannelMessage(eventId = "from-$name", channel = name, nick = name, text = "hi", timestampMs = 1L),
            )
        }
        ChatHistoryStore.removeThread(context, "alice")
        assertEquals(setOf("bob"), ChatHistoryStore.load(context).keys)
    }

    private fun line(
        id: String,
        thread: String,
    ) = ChatChannelMessage(eventId = id, channel = thread, nick = thread, text = "hi", timestampMs = 1L)

    @Test
    fun readMarksSurviveNewMessagesAndGoWithTheirThread() {
        val marks = mapOf("Alice" to ChatReadMark("a1", 1L), "#dev" to ChatReadMark("d1", 1L))
        ChatHistoryStore.append(context, line("a1", "Alice"))
        ChatHistoryStore.saveReadMarks(context) { marks }
        ChatHistoryStore.append(context, line("d1", "#dev"))
        assertEquals(marks, ChatHistoryStore.loadReadMarks(context))
        assertEquals(setOf("Alice", "#dev"), ChatHistoryStore.load(context).keys)

        ChatHistoryStore.removeThread(context, "alice")
        assertEquals(marks - "Alice", ChatHistoryStore.loadReadMarks(context))
    }

    /** Files written before read marks existed. */
    @Test
    fun historyWithoutReadMarksStillLoads() {
        val old =
            """{"lines":[{"eventId":"a1","channel":"alice","nick":"alice","text":"hi","timestampMs":1}]}"""
        File(context.filesDir, "chat_history_v1.enc")
            .writeBytes(ChatHistoryStore.aeadOverride!!.encrypt(old.encodeToByteArray(), null))
        assertEquals(listOf("a1"), ChatHistoryStore.load(context).getValue("alice").map { it.eventId })
        assertTrue(ChatHistoryStore.loadReadMarks(context).isEmpty())
    }
}

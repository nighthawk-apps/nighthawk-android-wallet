package com.nighthawkapps.lib.android.sdk.chat.darkirc

import android.app.Application
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DarkircCryptoManagerTest {
    private val context: Application
        get() = RuntimeEnvironment.getApplication() as Application

    @org.junit.Before
    fun setUp() {
        val testFile = java.io.File(context.filesDir, "test_chat.preferences_pb")
        val realDataStore =
            androidx.datastore.preferences.core.PreferenceDataStoreFactory.create(
                produceFile = { testFile }
            )
        val field =
            com.nighthawkapps.lib.android.sdk.chat.DarkfiChatSecureStore::class.java
                .getDeclaredField("dataStoreInstance")
        field.isAccessible = true
        field.set(null, realDataStore)
    }

    @org.junit.After
    fun tearDown() {
        val field =
            com.nighthawkapps.lib.android.sdk.chat.DarkfiChatSecureStore::class.java
                .getDeclaredField("dataStoreInstance")
        field.isAccessible = true
        field.set(null, null)
    }

    @Test
    fun upsertChannel_roundTripsThroughLoad() {
        val secret = "11111111111111111111111111111111"
        DarkircCryptoManager.saveChannel(
            context,
            DarkircChannelCryptoConfig(channel = "#dev", secretBase58 = secret),
        )
        val channels = DarkircCryptoManager.loadChannels(context)
        assertEquals(1, channels.size)
        assertEquals("#dev", channels[0].channel)
        assertEquals(secret, channels[0].secretBase58)
        DarkircCryptoManager.removeChannel(context, "#dev")
        assertTrue(DarkircCryptoManager.loadChannels(context).isEmpty())
    }

    @Test
    fun mergePreservedPqKey_keepsPqOnlyOnSameKeyWhenIncomingIsNull() {
        // The config validates both keys as 32-byte base58, so the test uses real ones.
        val mySecret = "11111111111111111111111111111111"
        val bobKey = "4wBqpZM9xaSheZzJSMawUKKwhdpChKbZ5eu5ky4Vigw"
        val otherKey = "11111111111111111111111111111112"
        val prev =
            DarkircContactCryptoConfig(
                nick = "Bob",
                myDmChachaSecretBase58 = mySecret,
                dmChachaPublicBase58 = bobKey,
                pqPublicB64 = "verified-pq-b64",
            )
        val sameKeyRaw =
            DarkircContactCryptoConfig(
                nick = "Bob",
                myDmChachaSecretBase58 = mySecret,
                dmChachaPublicBase58 = bobKey,
                pqPublicB64 = null,
            )
        assertEquals(
            "verified-pq-b64",
            DarkircCryptoManager.mergePreservedPqKey(prev, sameKeyRaw).pqPublicB64,
        )

        // Damaged non-null PQ must not be replaced by previous PQ (stays fail-closed).
        val sameKeyBadPq = sameKeyRaw.copy(pqPublicB64 = "broken!")
        assertEquals(
            "broken!",
            DarkircCryptoManager.mergePreservedPqKey(prev, sameKeyBadPq).pqPublicB64,
        )

        // Different DM key must not inherit the old PQ key.
        val rekeyed = sameKeyRaw.copy(dmChachaPublicBase58 = otherKey)
        assertEquals(
            null,
            DarkircCryptoManager.mergePreservedPqKey(prev, rekeyed).pqPublicB64,
        )
    }
}

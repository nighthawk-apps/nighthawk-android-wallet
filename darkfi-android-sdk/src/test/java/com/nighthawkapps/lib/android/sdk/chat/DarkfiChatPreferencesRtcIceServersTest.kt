package com.nighthawkapps.lib.android.sdk.chat

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.AeadConfig
import com.nighthawkapps.lib.android.sdk.util.SecureDataStoreSerializer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DarkfiChatPreferencesRtcIceServersTest {
    private val app: Application
        get() = RuntimeEnvironment.getApplication() as Application

    private lateinit var secureStoreFile: File
    private var secureStore: DataStore<Preferences>? = null

    @Before
    fun setUp() {
        AeadConfig.register()
        val aead =
            KeysetHandle
                .generateNew(KeyTemplates.get("AES256_GCM"))
                .getPrimitive(Aead::class.java)
        secureStoreFile = File(app.filesDir, "datastore/test_rtc_ice_${System.nanoTime()}.preferences_pb")
        secureStoreFile.parentFile?.mkdirs()
        val dataStore =
            DataStoreFactory.create(
                serializer = SecureDataStoreSerializer(aead),
                produceFile = { secureStoreFile },
            )
        secureStore = dataStore
        DarkfiChatSecureStore.setDataStoreForTesting(dataStore)
        plainPrefs().edit().clear().apply()
    }

    @After
    fun tearDown() {
        DarkfiChatSecureStore.setDataStoreForTesting(null)
        plainPrefs().edit().clear().apply()
        runCatching { secureStoreFile.delete() }
    }

    @Test
    fun savingRtcIceServers_persistsInEncryptedSecureStore_andNeverWritesPlaintextSharedPrefs() {
        val turnUri = "turns:user:secret@relay.example:443?transport=tcp"
        val prefs = DarkfiChatPreferences(app)

        prefs.rtcIceServers = listOf(turnUri)

        // Plaintext SharedPreferences must never receive the TURN URI or its credentials.
        assertFalse(plainPrefs().contains(LEGACY_KEY_RTC_ICE_SERVERS))
        assertFalse(plainPrefs().all.values.any { it.toString().contains("secret") })

        // SecureStore persists the URI encrypted on disk (ciphertext must not contain credentials).
        assertEquals(turnUri, DarkfiChatSecureStore.getString(app, DarkfiChatSecureStore.KEY_RTC_ICE_SERVERS))
        assertTrue(secureStoreFile.exists())
        val rawDiskText = secureStoreFile.readBytes().decodeToString()
        assertFalse(rawDiskText.contains("secret"))
        assertFalse(rawDiskText.contains("relay.example"))

        // Fresh preferences instance reads it back from SecureStore.
        assertEquals(listOf(turnUri), DarkfiChatPreferences(app).rtcIceServers)

        // Clearing removes it from SecureStore.
        prefs.rtcIceServers = emptyList()
        assertNull(DarkfiChatSecureStore.getString(app, DarkfiChatSecureStore.KEY_RTC_ICE_SERVERS))
        assertEquals(emptyList<String>(), DarkfiChatPreferences(app).rtcIceServers)
    }

    @Test
    fun firstRead_migratesLegacyPlaintextRtcIceServersToSecureStore_andDeletesPlaintextKey() {
        val primary = "turns:user:secret@relay.example:443?transport=tcp"
        val secondary = "turn:backup:pass@relay2.example:3478?transport=udp"
        plainPrefs()
            .edit()
            .putString(LEGACY_KEY_RTC_ICE_SERVERS, "$primary, $secondary")
            .apply()
        assertTrue(plainPrefs().contains(LEGACY_KEY_RTC_ICE_SERVERS))
        assertNull(DarkfiChatSecureStore.getString(app, DarkfiChatSecureStore.KEY_RTC_ICE_SERVERS))

        val loaded = DarkfiChatPreferences(app).rtcIceServers

        assertEquals(listOf(primary, secondary), loaded)
        assertFalse(plainPrefs().contains(LEGACY_KEY_RTC_ICE_SERVERS))
        assertEquals(
            "$primary\n$secondary",
            DarkfiChatSecureStore.getString(app, DarkfiChatSecureStore.KEY_RTC_ICE_SERVERS),
        )
        // Subsequent read comes from SecureStore even with plaintext key gone.
        assertEquals(listOf(primary, secondary), DarkfiChatPreferences(app).rtcIceServers)
    }

    @Test
    fun startupMigration_movesPlaintextServersWithoutReadingTheSetting() {
        val uri = "turns:user:secret@relay.example:443?transport=tcp"
        plainPrefs().edit().putString(LEGACY_KEY_RTC_ICE_SERVERS, uri).apply()

        DarkfiChatPreferences(app).migratePlaintextRtcIceServers()

        assertFalse(plainPrefs().contains(LEGACY_KEY_RTC_ICE_SERVERS))
        assertEquals(uri, DarkfiChatSecureStore.getString(app, DarkfiChatSecureStore.KEY_RTC_ICE_SERVERS))
    }

    /** The migration is held at its write until the save has had its chance to run in between. */
    @Test
    fun savingDuringTheMigration_neverBringsTheOldServersBack() {
        val old = "turn:old:secret@old.example:3478"
        val new = "turns:new:secret@new.example:443?transport=tcp"
        plainPrefs().edit().putString(LEGACY_KEY_RTC_ICE_SERVERS, old).apply()
        val migrationWriting = CountDownLatch(1)
        val saved = CountDownLatch(1)
        val real = checkNotNull(secureStore)
        DarkfiChatSecureStore.setDataStoreForTesting(
            object : DataStore<Preferences> by real {
                private val first = AtomicBoolean(true)

                override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
                    if (first.getAndSet(false)) {
                        migrationWriting.countDown()
                        saved.await(SAVE_WINDOW_MS, TimeUnit.MILLISECONDS)
                    }
                    return real.updateData(transform)
                }
            },
        )

        val migration = thread { DarkfiChatPreferences(app).migratePlaintextRtcIceServers() }
        assertTrue(migrationWriting.await(10, TimeUnit.SECONDS))
        val save =
            thread {
                DarkfiChatPreferences(app).rtcIceServers = listOf(new)
                saved.countDown()
            }
        migration.join()
        save.join()

        assertEquals(listOf(new), DarkfiChatPreferences(app).rtcIceServers)
        assertFalse(plainPrefs().contains(LEGACY_KEY_RTC_ICE_SERVERS))
    }

    private fun plainPrefs() = app.getSharedPreferences("darkfi_chat_transport", Context.MODE_PRIVATE)

    companion object {
        private const val SAVE_WINDOW_MS = 1_000L
        private const val LEGACY_KEY_RTC_ICE_SERVERS = "darkfi_rtc_ice_servers"
    }
}

package com.nighthawkapps.lib.android.sdk.chat

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nighthawkapps.lib.android.sdk.util.SecureDataStoreSerializer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File

/**
 * AES-backed secure datastore for chat secrets (identity phrase, public id fingerprint, IRC PASS,
 * TURN server URIs).
 */
internal object DarkfiChatSecureStore {
    const val KEY_SECRET_PHRASE: String = "secret_phrase_words"
    const val KEY_PUBLIC_ID: String = "public_id_sha_hex"
    const val KEY_IRC_PASSWORD: String = "darkfi_irc_password"
    const val KEY_RTC_ICE_SERVERS: String = "darkfi_rtc_ice_servers"
    const val KEY_NHID_ROOT_B64: String = "nhid_root_b64"
    const val KEY_NHID_DISPLAY: String = "nhid_display"
    const val KEY_NHID_DM_EPOCH: String = "nhid_dm_epoch"
    const val KEY_NHID_WALLET_BACKED: String = "nhid_wallet_backed"

    private const val PREFS_FILE = "darkfi_chat_secure.preferences_pb"

    @Volatile private var dataStoreInstance: DataStore<Preferences>? = null

    @VisibleForTesting
    internal fun setDataStoreForTesting(store: DataStore<Preferences>?) {
        dataStoreInstance = store
    }

    private fun getDataStore(context: Context): DataStore<Preferences> {
        val app = context.applicationContext
        return dataStoreInstance ?: synchronized(this) {
            dataStoreInstance ?: DataStoreFactory
                .create(
                    serializer = SecureDataStoreSerializer(SecureDataStoreSerializer.createAead(app, "darkfi_chat")),
                    produceFile = { File(app.filesDir, "datastore/$PREFS_FILE") }
                ).also { dataStoreInstance = it }
        }
    }

    suspend fun getStringSuspend(
        context: Context,
        key: String
    ): String? =
        withContext(Dispatchers.IO) {
            getDataStore(context).data.first()[stringPreferencesKey(key)]
        }

    suspend fun putStringSuspend(
        context: Context,
        key: String,
        value: String
    ) {
        withContext(Dispatchers.IO) {
            getDataStore(context).edit { it[stringPreferencesKey(key)] = value }
        }
    }

    suspend fun removeSuspend(
        context: Context,
        vararg keys: String
    ) {
        withContext(Dispatchers.IO) {
            getDataStore(context).edit { prefs ->
                keys.forEach { prefs.remove(stringPreferencesKey(it)) }
            }
        }
    }

    fun getString(
        context: Context,
        key: String
    ): String? = runBlocking(Dispatchers.IO) { getStringSuspend(context, key) }

    fun putString(
        context: Context,
        key: String,
        value: String
    ) {
        runBlocking(Dispatchers.IO) { putStringSuspend(context, key, value) }
    }

    fun remove(
        context: Context,
        vararg keys: String
    ) {
        runBlocking(Dispatchers.IO) { removeSuspend(context, *keys) }
    }

    fun clear(context: Context) {
        runBlocking(Dispatchers.IO) {
            getDataStore(context).edit { it.clear() }
        }
        NighthawkContactStore.invalidate()
    }
}

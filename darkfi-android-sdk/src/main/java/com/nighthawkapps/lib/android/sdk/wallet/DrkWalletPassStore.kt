@file:Suppress("TooGenericExceptionCaught", "MagicNumber")

package com.nighthawkapps.lib.android.sdk.wallet

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nighthawkapps.lib.android.sdk.util.SecureDataStoreSerializer
import com.nighthawkapps.lib.android.sdk.util.startOverKeeping
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import java.security.SecureRandom

/**
 * Independent **`wallet_pass`** for **`Drk::new`** (turso/aegis256 key material).
 * Generated once per install and stored in secure datastore (not derived from the seed).
 */
internal object DrkWalletPassStore {
    private const val PREFS_FILE = "darkfi_wallet_secure.preferences_pb"
    private val KEY_PASS = stringPreferencesKey("drk_wallet_pass")

    /** Held while the pass is read or created, and while [DrkWalletRecovery] replaces the wallet. */
    internal val accessLock = Any()

    @Volatile private var dataStoreInstance: DataStore<Preferences>? = null

    private fun getDataStore(context: Context): DataStore<Preferences> {
        val app = context.applicationContext
        val file = File(app.filesDir, "datastore/$PREFS_FILE")
        return dataStoreInstance ?: synchronized(this) {
            dataStoreInstance ?: DataStoreFactory
                .create(
                    serializer = SecureDataStoreSerializer(SecureDataStoreSerializer.createAead(app, "darkfi_wallet")),
                    corruptionHandler = startOverKeeping(file, copyRequired = true),
                    produceFile = { file },
                ).also { dataStoreInstance = it }
        }
    }

    /**
     * Random pass for `wallet.db`, created once and kept in the encrypted DataStore. The store starts
     * over when it cannot be decrypted, so a missing pass over an existing DB is an error: a new
     * one would overwrite the old pass and open an empty wallet in place of the user's.
     */
    fun getOrCreate(context: Context): String =
        synchronized(accessLock) {
            val existing = read(context)
            if (existing != null) return existing
            check(!DrkWalletPaths.walletDb(context).exists()) { "The key of the wallet database cannot be read" }
            val generated =
                Base64.encodeToString(
                    ByteArray(32).also { SecureRandom().nextBytes(it) },
                    Base64.NO_WRAP,
                )
            runBlocking(Dispatchers.IO) { getDataStore(context).edit { it[KEY_PASS] = generated } }
            generated
        }

    /** True when there is a wallet database but no pass for it. Throws when the store cannot be read. */
    fun isPassLost(context: Context): Boolean =
        synchronized(accessLock) {
            read(context) == null && DrkWalletPaths.walletDb(context).exists()
        }

    /** What was in the store before it had to start over, still encrypted. */
    fun unreadableCopies(context: Context): List<File> =
        File(context.applicationContext.filesDir, "datastore").filesStartingWith("$PREFS_FILE.unreadable")

    private fun read(context: Context): String? =
        runBlocking(Dispatchers.IO) {
            getDataStore(context).data.first()[KEY_PASS]?.takeIf { it.isNotEmpty() }
        }
}

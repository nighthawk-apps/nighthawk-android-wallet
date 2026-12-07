package com.nighthawkapps.lib.android.sdk.chat.darkirc

import android.content.Context
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatConnectionBridge
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatIdentity
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatSecureStore
import com.nighthawkapps.lib.uniffi.blackhawk.registerDmContactEx
import com.nighthawkapps.lib.uniffi.blackhawk.unregisterDmContact
import java.io.File

object DarkircCryptoManager {
    private const val KEY_DM_SHARE_PUBLIC = "dm_share_public_b58"
    private const val KEY_DM_SHARE_SECRET = "dm_share_secret_b58"
    private const val LEGACY_BUNDLE_FILE = "darkirc_crypto_bundle.json"
    private val nativeSyncLock = Any()
    private val registeredNativeNicks = LinkedHashSet<String>()

    fun loadBundle(context: Context): DarkircCryptoBundle = DarkircCryptoStore.load(context.applicationContext)

    fun loadChannels(context: Context): List<DarkircChannelCryptoConfig> = loadBundle(context).channels

    fun loadContacts(context: Context): List<DarkircContactCryptoConfig> = loadBundle(context).contacts

    fun saveChannel(
        context: Context,
        config: DarkircChannelCryptoConfig,
    ) {
        DarkircCryptoStore.upsertChannel(context.applicationContext, config)
    }

    fun saveContact(
        context: Context,
        config: DarkircContactCryptoConfig,
    ) {
        val app = context.applicationContext
        val contacts = loadContacts(app)
        val previous =
            contacts.firstOrNull { it.nick == config.nick }
                ?: contacts.firstOrNull { it.nick.equals(config.nick, ignoreCase = true) }
        // Throws, before touching native state, when the name collides with another person.
        DarkircCryptoStore.upsertContact(app, config)
        if (!registerSingleContactInNative(config)) {
            if (previous != null) {
                DarkircCryptoStore.upsertContact(app, previous)
                registerSingleContactInNative(previous)
            } else {
                DarkircCryptoStore.removeContact(app, config.nick)
            }
            error("DM contact was not registered")
        }
        synchronized(nativeSyncLock) {
            if (previous != null && previous.nick != config.nick) {
                registeredNativeNicks.remove(previous.nick)
            }
            registeredNativeNicks.add(config.nick)
        }
        applyAndRestartEmbeddedDaemon(app)
    }

    fun removeContact(
        context: Context,
        nick: String,
    ) {
        val app = context.applicationContext
        DarkircCryptoStore.removeContact(app, nick)
        synchronized(nativeSyncLock) {
            registeredNativeNicks.removeAll { it.equals(nick, ignoreCase = true) }
        }
        runCatching { unregisterDmContact(nick) }
    }

    /**
     * Scrubs any legacy plaintext `darkirc_crypto_bundle.json` on disk and pushes all
     * encrypted contacts into `darkirc_daemon`'s zeroized in-memory `DM_CONTACTS` map
     * without clearing active Double Ratchet sessions.
     */
    fun syncContactsToNative(context: Context) {
        val app = context.applicationContext
        scrubLegacyBundleFiles(app)
        val contacts = loadContacts(app)
        synchronized(nativeSyncLock) {
            val activeLower = contacts.map { it.nick.lowercase(java.util.Locale.ROOT) }.toSet()
            val stale = registeredNativeNicks.filter { it.lowercase(java.util.Locale.ROOT) !in activeLower }
            stale.forEach { oldNick ->
                runCatching { unregisterDmContact(oldNick) }
                registeredNativeNicks.remove(oldNick)
            }
            var failed = 0
            contacts.forEach { contact ->
                if (registerSingleContactInNative(contact)) {
                    registeredNativeNicks.removeAll {
                        it != contact.nick && it.equals(contact.nick, ignoreCase = true)
                    }
                    registeredNativeNicks.add(contact.nick)
                } else {
                    failed += 1
                }
            }
            if (failed > 0) {
                android.util.Log.e("DarkircCrypto", "DM contact registration failed for $failed contact(s)")
            }
        }
    }

    private fun registerSingleContactInNative(config: DarkircContactCryptoConfig): Boolean {
        val mySecret = if (config.nick.isBlank()) null else DarkircBs58.decode32OrNull(config.myDmChachaSecretBase58)
        val theirPublic = DarkircBs58.decode32OrNull(config.dmChachaPublicBase58)
        if (mySecret == null || theirPublic == null) {
            mySecret?.fill(0)
            return false
        }
        return try {
            registerDmContactEx(
                nick = config.nick,
                mySecret = mySecret.map { it.toUByte() },
                theirPublic = theirPublic.map { it.toUByte() },
                ratchetCapable = config.ratchetCapable,
            )
            true
        } catch (_: Exception) {
            android.util.Log.e("DarkircCrypto", "DM contact registration failed")
            false
        } finally {
            mySecret.fill(0)
        }
    }

    fun scrubLegacyBundleFiles(context: Context) {
        val app = context.applicationContext
        val candidates =
            listOf(
                File(File(File(app.filesDir, "darkirc"), "darkirc_db"), LEGACY_BUNDLE_FILE),
                File(File(app.filesDir, "darkirc"), LEGACY_BUNDLE_FILE),
                File(app.filesDir, LEGACY_BUNDLE_FILE),
            )
        candidates.forEach { file ->
            runCatching {
                if (file.isFile) {
                    val len = file.length().toInt().coerceAtLeast(0)
                    if (len > 0) {
                        file.writeBytes(ByteArray(len))
                    }
                    file.delete()
                }
            }
        }
    }

    fun removeChannel(
        context: Context,
        channel: String,
    ) {
        val app = context.applicationContext
        val current = DarkircCryptoStore.load(app)
        DarkircCryptoStore.save(
            app,
            current.copy(channels = current.channels.filterNot { it.channel == channel }),
        )
    }

    fun generateChannelSecret(context: Context): String? = DarkircCliKeygen.genChannelSecret(context.applicationContext)

    fun generateDmKeypair(context: Context): DarkircCliKeygen.DmKeypair? = DarkircCliKeygen.genChachaKeypair(context.applicationContext)

    /**
     * Keypair whose public half is advertised in Nighthawk contact cards or share lines.
     * Prefers the `nhid_root`-derived DM keypair when nothing (valid) is stored yet, so new
     * cards match the NHID derivation. A stored legacy random keypair is kept as-is.
     */
    fun loadShareKeypair(
        context: Context,
        nhidProvider: com.nighthawkapps.lib.android.sdk.chat.NhidBridge.Provider? = null,
    ): DarkircCliKeygen.DmKeypair? {
        val app = context.applicationContext
        val storedPub = DarkfiChatSecureStore.getString(app, KEY_DM_SHARE_PUBLIC)
        val storedSec = DarkfiChatSecureStore.getString(app, KEY_DM_SHARE_SECRET)
        val storedValid =
            storedPub != null &&
                storedSec != null &&
                DarkircBs58.isValidSecret32(storedPub) &&
                DarkircBs58.isValidSecret32(storedSec)
        val derived = DarkfiChatIdentity(app).derivedDmKeypair(nhidProvider)
        // A legacy random keypair is what existing contacts encrypt to: never replace it.
        // Persist the derived pair only into empty storage, or to repair a secret whose
        // stored public key already is the derived one.
        if (derived != null && (!storedValid || storedPub == derived.myDmChachaPublicBase58)) {
            if (storedPub != derived.myDmChachaPublicBase58 || storedSec != derived.myDmChachaSecretBase58) {
                saveShareKeypair(app, derived)
            }
            return derived
        }
        if (!storedValid) return null
        return DarkircCliKeygen.DmKeypair(
            myDmChachaPublicBase58 = storedPub!!,
            myDmChachaSecretBase58 = storedSec!!,
        )
    }

    fun saveShareKeypair(
        context: Context,
        keypair: DarkircCliKeygen.DmKeypair,
    ) {
        val app = context.applicationContext
        DarkfiChatSecureStore.putString(app, KEY_DM_SHARE_PUBLIC, keypair.myDmChachaPublicBase58)
        DarkfiChatSecureStore.putString(app, KEY_DM_SHARE_SECRET, keypair.myDmChachaSecretBase58)
    }

    fun ensureShareKeypair(
        context: Context,
        nhidProvider: com.nighthawkapps.lib.android.sdk.chat.NhidBridge.Provider? = null,
    ): DarkircCliKeygen.DmKeypair? {
        loadShareKeypair(context, nhidProvider)?.let { return it }
        val app = context.applicationContext
        val identity = DarkfiChatIdentity(app)
        if (!identity.hasIdentity()) {
            identity.ensureLocalUnbackedIdentity()
        }
        identity.derivedDmKeypair(nhidProvider)?.let { derived ->
            saveShareKeypair(app, derived)
            return derived
        }
        val created = generateDmKeypair(app) ?: return null
        saveShareKeypair(app, created)
        return created
    }

    /** UniFFI darkirc is always linked into the app binary. */
    fun hasBundledDarkirc(context: Context): Boolean = true

    /**
     * Persist contacts then reconnect the EventGraph session. Does not bounce
     * the embedded daemon process (no stop_darkirc); the native node picks up
     * contact state on the next session.
     */
    fun applyAndRestartEmbeddedDaemon(context: Context): Boolean {
        DarkfiChatConnectionBridge.requestReconnect()
        return true
    }
}

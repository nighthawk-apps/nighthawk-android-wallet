package com.nighthawkapps.lib.android.sdk.chat.darkirc

import android.content.Context
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatConnectionBridge
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatIdentity
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatSecureStore
import com.nighthawkapps.lib.android.sdk.chat.forgetIdentityOfPreviousKey
import com.nighthawkapps.lib.uniffi.blackhawk.registerDmContact
import com.nighthawkapps.lib.uniffi.blackhawk.unregisterDmContact

object DarkircCryptoManager {
    private const val KEY_DM_SHARE_PUBLIC = "dm_share_public_b58"
    private const val KEY_DM_SHARE_SECRET = "dm_share_secret_b58"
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
        val effective = mergePreservedPqKey(previous, config)
        // Throws, before touching native state, when the name collides with another person.
        DarkircCryptoStore.upsertContact(app, effective)
        if (!registerSingleContactInNative(effective)) {
            if (previous != null) {
                DarkircCryptoStore.upsertContact(app, previous)
                registerSingleContactInNative(previous)
            } else {
                DarkircCryptoStore.removeContact(app, effective.nick)
            }
            error("DM contact was not registered")
        }
        synchronized(nativeSyncLock) {
            if (previous != null && previous.nick != effective.nick) {
                registeredNativeNicks.remove(previous.nick)
            }
            registeredNativeNicks.add(effective.nick)
        }
        forgetIdentityOfPreviousKey(
            context = app,
            nick = effective.nick,
            newKey = effective.dmChachaPublicBase58,
            myDmSecret = effective.myDmChachaSecretBase58,
        )
        applyAndRestartEmbeddedDaemon(app)
    }

    /**
     * M5: Re-saving an existing contact with the same DM key and no incoming PQ key (raw key or
     * unsigned link) must not strip its verified ML-KEM key while keeping its NHID. An explicit
     * non-null PQ key (even empty/damaged) is kept so validation still fails closed, and a changed
     * DM key never inherits the old key's PQ material.
     */
    internal fun mergePreservedPqKey(
        previous: DarkircContactCryptoConfig?,
        incoming: DarkircContactCryptoConfig,
    ): DarkircContactCryptoConfig {
        if (incoming.pqPublicB64 != null) return incoming
        val prev = previous ?: return incoming
        val prevPq = prev.pqPublicB64?.takeIf { it.isNotBlank() } ?: return incoming
        if (prev.dmChachaPublicBase58.trim() != incoming.dmChachaPublicBase58.trim()) {
            return incoming
        }
        return incoming.copy(pqPublicB64 = prevPq)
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
     * Pushes all encrypted contacts into `darkirc_daemon`'s zeroized in-memory
     * `DM_CONTACTS` map without clearing active Double Ratchet sessions.
     */
    fun syncContactsToNative(context: Context) {
        val app = context.applicationContext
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
        // A card that carries a PQ key must register with it: a bad key fails the contact
        // instead of quietly registering it on plain saltbox DMs.
        val pq = resolvePqKey(config.pqPublicB64)
        if (mySecret == null || theirPublic == null || pq is PqKeyResult.Invalid) {
            mySecret?.fill(0)
            return false
        }
        return try {
            registerDmContact(
                nick = config.nick,
                mySecret = mySecret.map { it.toUByte() },
                theirPublic = theirPublic.map { it.toUByte() },
                theirPqPublic = (pq as? PqKeyResult.Valid)?.bytes?.map { it.toUByte() },
            )
            true
        } catch (_: Exception) {
            android.util.Log.e("DarkircCrypto", "DM contact registration failed")
            false
        } finally {
            mySecret.fill(0)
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
     * Keypair whose public half is advertised in Nighthawk contact cards or share lines:
     * the `nhid_root`-derived DM keypair, or the stored pair before the wallet phrase
     * is available.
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
        if (derived != null) {
            if (storedPub != derived.myDmChachaPublicBase58 || storedSec != derived.myDmChachaSecretBase58) {
                saveShareKeypair(app, derived)
            }
            return derived
        }
        if (!storedValid) return null
        return DarkircCliKeygen.DmKeypair(
            myDmChachaPublicBase58 = storedPub,
            myDmChachaSecretBase58 = storedSec,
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

/** Size of the ML-KEM-768 public key a signed card carries (`blackhawk_pq::dm::PUBLIC_KEY_LEN`). */
internal const val ML_KEM_768_PUBLIC_KEY_LEN = 1184

internal sealed interface PqKeyResult {
    /** The contact has no PQ key: plain saltbox DMs. */
    data object Absent : PqKeyResult

    class Valid(
        val bytes: ByteArray,
    ) : PqKeyResult

    /** A PQ key is present but is not base64url or not 1184 bytes. */
    data object Invalid : PqKeyResult
}

/** Decodes a stored base64url ML-KEM-768 key. Present-but-bad is [PqKeyResult.Invalid], never absent. */
internal fun resolvePqKey(b64: String?): PqKeyResult {
    if (b64 == null) return PqKeyResult.Absent
    val bytes =
        runCatching {
            java.util.Base64
                .getUrlDecoder()
                .decode(b64.trim())
        }.getOrNull()
            ?: return PqKeyResult.Invalid
    return if (bytes.size == ML_KEM_768_PUBLIC_KEY_LEN) PqKeyResult.Valid(bytes) else PqKeyResult.Invalid
}

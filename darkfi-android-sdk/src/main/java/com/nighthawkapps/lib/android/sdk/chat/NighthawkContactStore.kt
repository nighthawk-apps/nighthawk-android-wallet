package com.nighthawkapps.lib.android.sdk.chat

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Keystore-backed contact book. AES via [DarkfiChatSecureStore].
 * DM secrets are copied from the existing DM key entry so one record holds
 * nickname, DM key, and wallet address.
 */
object NighthawkContactStore {
    private const val KEY = "nighthawk_contacts_v1"
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Serializable
    private data class File(
        val contacts: List<Record> = emptyList(),
    )

    @Serializable
    private data class Record(
        val id: String,
        val nickname: String,
        val dmPublicKey: String,
        val myDmSecret: String? = null,
        val walletAddress: String? = null,
        val nhId: String? = null,
        val dmEpoch: Int? = null,
        val capabilities: List<String> = emptyList(),
        val signatureVerified: Boolean = false,
    )

    /**
     * Decoded contacts, kept in memory: the receive path resolves every DM event against this
     * list, and a keystore read plus JSON decode per event made history replay slow.
     * Cleared on every write here and by [DarkfiChatSecureStore.clear].
     */
    @Volatile
    private var cached: List<NighthawkContact>? = null

    fun load(context: Context): List<NighthawkContact> =
        cached ?: synchronized(this) {
            cached ?: decode(context).contacts.map { it.toContact() }.also { cached = it }
        }

    internal fun invalidate() {
        cached = null
    }

    fun findByNick(
        context: Context,
        nick: String,
    ): NighthawkContact? {
        val key = nick.trim().lowercase()
        return load(context).firstOrNull { it.nickname.trim().lowercase() == key || it.id == key }
    }

    fun findByNhId(
        context: Context,
        nhId: String,
    ): NighthawkContact? {
        val key = nhId.trim().lowercase()
        if (key.isEmpty()) return null
        return load(context).firstOrNull { it.nhId?.trim()?.lowercase() == key }
    }

    fun upsert(
        context: Context,
        contact: NighthawkContact,
        myDmSecret: String? = null,
    ) {
        val current = decode(context).contacts.toMutableList()
        val id = contact.id.ifBlank { contact.nickname.trim().lowercase() }
        val idx = current.indexOfFirst { it.id == id || it.nickname.equals(contact.nickname, ignoreCase = true) }
        val previous = current.getOrNull(idx)
        // NHID, epoch and capabilities carry over only from a record with the same DM key.
        val identity =
            resolveDmContactIdentity(
                saving = contact,
                existingContact = previous?.toContact(),
                existingMeta = null,
            )
        // The same holds for the wallet address: a payment must not go to the previous person.
        val previousWallet = previous?.takeIf { it.dmPublicKey.trim() == contact.dmPublicKey.trim() }?.walletAddress
        val record =
            Record(
                id = id,
                nickname = contact.nickname.trim(),
                dmPublicKey = contact.dmPublicKey.trim(),
                myDmSecret = myDmSecret ?: previous?.myDmSecret,
                walletAddress = contact.walletAddress?.trim()?.takeIf { it.isNotEmpty() } ?: previousWallet,
                nhId = identity.nhId,
                dmEpoch = identity.dmEpoch,
                capabilities = identity.capabilities,
                signatureVerified = identity.signatureVerified,
            )
        if (idx >= 0) current[idx] = record else current.add(0, record)
        write(context, File(current.take(200)))
    }

    fun remove(
        context: Context,
        nick: String,
    ) {
        val key = nick.trim()
        val next =
            decode(context).contacts.filterNot {
                it.nickname.equals(key, ignoreCase = true) || it.id.equals(key, ignoreCase = true)
            }
        write(context, File(next))
    }

    private fun decode(context: Context): File {
        val saved = DarkfiChatSecureStore.read(context, KEY) { json.decodeFromString<File>(it) }
        return saved ?: File()
    }

    private fun write(
        context: Context,
        file: File,
    ) {
        synchronized(this) {
            DarkfiChatSecureStore.putString(context, KEY, json.encodeToString(file))
            cached = null
        }
    }

    private fun Record.toContact() =
        NighthawkContact(
            id = id,
            nickname = nickname,
            dmPublicKey = dmPublicKey,
            walletAddress = walletAddress,
            nhId = nhId,
            dmEpoch = dmEpoch,
            capabilities = capabilities,
            signatureVerified = signatureVerified,
        )
}

package com.nighthawkapps.lib.android.sdk.chat.dm

import android.content.Context
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatSecureStore
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircCryptoStore
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal object DmConversationStore {
    private const val KEY_CONVERSATIONS_JSON = "darkirc_dm_conversations_json"

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    fun loadAll(context: Context): List<DmConversationMeta> {
        val raw =
            DarkfiChatSecureStore
                .getString(context.applicationContext, KEY_CONVERSATIONS_JSON)
                ?: return emptyList()
        return runCatching { json.decodeFromString<List<DmConversationMeta>>(raw) }
            .getOrDefault(emptyList())
    }

    fun saveAll(
        context: Context,
        list: List<DmConversationMeta>,
    ) {
        DarkfiChatSecureStore
            .putString(context.applicationContext, KEY_CONVERSATIONS_JSON, json.encodeToString(list))
    }

    fun upsert(
        context: Context,
        meta: DmConversationMeta,
    ) {
        val current = loadAll(context)
        val replaced = current.sameConversation(meta.contactLabel, meta.peerKey())
        saveAll(context, current - replaced.toSet() + meta)
    }

    /** The conversation with the contact named [contactLabel], whose DM key is [peerKey] when known. */
    fun find(
        context: Context,
        contactLabel: String,
        peerKey: String?,
    ): DmConversationMeta? = loadAll(context).sameConversation(contactLabel, peerKey).firstOrNull()

    fun remove(
        context: Context,
        contactLabel: String,
    ) {
        val current = loadAll(context)
        saveAll(context, current - current.sameConversation(contactLabel, peerKey = null).toSet())
    }

    /** [contactLabel] is the contact's own label. A row stored under an older case variant takes it over. */
    fun touchMessage(
        context: Context,
        contactLabel: String,
        preview: String,
        atMs: Long,
        incrementUnread: Boolean = false,
    ) {
        val peerKey = contactKey(context, contactLabel)
        val existing = find(context, contactLabel, peerKey)
        val nextUnread =
            if (incrementUnread) {
                (existing?.unreadCount ?: 0) + 1
            } else {
                existing?.unreadCount ?: 0
            }
        upsert(
            context,
            (existing ?: DmConversationMeta(contactLabel = contactLabel, peerPublicKeyBase58 = peerKey)).copy(
                contactLabel = contactLabel,
                lastMessagePreview = preview.take(DmConversationLimits.PREVIEW_MAX_LEN),
                lastMessageAtMs = atMs,
                unreadCount = nextUnread,
            ),
        )
    }

    fun markRead(
        context: Context,
        contactLabel: String,
    ) {
        val current = loadAll(context)
        val matches = current.sameConversation(contactLabel, peerKey = null)
        if (matches.none { it.unreadCount > 0 }) return
        saveAll(context, current.map { if (it in matches) it.copy(unreadCount = 0) else it })
    }

    /**
     * Rows that belong to one contact: the exact [label], plus case variants of the same person.
     *
     * [DarkircCryptoStore] treats a case variant with other keys as a different person, and older
     * installs can hold such a pair. So a variant counts only when its key agrees. A missing key
     * is accepted only with no exact row to prefer and no second person it could be.
     */
    private fun List<DmConversationMeta>.sameConversation(
        label: String,
        peerKey: String?,
    ): List<DmConversationMeta> {
        val (exact, variants) =
            filter { it.contactLabel.equals(label, ignoreCase = true) }.partition { it.contactLabel == label }
        val key = peerKey?.trim()?.takeIf { it.isNotEmpty() } ?: exact.firstNotNullOfOrNull { it.peerKey() }
        return when {
            key != null -> exact + variants.filter { it.peerKey() == key || (exact.isEmpty() && it.peerKey() == null) }
            exact.isNotEmpty() -> exact
            variants.mapNotNull { it.peerKey() }.distinct().size <= 1 -> variants
            else -> emptyList()
        }
    }

    private fun DmConversationMeta.peerKey(): String? = peerPublicKeyBase58?.trim()?.takeIf { it.isNotEmpty() }

    private fun contactKey(
        context: Context,
        contactLabel: String,
    ): String? =
        DarkircCryptoStore
            .load(context)
            .contacts
            .firstOrNull { it.nick == contactLabel }
            ?.dmChachaPublicBase58
}

object DmConversationLimits {
    const val PREVIEW_MAX_LEN = 120
    const val CONTACT_LABEL_MAX_LEN = 32
}

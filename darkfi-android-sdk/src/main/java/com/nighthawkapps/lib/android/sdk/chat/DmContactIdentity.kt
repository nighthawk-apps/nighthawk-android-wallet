package com.nighthawkapps.lib.android.sdk.chat

import android.content.Context
import com.nighthawkapps.lib.android.sdk.chat.dm.DmConversationMeta
import com.nighthawkapps.lib.android.sdk.chat.dm.DmConversationStore

/** NHID, DM epoch and capabilities to store when a DM contact is saved. */
internal data class DmContactIdentity(
    val nhId: String?,
    val dmEpoch: Int?,
    val capabilities: List<String>,
    /** The NHID the conversation header uses for the safety number. */
    val conversationNhId: String?,
)

/**
 * Identity fields carry over only from a stored contact or conversation with the same DM key.
 * A new key saved under an existing nickname, for example from an unsigned link, must not keep
 * the previous NHID, or the old safety number would vouch for a key it never signed. The
 * [saving] record's own NHID, epoch and capabilities come from a signature-verified card or are
 * empty. iOS applies the same rule in `NighthawkContactStore.upsert`.
 */
internal fun resolveDmContactIdentity(
    saving: NighthawkContact,
    existingContact: NighthawkContact?,
    existingMeta: DmConversationMeta?,
): DmContactIdentity {
    val key = saving.dmPublicKey.trim()
    val sameKeyContact = existingContact?.takeIf { it.dmPublicKey.trim() == key }
    val sameKeyMeta = existingMeta?.takeIf { it.peerPublicKeyBase58?.trim() == key }
    val incomingNhId = saving.nhId?.trim()?.takeIf { it.isNotEmpty() }
    val resolvedNhId = incomingNhId ?: sameKeyContact?.nhId
    val resolvedCapabilities =
        if (incomingNhId == null && sameKeyContact != null && sameKeyContact.capabilities.isNotEmpty()) {
            sameKeyContact.capabilities
        } else {
            saving.capabilities.ifEmpty { sameKeyContact?.capabilities.orEmpty() }
        }
    return DmContactIdentity(
        nhId = resolvedNhId,
        dmEpoch = saving.dmEpoch ?: sameKeyContact?.dmEpoch,
        capabilities = resolvedCapabilities,
        conversationNhId = resolvedNhId ?: sameKeyMeta?.nhId,
    )
}

/** This contact moved to [newKey]: the NHID, epoch and capabilities of its old key go. Null if unchanged. */
internal fun NighthawkContact.rekeyedTo(newKey: String): NighthawkContact? {
    val key = newKey.trim()
    if (dmPublicKey.trim() == key) return null
    return copy(dmPublicKey = key, nhId = null, dmEpoch = null, capabilities = emptyList())
}

/** This conversation moved to [newKey]: its safety number no longer comes from the old NHID. Null if unchanged. */
internal fun DmConversationMeta.rekeyedTo(newKey: String): DmConversationMeta? {
    val key = newKey.trim()
    if (peerPublicKeyBase58?.trim() == key) return null
    return copy(peerPublicKeyBase58 = key, nhId = null)
}

/**
 * [nick] now encrypts to [newKey]. Its contact-book record and conversation, when they exist and
 * name another key, drop the NHID that key had, so the safety number shown is never the previous
 * contact's. Every key change goes through `DarkircCryptoManager.saveContact`, which calls this:
 * `addDmContact` (scan, paste, a card in chat) and the add-contact form in chat settings.
 */
internal fun forgetIdentityOfPreviousKey(
    context: Context,
    nick: String,
    newKey: String,
    myDmSecret: String,
) {
    val trimmedNick = nick.trim()
    NighthawkContactStore.findByNick(context, trimmedNick)?.rekeyedTo(newKey)?.let {
        NighthawkContactStore.upsert(context, it, myDmSecret = myDmSecret)
    }
    var changed = false
    val updated =
        DmConversationStore.loadAll(context).map { meta ->
            if (meta.contactLabel.trim().equals(trimmedNick, ignoreCase = true)) {
                meta.rekeyedTo(newKey)?.also { changed = true } ?: meta
            } else {
                meta
            }
        }
    if (changed) {
        DmConversationStore.saveAll(context, updated)
    }
}

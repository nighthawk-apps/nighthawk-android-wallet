package com.nighthawkapps.lib.android.sdk.chat

import android.content.Context
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircContactCryptoConfig
import com.nighthawkapps.lib.android.sdk.chat.dm.DmConversationMeta
import com.nighthawkapps.lib.android.sdk.chat.dm.DmConversationStore

/** NHID, DM epoch and capabilities to store when a DM contact is saved. */
internal data class DmContactIdentity(
    val nhId: String?,
    val dmEpoch: Int?,
    val capabilities: List<String>,
    /** The NHID the conversation header uses for the safety number. */
    val conversationNhId: String?,
    val signatureVerified: Boolean = false,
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
    val keepExistingVerified = incomingNhId == null && sameKeyContact?.signatureVerified == true
    val sanitizedSavingCaps =
        if (saving.signatureVerified) {
            saving.capabilities
        } else {
            saving.capabilities.filterNot {
                it.equals("omr4", ignoreCase = true) || it.equals("pq", ignoreCase = true)
            }
        }
    val resolvedNhId = incomingNhId ?: sameKeyContact?.nhId
    val resolvedVerified = saving.signatureVerified || keepExistingVerified
    val resolvedCapabilities =
        when {
            incomingNhId == null && sameKeyContact != null && sameKeyContact.capabilities.isNotEmpty() -> {
                sameKeyContact.capabilities
            }

            saving.signatureVerified -> {
                saving.capabilities
            }

            else -> {
                sanitizedSavingCaps
            }
        }
    return DmContactIdentity(
        nhId = resolvedNhId,
        dmEpoch = saving.dmEpoch ?: sameKeyContact?.dmEpoch,
        capabilities = resolvedCapabilities,
        conversationNhId = resolvedNhId ?: sameKeyMeta?.nhId,
        signatureVerified = resolvedVerified,
    )
}

/**
 * Throws when [saving] must not take the place of what is stored. A signed card made the contact
 * under this name verified: only a card of the same Nighthawk ID may change its key, never an
 * unsigned link or a card of somebody else who uses the same nickname. [storedKeys] and
 * [storedMeta] are what is saved under that name, [contacts] is the whole contact book.
 */
internal fun requireKeyMayBeSaved(
    saving: NighthawkContact,
    storedKeys: DarkircContactCryptoConfig?,
    storedMeta: DmConversationMeta?,
    contacts: List<NighthawkContact>,
) {
    val key = saving.dmPublicKey.trim()
    if (storedKeys != null && storedKeys.dmChachaPublicBase58.trim() != key) {
        requireSameOwner(saving, storedKeys, storedMeta, contacts)
    }
    contacts.filter { it.nhId != null && saving.nhId != null }.forEach { known ->
        val samePerson = saving.isSamePersonAs(known.nhId)
        val sameKey = known.dmPublicKey.trim() == key
        require(samePerson || !sameKey) { "This key is already saved for another Nighthawk ID" }
        require(!samePerson || sameKey || (saving.dmEpoch ?: 0) > (known.dmEpoch ?: 0)) {
            "This contact card is older than the saved one"
        }
    }
}

/** [saving] brings a new key for the name of [storedKeys]. */
private fun requireSameOwner(
    saving: NighthawkContact,
    storedKeys: DarkircContactCryptoConfig,
    storedMeta: DmConversationMeta?,
    contacts: List<NighthawkContact>,
) {
    val storedKey = storedKeys.dmChachaPublicBase58.trim()
    val sameName = contacts.filter { it.nickname.equals(saving.nickname, ignoreCase = true) }
    val storedNhId =
        sameName.firstOrNull { it.dmPublicKey.trim() == storedKey }?.nhId
            ?: storedMeta?.takeIf { it.peerPublicKeyBase58?.trim() == storedKey }?.nhId
    val verified = storedNhId != null || !storedKeys.pqPublicB64.isNullOrBlank()
    require(!verified || saving.nhId != null) { "Only a signed card can change the key of a verified contact" }
    require(storedNhId == null || saving.isSamePersonAs(storedNhId)) { "This name belongs to another Nighthawk ID" }
}

private fun NighthawkContact.isSamePersonAs(other: String?): Boolean = nhId?.trim().equals(other?.trim(), true)

/** This contact moved to [newKey]: the identity and wallet address of its old key go. Null if unchanged. */
internal fun NighthawkContact.rekeyedTo(newKey: String): NighthawkContact? {
    val key = newKey.trim()
    if (dmPublicKey.trim() == key) return null
    return copy(
        dmPublicKey = key,
        walletAddress = null,
        nhId = null,
        dmEpoch = null,
        capabilities = emptyList(),
        signatureVerified = false,
    )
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

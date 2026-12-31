package com.nighthawkapps.lib.android.ui.screen.chat.view

import com.nighthawkapps.lib.android.sdk.chat.darkirc.ParsedDmCard

/** Fields copied from a parsed DM card when the user starts a new conversation. */
internal data class NewDmSaveFields(
    val publicKeyBase58: String,
    val pqPublicB64: String?,
    val nhId: String?,
    val dmEpoch: Int?,
    val capabilities: List<String>,
    val signatureVerified: Boolean,
)

/**
 * Save fields for a new DM, or null when [card] is missing or has no usable
 * public key. Callers must not dereference a null card on the Start path.
 */
internal fun newDmSaveFieldsOrNull(card: ParsedDmCard?): NewDmSaveFields? {
    val parsed = card ?: return null
    val key = parsed.publicKeyBase58.takeIf { it.isNotBlank() } ?: return null
    return NewDmSaveFields(
        publicKeyBase58 = key,
        pqPublicB64 = parsed.pqPublicB64,
        nhId = parsed.nhId,
        dmEpoch = parsed.dmEpoch,
        capabilities = parsed.capabilities,
        signatureVerified = parsed.signatureVerified,
    )
}

/**
 * Start is enabled only when the sheet is idle, the label is a DM name, the
 * card parsed without error, and [newDmSaveFieldsOrNull] produced a key.
 */
internal fun canStartNewDm(
    busy: Boolean,
    label: String,
    card: ParsedDmCard?,
    cardErrorPresent: Boolean,
): Boolean {
    if (busy || cardErrorPresent) {
        return false
    }
    val trimmed = label.trim()
    if (trimmed.isEmpty() || trimmed.startsWith("#")) {
        return false
    }
    return newDmSaveFieldsOrNull(card) != null
}

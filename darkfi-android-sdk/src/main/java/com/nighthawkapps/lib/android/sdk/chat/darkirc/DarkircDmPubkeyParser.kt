package com.nighthawkapps.lib.android.sdk.chat.darkirc

import com.nighthawkapps.lib.android.sdk.chat.NhidBridge
import java.net.URLEncoder

data class ParsedDmCard(
    val publicKeyBase58: String,
    val nick: String? = null,
    val ratchetCapable: Boolean = false,
    val nhId: String? = null,
    val dmEpoch: Int? = null,
    val capabilities: List<String> = emptyList(),
    val signatureVerified: Boolean = false,
    val sourceKind: String = "",
    /** ML-KEM-768 key from a signed card; present means post-quantum DMs. */
    val pqPublicB64: String? = null,
)

/**
 * Parses DarkIRC DM ChaCha public keys (32-byte bs58) from `nighthawk://card?...` URIs, JSON
 * contact cards, unsigned `nighthawk://contact?...` links (DM key and nick only; `dr=1` and any
 * NHID they claim are ignored), or the canonical share prefix used in public channels.
 */
object DarkircDmPubkeyParser {
    const val SHARE_PREFIX = "!darkfi-dm-pubkey:"
    private const val CONTACT_URI_PREFIX = "nighthawk://contact?"

    fun formatShareLine(publicKeyBase58: String): String = SHARE_PREFIX + publicKeyBase58.trim()

    fun formatContactCard(
        publicKeyBase58: String,
        nick: String? = null,
        ratchetCapable: Boolean = true,
    ): String {
        val params = mutableListOf("k=${URLEncoder.encode(publicKeyBase58.trim(), "UTF-8")}")
        val cleanNick = nick?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanNick != null) {
            params += "name=${URLEncoder.encode(cleanNick, "UTF-8")}"
        }
        if (ratchetCapable) {
            params += "dr=1"
        }
        return "$CONTACT_URI_PREFIX${params.joinToString("&")}"
    }

    /**
     * Parse a pasted `nighthawk://card?...`, JSON card, legacy `nighthawk://contact?...`, share
     * line, or raw 32-byte bs58 DM public key.
     */
    fun parseCard(text: String): ParsedDmCard? {
        val parsed = NhidBridge.parseContactCard(text) ?: return null
        if (parsed.dmPublicKeyBase58.isEmpty() && parsed.nhId == null) {
            return null
        }
        return ParsedDmCard(
            publicKeyBase58 = parsed.dmPublicKeyBase58,
            nick = parsed.nick,
            ratchetCapable = parsed.pqPublicB64 != null,
            pqPublicB64 = parsed.pqPublicB64,
            nhId = parsed.nhId,
            dmEpoch = parsed.dmEpoch,
            capabilities = parsed.capabilities,
            signatureVerified = parsed.signatureVerified,
            sourceKind = parsed.sourceKind,
        )
    }

    /** First valid 32-byte bs58 key in [text], preferring contact card / canonical prefix. */
    fun extractFromText(text: String): String? = parseCard(text)?.publicKeyBase58?.takeIf { it.isNotEmpty() }
}

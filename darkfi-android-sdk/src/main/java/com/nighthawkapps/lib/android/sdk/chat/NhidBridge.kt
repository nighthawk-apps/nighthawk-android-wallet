package com.nighthawkapps.lib.android.sdk.chat

import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircBs58
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircDmPubkeyParser
import com.nighthawkapps.lib.android.sdk.time.nowUnixSeconds
import java.lang.reflect.Method
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Locale

data class NhidDerivedIdentity(
    val nhid: String,
    val ed25519Public: ByteArray,
    val dmSecretB58: String,
    val dmPublicB58: String,
    val personaIndex: Int,
    val dmEpoch: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is NhidDerivedIdentity) return false
        return nhid == other.nhid &&
            ed25519Public.contentEquals(other.ed25519Public) &&
            dmSecretB58 == other.dmSecretB58 &&
            dmPublicB58 == other.dmPublicB58 &&
            personaIndex == other.personaIndex &&
            dmEpoch == other.dmEpoch
    }

    override fun hashCode(): Int {
        var result = nhid.hashCode()
        result = 31 * result + ed25519Public.contentHashCode()
        result = 31 * result + dmSecretB58.hashCode()
        result = 31 * result + dmPublicB58.hashCode()
        result = 31 * result + personaIndex
        result = 31 * result + dmEpoch
        return result
    }
}

data class NhidParsedCard(
    val sourceKind: String,
    val nhId: String?,
    val dmPublicKeyBase58: String,
    val dmEpoch: Int?,
    val nick: String?,
    val capabilities: List<String>,
    val walletAddress: String?,
    val timestampUnix: Long?,
    val signatureVerified: Boolean,
    /** ML-KEM-768 key (base64url) from a signed card: post-quantum DMs. Null for unsigned imports. */
    val pqPublicB64: String? = null,
)

/**
 * An unsigned parse keeps only its DM key, nickname, wallet address and timestamp: no NHID, DM
 * epoch, ML-KEM key, or capability beyond plain DMs, whatever the input claimed. Blackhawk's
 * legacy `nighthawk://contact?` parser still reports `dr=1` as a capability; iOS drops it the
 * same way.
 */
internal fun NhidParsedCard.withoutUnverifiedClaims(): NhidParsedCard =
    if (signatureVerified) {
        this
    } else {
        copy(
            nhId = null,
            dmEpoch = null,
            pqPublicB64 = null,
            capabilities = if (dmPublicKeyBase58.isNotBlank()) listOf("dm") else emptyList(),
        )
    }

/**
 * Bridge for Scheme B Nighthawk Identity (`nhid_root`) operations.
 *
 * Uses reflection against `com.nighthawkapps.lib.uniffi.blackhawk.BlackhawkKt` so the app compiles
 * before UniFFI bindings are regenerated and automatically delegates to native Rust FFI once
 * `libblackhawk.so` and `blackhawk.kt` are updated.
 *
 * Signed `nighthawk://card?...` and JSON cards are verified only by blackhawk (Ed25519 over the
 * card including its ML-KEM-768 key); a card blackhawk rejects is rejected here too, failing
 * closed on tampered signatures.
 */
object NhidBridge {
    val DEFAULT_CAPABILITIES: List<String> = listOf("dm", "dr", "pq", "rtc-audio", "rtc-video")

    private const val BLACKHAWK_KT_CLASS = "com.nighthawkapps.lib.uniffi.blackhawk.BlackhawkKt"

    private const val SAFETY_NUMBER_GROUPS = 10
    private const val SAFETY_NUMBER_GROUP_BYTES = 3
    private const val SAFETY_NUMBER_MOD = 100_000
    private const val BYTE_MASK = 0xff
    private const val SHIFT_16 = 16
    private const val SHIFT_8 = 8

    private val CARD_URI_REGEX =
        Regex("nighthawk://card\\?[^\\s]+", RegexOption.IGNORE_CASE)

    private val LEGACY_CONTACT_URI_REGEX =
        Regex("nighthawk://contact\\?[^\\s]+", RegexOption.IGNORE_CASE)

    private val SHARE_PREFIX_REGEX =
        Regex(
            Regex.escape(DarkircDmPubkeyParser.SHARE_PREFIX) +
                "([123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz]+)",
        )

    private val BS58_TOKEN =
        Regex("[123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz]{32,44}")

    interface Provider {
        fun nhidRootFromWalletMnemonic(words: List<String>): ByteArray?

        fun deriveNhIdentity(
            nhidRoot: ByteArray,
            personaIndex: Int,
            dmEpoch: Int,
        ): NhidDerivedIdentity?

        fun formatContactCard(
            nhidRoot: ByteArray,
            nick: String?,
            capabilities: List<String>,
            personaIndex: Int,
            dmEpoch: Int,
            timestampUnix: Long = nowUnixSeconds(),
        ): String?

        fun parseContactCard(raw: String): NhidParsedCard?

        fun safetyNumberForNhids(
            localNhid: String,
            peerNhid: String,
        ): String?
    }

    private val defaultProvider: Provider = ReflectionProvider()

    /**
     * Derives `nhid_root` from the wallet recovery phrase using native Rust FFI.
     * Returns `null` when FFI bindings are not yet regenerated (never fakes `nhid_root`).
     */
    fun deriveRootFromWalletMnemonic(
        words: List<String>,
        provider: Provider = defaultProvider,
    ): ByteArray? {
        val normalized = words.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }
        if (normalized.isEmpty()) return null
        return provider.nhidRootFromWalletMnemonic(normalized)?.takeIf { it.isNotEmpty() }
    }

    fun deriveIdentity(
        nhidRoot: ByteArray,
        personaIndex: Int = 0,
        dmEpoch: Int = 0,
        provider: Provider = defaultProvider,
    ): NhidDerivedIdentity? {
        if (nhidRoot.isEmpty()) return null
        return provider.deriveNhIdentity(nhidRoot, personaIndex, dmEpoch)
    }

    fun formatContactCard(
        nhidRoot: ByteArray? = null,
        dmPublicKeyBase58: String? = null,
        nick: String? = null,
        capabilities: List<String> = DEFAULT_CAPABILITIES,
        personaIndex: Int = 0,
        dmEpoch: Int = 0,
        timestampUnix: Long = nowUnixSeconds(),
        provider: Provider = defaultProvider,
    ): String {
        val cleanCaps =
            capabilities
                .map { it.trim().lowercase(Locale.ROOT) }
                .filter { it.isNotEmpty() }
                .distinct()
                .ifEmpty { DEFAULT_CAPABILITIES }
        if (nhidRoot != null && nhidRoot.isNotEmpty()) {
            provider
                .formatContactCard(nhidRoot, nick, cleanCaps, personaIndex, dmEpoch, timestampUnix)
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
        }
        // Without an NHID root there is nothing to sign: share the legacy unsigned contact URI,
        // which blackhawk parses as a plain (stock DarkIRC style) contact.
        val dm = dmPublicKeyBase58?.trim().orEmpty()
        return DarkircDmPubkeyParser.formatContactCard(
            dm,
            nick = nick?.trim()?.takeIf { it.isNotEmpty() },
            ratchetCapable = false,
        )
    }

    /** The first `nighthawk://card?` URI in [text], as posted, for the new-DM sheet to verify again. */
    fun extractCardUri(text: String): String? = CARD_URI_REGEX.find(text)?.value?.let(::stripTrailingPunctuation)

    /**
     * Explains why a pasted contact card was rejected (e.g., invalid Ed25519 signature or missing DM key),
     * or returns `null` when [raw] parses into a valid DM contact card.
     */
    fun diagnoseCardError(
        raw: String,
        provider: Provider = defaultProvider,
    ): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val parsed = parseContactCard(trimmed, provider)
        if (parsed != null) {
            return if (parsed.dmPublicKeyBase58.isBlank()) {
                "Contact card is missing a DM public key."
            } else {
                null
            }
        }
        if (CARD_URI_REGEX.containsMatchIn(trimmed) || trimmed.lowercase(Locale.ROOT).startsWith("nighthawk://card")) {
            val rawUri = CARD_URI_REGEX.find(trimmed)?.value?.let(::stripTrailingPunctuation)
            if (rawUri != null && hasSignatureQueryParam(rawUri)) {
                return "Contact card signature verification failed. Ask your contact for a fresh card."
            }
            return "Invalid Nighthawk contact card URI."
        }
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            if (trimmed.contains("\"sig\"")) {
                return "Contact card JSON signature verification failed."
            }
            return "Invalid Nighthawk contact card JSON."
        }
        return "Paste a valid Nighthawk contact card (nighthawk://card?...) or 32-byte base58 DM public key."
    }

    fun parseContactCard(
        raw: String,
        provider: Provider = defaultProvider,
    ): NhidParsedCard? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        // Signed cards (`nighthawk://card?...` and JSON) are verified only by blackhawk, which
        // also checks the ML-KEM key they sign. Its verdict is final: no Kotlin fallback.
        runCatching { provider.parseContactCard(trimmed) }.getOrNull()?.let { return it.withoutUnverifiedClaims() }
        if (CARD_URI_REGEX.containsMatchIn(trimmed) || trimmed.lowercase(Locale.ROOT).startsWith("nighthawk://card")) {
            return null
        }
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            return null
        }

        LEGACY_CONTACT_URI_REGEX.find(trimmed)?.value?.let { rawUri ->
            parseLegacyContactUri(stripTrailingPunctuation(rawUri))?.let { return it }
        }

        SHARE_PREFIX_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { candidate ->
            if (DarkircBs58.isValidSecret32(candidate)) {
                return NhidParsedCard(
                    sourceKind = "share_line",
                    nhId = null,
                    dmPublicKeyBase58 = candidate,
                    dmEpoch = null,
                    nick = null,
                    capabilities = listOf("dm"),
                    walletAddress = null,
                    timestampUnix = null,
                    signatureVerified = false,
                )
            }
        }

        ChatInvoices.find(trimmed)?.let { invoice ->
            return NhidParsedCard(
                sourceKind = "wallet_invoice",
                nhId = null,
                dmPublicKeyBase58 = "",
                dmEpoch = null,
                nick = null,
                capabilities = emptyList(),
                walletAddress = invoice.address,
                timestampUnix = null,
                signatureVerified = false,
            )
        }

        for (match in BS58_TOKEN.findAll(trimmed)) {
            val candidate = match.value
            if (DarkircBs58.isValidSecret32(candidate)) {
                return NhidParsedCard(
                    sourceKind = "raw_dm_key",
                    nhId = null,
                    dmPublicKeyBase58 = candidate,
                    dmEpoch = null,
                    nick = null,
                    capabilities = listOf("dm"),
                    walletAddress = null,
                    timestampUnix = null,
                    signatureVerified = false,
                )
            }
        }

        return null
    }

    fun safetyNumberForNhids(
        localNhid: String,
        peerNhid: String,
        provider: Provider = defaultProvider,
    ): String {
        val cleanLocal = localNhid.trim()
        val cleanPeer = peerNhid.trim()
        provider
            .safetyNumberForNhids(cleanLocal, cleanPeer)
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }

        val pair = listOf(cleanLocal, cleanPeer).sorted()
        val material = "nighthawk-nhid-safety-v1|${pair[0]}|${pair[1]}"
        val digest = MessageDigest.getInstance("SHA-256").digest(material.toByteArray(Charsets.UTF_8))
        return (0 until SAFETY_NUMBER_GROUPS).joinToString(" ") { idx ->
            val offset = idx * SAFETY_NUMBER_GROUP_BYTES
            val chunk =
                ((digest[offset].toInt() and BYTE_MASK) shl SHIFT_16) or
                    ((digest[offset + 1].toInt() and BYTE_MASK) shl SHIFT_8) or
                    (digest[offset + 2].toInt() and BYTE_MASK)
            "%05d".format(Locale.US, chunk % SAFETY_NUMBER_MOD)
        }
    }

    private fun hasSignatureQueryParam(rawUri: String): Boolean {
        val query = extractQuery(rawUri) ?: return false
        return query.split('&').any { pair ->
            val idx = pair.indexOf('=')
            idx > 0 && urlDecode(pair.substring(0, idx)).equals("sig", ignoreCase = true)
        }
    }

    /**
     * An unsigned `nighthawk://contact?` link: a DM key and a suggested nick, nothing else. Its
     * `id`/`nhid`, epoch and capability claims are ignored, since anyone can write them; an NHID
     * on a contact must come from a card blackhawk verified, or a forged link could borrow
     * someone else's safety number.
     */
    private fun parseLegacyContactUri(rawUri: String): NhidParsedCard? =
        runCatching {
            val query = extractQuery(rawUri) ?: return null
            var dmKey: String? = null
            var nick: String? = null

            for (pair in query.split('&')) {
                val idx = pair.indexOf('=')
                if (idx <= 0) continue
                val key = urlDecode(pair.substring(0, idx)).lowercase(Locale.ROOT)
                val value = urlDecode(pair.substring(idx + 1)).trim()
                if (value.isEmpty()) continue
                when (key) {
                    "k", "pubkey", "key", "dm" -> {
                        if (DarkircBs58.isValidSecret32(value)) dmKey = value
                    }

                    "n", "name", "nick", "nickname", "label" -> {
                        nick = value
                    }
                }
            }

            val validKey = dmKey ?: return null
            NhidParsedCard(
                sourceKind = "legacy_contact_uri",
                nhId = null,
                dmPublicKeyBase58 = validKey,
                dmEpoch = null,
                nick = nick,
                capabilities = listOf("dm"),
                walletAddress = null,
                timestampUnix = null,
                signatureVerified = false,
            )
        }.getOrNull()

    private fun extractQuery(rawUri: String): String? {
        val parsed = runCatching { URI(rawUri).rawQuery }.getOrNull()
        if (!parsed.isNullOrBlank()) return parsed
        val qIdx = rawUri.indexOf('?')
        return if (qIdx >= 0 && qIdx + 1 < rawUri.length) rawUri.substring(qIdx + 1) else null
    }

    private fun stripTrailingPunctuation(value: String): String = value.replace(Regex("[.,;)>\\]\"']+$"), "")

    private fun urlDecode(value: String): String = URLDecoder.decode(value, "UTF-8")

    private class ReflectionProvider : Provider {
        private val blackhawkClass: Class<*>? by lazy {
            runCatching { Class.forName(BLACKHAWK_KT_CLASS) }.getOrNull()
        }

        override fun nhidRootFromWalletMnemonic(words: List<String>): ByteArray? =
            runCatching {
                val method = findMethod("nhidRootFromWalletMnemonic", paramCount = 1) ?: return null
                val raw = method.invoke(null, words) ?: return null
                toByteArray(raw)
            }.getOrNull()

        override fun deriveNhIdentity(
            nhidRoot: ByteArray,
            personaIndex: Int,
            dmEpoch: Int,
        ): NhidDerivedIdentity? =
            runCatching {
                val method = findMethod("deriveNhIdentity", paramCount = 3) ?: return null
                val arg0 = adaptBytesArg(method.parameterTypes[0], nhidRoot)
                val arg1 = adaptUnsignedArg(method.parameterTypes[1], personaIndex.toLong())
                val arg2 = adaptUnsignedArg(method.parameterTypes[2], dmEpoch.toLong())
                val raw = method.invoke(null, arg0, arg1, arg2) ?: return null
                mapDerivedIdentity(raw)
            }.getOrNull()

        override fun formatContactCard(
            nhidRoot: ByteArray,
            nick: String?,
            capabilities: List<String>,
            personaIndex: Int,
            dmEpoch: Int,
            timestampUnix: Long,
        ): String? =
            runCatching {
                // Canonical UDL signature:
                // format_contact_card(nhid_root, persona_index: u32, dm_epoch: u64, nick: string?,
                //     capabilities: seq<string>, timestamp_unix: u64) -> ContactCardExport
                val method6 = findMethod("formatContactCard", paramCount = 6)
                if (method6 != null) {
                    val arg0 = adaptBytesArg(method6.parameterTypes[0], nhidRoot)
                    val arg1 = adaptUnsignedArg(method6.parameterTypes[1], personaIndex.toLong())
                    val arg2 = adaptUnsignedArg(method6.parameterTypes[2], dmEpoch.toLong())
                    val arg5 = adaptUnsignedArg(method6.parameterTypes.last(), timestampUnix)
                    val raw = method6.invoke(null, arg0, arg1, arg2, nick, capabilities, arg5) ?: return null
                    return (raw as? String) ?: (readProp(raw, "uri") as? String)
                }
                val method5 = findMethod("formatContactCard", paramCount = 5) ?: return null
                val arg0 = adaptBytesArg(method5.parameterTypes[0], nhidRoot)
                val raw = method5.invoke(null, arg0, nick, capabilities, personaIndex, dmEpoch) ?: return null
                (raw as? String) ?: (readProp(raw, "uri") as? String)
            }.getOrNull()

        override fun parseContactCard(raw: String): NhidParsedCard? =
            runCatching {
                val method = findMethod("parseContactCard", paramCount = 1) ?: return null
                val result = method.invoke(null, raw) ?: return null
                mapParsedCard(result)
            }.getOrNull()

        override fun safetyNumberForNhids(
            localNhid: String,
            peerNhid: String,
        ): String? =
            runCatching {
                val method = findMethod("safetyNumberForNhids", paramCount = 2) ?: return null
                method.invoke(null, localNhid, peerNhid) as? String
            }.getOrNull()

        private fun findMethod(
            name: String,
            paramCount: Int,
        ): Method? {
            val clazz = blackhawkClass ?: return null
            return clazz.methods.firstOrNull { method ->
                (method.name == name || method.name.startsWith("$name-")) &&
                    method.parameterCount == paramCount
            }
        }

        private fun adaptBytesArg(
            paramType: Class<*>,
            bytes: ByteArray,
        ): Any =
            if (paramType == ByteArray::class.java) {
                bytes
            } else {
                bytes.map { it.toUByte() }
            }

        private fun adaptUnsignedArg(
            paramType: Class<*>,
            value: Long,
        ): Any =
            when (paramType) {
                Int::class.javaPrimitiveType, Int::class.javaObjectType -> value.toInt()
                Long::class.javaPrimitiveType, Long::class.javaObjectType -> value
                UInt::class.java -> value.toUInt()
                ULong::class.java -> value.toULong()
                else -> value.toInt()
            }

        private fun toByteArray(value: Any?): ByteArray? =
            when (value) {
                is ByteArray -> {
                    value
                }

                is List<*> -> {
                    ByteArray(value.size) { idx ->
                        when (val item = value[idx]) {
                            is UByte -> item.toByte()
                            is Number -> item.toByte()
                            else -> 0
                        }
                    }
                }

                else -> {
                    null
                }
            }

        private fun readProp(
            target: Any,
            vararg names: String,
        ): Any? {
            val clazz = target.javaClass
            for (name in names) {
                val getterName = "get" + name.replaceFirstChar { it.uppercaseChar() }
                val method =
                    clazz.methods.firstOrNull {
                        (it.name == getterName || it.name.startsWith("$getterName-")) &&
                            it.parameterCount == 0
                    }
                if (method != null) {
                    return method.invoke(target)
                }
            }
            return null
        }

        private fun mapDerivedIdentity(raw: Any): NhidDerivedIdentity? {
            val nhid = readProp(raw, "nhid", "nhId") as? String ?: return null
            val ed25519 = toByteArray(readProp(raw, "ed25519Public")) ?: ByteArray(0)
            val dmSecret = readProp(raw, "dmSecretB58") as? String ?: ""
            val dmPublic = readProp(raw, "dmPublicB58") as? String ?: ""
            val personaIndex = (readProp(raw, "personaIndex") as? Number)?.toInt() ?: 0
            val dmEpoch = (readProp(raw, "dmEpoch") as? Number)?.toInt() ?: 0
            return NhidDerivedIdentity(
                nhid = nhid,
                ed25519Public = ed25519,
                dmSecretB58 = dmSecret,
                dmPublicB58 = dmPublic,
                personaIndex = personaIndex,
                dmEpoch = dmEpoch,
            )
        }

        private fun mapParsedCard(raw: Any): NhidParsedCard? {
            val sourceKind = readProp(raw, "sourceKind") as? String ?: "ffi"
            val nhId = readProp(raw, "nhId", "nhid") as? String
            val dmPub =
                (readProp(raw, "dmPublicKeyBase58", "dmPublicB58") as? String)
                    .orEmpty()
            val dmEpoch = (readProp(raw, "dmEpoch") as? Number)?.toInt()
            val nick = readProp(raw, "nick") as? String
            val capsRaw = readProp(raw, "capabilities") as? List<*>
            val caps = capsRaw?.mapNotNull { it as? String }.orEmpty()
            val walletAddr = readProp(raw, "walletAddress") as? String
            val ts = (readProp(raw, "timestampUnix") as? Number)?.toLong()
            val verified = readProp(raw, "signatureVerified") as? Boolean ?: false
            val pqPublic = (readProp(raw, "pqPublicB64") as? String)?.takeIf { it.isNotBlank() }
            return NhidParsedCard(
                sourceKind = sourceKind,
                nhId = nhId,
                dmPublicKeyBase58 = dmPub,
                dmEpoch = dmEpoch,
                nick = nick,
                capabilities = caps,
                walletAddress = walletAddr,
                timestampUnix = ts,
                signatureVerified = verified,
                pqPublicB64 = pqPublic,
            )
        }
    }
}

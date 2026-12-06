package com.nighthawkapps.lib.android.sdk.chat

import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircBs58
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircDmPubkeyParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.lang.reflect.Method
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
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
    val ratchetCapable: Boolean,
)

/**
 * Bridge for Scheme B Nighthawk Identity (`nhid_root`) operations.
 *
 * Uses reflection against `com.nighthawkapps.lib.uniffi.blackhawk.BlackhawkKt` so the app compiles
 * before UniFFI bindings are regenerated and automatically delegates to native Rust FFI once
 * `libblackhawk.so` and `blackhawk.kt` are updated.
 */
object NhidBridge {
    val DEFAULT_CAPABILITIES: List<String> = listOf("dm", "dr", "rtc-audio", "rtc-video")

    private const val BLACKHAWK_KT_CLASS = "com.nighthawkapps.lib.uniffi.blackhawk.BlackhawkKt"
    private const val CARD_URI_PREFIX = "nighthawk://card?"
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

    private val json = Json { ignoreUnknownKeys = true }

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
        nhId: String? = null,
        dmPublicKeyBase58: String? = null,
        nick: String? = null,
        capabilities: List<String> = DEFAULT_CAPABILITIES,
        personaIndex: Int = 0,
        dmEpoch: Int = 0,
        provider: Provider = defaultProvider,
    ): String {
        val cleanCaps =
            capabilities
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .ifEmpty { DEFAULT_CAPABILITIES }
        if (nhidRoot != null && nhidRoot.isNotEmpty()) {
            provider.formatContactCard(nhidRoot, nick, cleanCaps, personaIndex, dmEpoch)
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
        }
        val params = mutableListOf<String>()
        nhId?.trim()?.takeIf { it.isNotEmpty() }?.let { id ->
            params += "id=${urlEncode(id)}"
        }
        dmPublicKeyBase58?.trim()?.takeIf { it.isNotEmpty() }?.let { dm ->
            params += "dm=${urlEncode(dm)}"
        }
        params += "epoch=$dmEpoch"
        nick?.trim()?.takeIf { it.isNotEmpty() }?.let { cleanNick ->
            params += "name=${urlEncode(cleanNick)}"
        }
        params += "cap=${cleanCaps.joinToString(",") { urlEncode(it) }}"
        return "$CARD_URI_PREFIX${params.joinToString("&")}"
    }

    fun parseContactCard(
        raw: String,
        provider: Provider = defaultProvider,
    ): NhidParsedCard? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        provider.parseContactCard(trimmed)?.let { return it }

        CARD_URI_REGEX.find(trimmed)?.value?.let { rawUri ->
            parseCardUri(stripTrailingPunctuation(rawUri))?.let { return it }
        }

        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            parseJsonCard(trimmed)?.let { return it }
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
                    capabilities = emptyList(),
                    walletAddress = null,
                    timestampUnix = null,
                    signatureVerified = false,
                    ratchetCapable = false,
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
                ratchetCapable = false,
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
                    capabilities = emptyList(),
                    walletAddress = null,
                    timestampUnix = null,
                    signatureVerified = false,
                    ratchetCapable = false,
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
        provider.safetyNumberForNhids(cleanLocal, cleanPeer)
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }

        val pair = listOf(cleanLocal, cleanPeer).sorted()
        val material = "nighthawk-safety-v1|${pair[0]}|${pair[1]}"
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

    private fun parseCardUri(rawUri: String): NhidParsedCard? =
        runCatching {
            val query = extractQuery(rawUri) ?: return null
            var nhId: String? = null
            var dmKey: String? = null
            var epoch: Int? = null
            var nick: String? = null
            val capabilities = mutableListOf<String>()
            var timestampUnix: Long? = null
            var explicitDr = false

            for (pair in query.split('&')) {
                val idx = pair.indexOf('=')
                if (idx <= 0) continue
                val key = urlDecode(pair.substring(0, idx)).lowercase(Locale.ROOT)
                val value = urlDecode(pair.substring(idx + 1)).trim()
                if (value.isEmpty()) continue
                when (key) {
                    "id", "nhid" -> nhId = value
                    "dm", "k", "pubkey", "key" -> if (DarkircBs58.isValidSecret32(value)) dmKey = value
                    "epoch", "dm_epoch" -> epoch = value.toIntOrNull()
                    "name", "nick" -> nick = value
                    "cap", "caps", "capabilities" -> {
                        value.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach {
                            if (it !in capabilities) capabilities += it
                        }
                    }
                    "ts", "timestamp" -> timestampUnix = value.toLongOrNull()
                    "dr" -> explicitDr = value == "1" || value.equals("true", ignoreCase = true)
                }
            }

            if (nhId == null && dmKey == null) return null
            val ratchet = explicitDr || capabilities.any { it.equals("dr", ignoreCase = true) }
            NhidParsedCard(
                sourceKind = "card_uri",
                nhId = nhId,
                dmPublicKeyBase58 = dmKey.orEmpty(),
                dmEpoch = epoch,
                nick = nick,
                capabilities = capabilities,
                walletAddress = null,
                timestampUnix = timestampUnix,
                signatureVerified = false,
                ratchetCapable = ratchet,
            )
        }.getOrNull()

    private fun parseLegacyContactUri(rawUri: String): NhidParsedCard? =
        runCatching {
            val query = extractQuery(rawUri) ?: return null
            var dmKey: String? = null
            var nick: String? = null
            var ratchet = false
            var nhId: String? = null
            var epoch: Int? = null
            val capabilities = mutableListOf<String>()

            for (pair in query.split('&')) {
                val idx = pair.indexOf('=')
                if (idx <= 0) continue
                val key = urlDecode(pair.substring(0, idx)).lowercase(Locale.ROOT)
                val value = urlDecode(pair.substring(idx + 1)).trim()
                if (value.isEmpty()) continue
                when (key) {
                    "k", "pubkey", "key", "dm" -> if (DarkircBs58.isValidSecret32(value)) dmKey = value
                    "name", "nick" -> nick = value
                    "dr" -> ratchet = value == "1" || value.equals("true", ignoreCase = true)
                    "id", "nhid" -> nhId = value
                    "epoch", "dm_epoch" -> epoch = value.toIntOrNull()
                    "cap", "caps", "capabilities" -> {
                        value.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach {
                            if (it !in capabilities) capabilities += it
                        }
                    }
                }
            }

            val validKey = dmKey ?: return null
            NhidParsedCard(
                sourceKind = "legacy_contact_uri",
                nhId = nhId,
                dmPublicKeyBase58 = validKey,
                dmEpoch = epoch,
                nick = nick,
                capabilities = capabilities,
                walletAddress = null,
                timestampUnix = null,
                signatureVerified = false,
                ratchetCapable = ratchet || capabilities.any { it.equals("dr", ignoreCase = true) },
            )
        }.getOrNull()

    private fun parseJsonCard(rawJson: String): NhidParsedCard? =
        runCatching {
            val obj = json.parseToJsonElement(rawJson) as? JsonObject ?: return null
            val nhId = obj.firstString("id", "nhid", "nhId")
            val rawDm = obj.firstString("dm", "dmPublicKey", "dm_public_key", "dm_pubkey", "pubkey", "k")
            val dmKey = rawDm?.takeIf { DarkircBs58.isValidSecret32(it) }
            if (nhId == null && dmKey == null) return null

            val epoch = obj.firstInt("epoch", "dmEpoch", "dm_epoch")
            val nick = obj.firstString("nick", "name")
            val capabilities = obj.readCapabilities()
            val walletAddress = obj.firstString("walletAddress", "wallet_address")
            val timestampUnix = obj.firstLong("timestampUnix", "timestamp", "ts")
            val explicitDr = obj.firstBoolean("ratchetCapable", "dr") == true
            val ratchet = explicitDr || capabilities.any { it.equals("dr", ignoreCase = true) }

            NhidParsedCard(
                sourceKind = "json_card",
                nhId = nhId,
                dmPublicKeyBase58 = dmKey.orEmpty(),
                dmEpoch = epoch,
                nick = nick,
                capabilities = capabilities,
                walletAddress = walletAddress,
                timestampUnix = timestampUnix,
                signatureVerified = false,
                ratchetCapable = ratchet,
            )
        }.getOrNull()

    private fun JsonObject.firstString(vararg keys: String): String? =
        keys.firstNotNullOfOrNull { key ->
            (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        }

    private fun JsonObject.firstInt(vararg keys: String): Int? =
        keys.firstNotNullOfOrNull { key ->
            (this[key] as? JsonPrimitive)?.intOrNull
        }

    private fun JsonObject.firstLong(vararg keys: String): Long? =
        keys.firstNotNullOfOrNull { key ->
            (this[key] as? JsonPrimitive)?.longOrNull
        }

    private fun JsonObject.firstBoolean(vararg keys: String): Boolean? =
        keys.firstNotNullOfOrNull { key ->
            (this[key] as? JsonPrimitive)?.booleanOrNull
        }

    private fun JsonObject.readCapabilities(): List<String> {
        val raw = this["capabilities"] ?: this["cap"] ?: return emptyList()
        return when (raw) {
            is JsonArray -> raw.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }.distinct()
            is JsonPrimitive ->
                raw.contentOrNull
                    .orEmpty()
                    .split(',')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
            else -> emptyList()
        }
    }

    private fun extractQuery(rawUri: String): String? {
        val parsed = runCatching { URI(rawUri).rawQuery }.getOrNull()
        if (!parsed.isNullOrBlank()) return parsed
        val qIdx = rawUri.indexOf('?')
        return if (qIdx >= 0 && qIdx + 1 < rawUri.length) rawUri.substring(qIdx + 1) else null
    }

    private fun stripTrailingPunctuation(value: String): String =
        value.replace(Regex("[.,;)>\\]]+$"), "")

    private fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")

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
                val raw = method.invoke(null, arg0, personaIndex, dmEpoch) ?: return null
                mapDerivedIdentity(raw)
            }.getOrNull()

        override fun formatContactCard(
            nhidRoot: ByteArray,
            nick: String?,
            capabilities: List<String>,
            personaIndex: Int,
            dmEpoch: Int,
        ): String? =
            runCatching {
                val method = findMethod("formatContactCard", paramCount = 5) ?: return null
                val arg0 = adaptBytesArg(method.parameterTypes[0], nhidRoot)
                method.invoke(null, arg0, nick, capabilities, personaIndex, dmEpoch) as? String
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

        private fun toByteArray(value: Any?): ByteArray? =
            when (value) {
                is ByteArray -> value
                is List<*> ->
                    ByteArray(value.size) { idx ->
                        when (val item = value[idx]) {
                            is UByte -> item.toByte()
                            is Number -> item.toByte()
                            else -> 0
                        }
                    }
                else -> null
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
            val ratchet =
                (readProp(raw, "ratchetCapable") as? Boolean)
                    ?: caps.any { it.equals("dr", ignoreCase = true) }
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
                ratchetCapable = ratchet,
            )
        }
    }
}

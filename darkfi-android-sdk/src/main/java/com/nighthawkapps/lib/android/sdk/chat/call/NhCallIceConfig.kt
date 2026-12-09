package com.nighthawkapps.lib.android.sdk.chat.call

import java.util.Locale

/**
 * Privacy-first ICE/TURN configuration matching `blackhawk-rtc::RtcCallConfig`.
 *
 * - Default policy is [IcePolicy.TurnRelayOnly].
 * - Google STUN/TURN hosts are always prohibited.
 * - Honors [disableDirectConnection]: blocks direct P2P candidates even if opt-in was requested.
 * - Prefers TURN relays (`turns:`, then `turn:`) whenever TURN URLs are configured.
 */
data class NhCallIceConfig(
    val icePolicy: IcePolicy = IcePolicy.TurnRelayOnly,
    val iceServers: List<String> = emptyList(),
    val disableDirectConnection: Boolean = false,
    /** Local Nym/Tor SOCKS port: TURN goes over TCP/TLS through it. Forces relay-only. */
    val relaySocksPort: Int? = null,
) {
    enum class IcePolicy {
        TurnRelayOnly,
        AllowDirectWithWarning,
    }

    val requiresTurnRelay: Boolean
        get() = icePolicy == IcePolicy.TurnRelayOnly || disableDirectConnection || relaySocksPort != null

    /**
     * True when at least one relay the call engine can use is configured: a plain UDP `turn:`
     * entry normally, or a `turns:` / `?transport=tcp` entry when the relay goes through
     * [relaySocksPort]. Anything else must not report "Relayed".
     */
    val hasTurnServer: Boolean
        get() =
            iceServers.any { raw ->
                val lower = raw.trim().lowercase(Locale.ROOT)
                val usable = if (relaySocksPort != null) isStreamTurn(lower) else isPlainUdpTurn(lower)
                usable && !isProhibitedGoogleHost(extractHost(lower))
            }

    /** True whenever TURN relay should be preferred over direct P2P candidates. */
    val prefersTurnRelay: Boolean
        get() = requiresTurnRelay || hasTurnServer

    /** Validated servers ordered `turns:` -> `turn:` -> `stuns:` -> `stun:`. */
    fun preferredIceServers(): List<String> =
        iceServers
            .mapNotNull { raw ->
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) return@mapNotNull null
                val lower = trimmed.lowercase(Locale.ROOT)
                if (isProhibitedGoogleHost(extractHost(lower))) return@mapNotNull null
                val priority =
                    when {
                        lower.startsWith("turns:") -> 0
                        lower.startsWith("turn:") -> 1
                        lower.startsWith("stuns:") -> if (requiresTurnRelay) return@mapNotNull null else 2
                        lower.startsWith("stun:") -> if (requiresTurnRelay) return@mapNotNull null else 3
                        else -> return@mapNotNull null
                    }
                priority to trimmed
            }.sortedBy { it.first }
            .map { it.second }

    fun allowsCandidate(type: NhCallSignal.IceCandidateType): Boolean =
        if (requiresTurnRelay) {
            type == NhCallSignal.IceCandidateType.Relay
        } else {
            true
        }

    fun policySummary(): String =
        when {
            hasTurnServer && requiresTurnRelay -> RELAYED
            hasTurnServer -> RELAY_PREFERRED
            requiresTurnRelay -> RELAY_MISSING
            else -> DIRECT
        }

    companion object {
        /** Media goes through the relay; the contact never sees this phone's IP. */
        const val RELAYED = "Relayed · IP hidden"
        const val RELAY_PREFERRED = "Relay preferred · direct allowed"

        /** Relay-only is on but no relay server is set, so media cannot connect. */
        const val RELAY_MISSING = "Calls need a relay server. Add one in Chat settings."

        /** Opt-in direct media: the contact can see this phone's IP. */
        const val DIRECT = "Direct · contact can see your IP"

        fun isProhibitedGoogleHost(host: String): Boolean {
            val h = host.trimEnd('.').lowercase(Locale.ROOT)
            return h == "google.com" ||
                h.endsWith(".google.com") ||
                h == "googleusercontent.com" ||
                h.endsWith(".googleusercontent.com")
        }

        /** `turn:` without `transport=tcp`: the only relay form blackhawk-rtc dials. */
        internal fun isPlainUdpTurn(uriLower: String): Boolean {
            if (!uriLower.startsWith("turn:")) return false
            val query = uriLower.substringAfter('?', "")
            return query.split('&').none { it == "transport=tcp" }
        }

        /** `turns:` or `turn:...?transport=tcp`: what the engine dials through a SOCKS proxy. */
        internal fun isStreamTurn(uriLower: String): Boolean =
            uriLower.startsWith("turns:") || (uriLower.startsWith("turn:") && !isPlainUdpTurn(uriLower))

        internal fun extractHost(uriLower: String): String {
            val idx = uriLower.indexOf(':')
            val withoutScheme = if (idx >= 0) uriLower.substring(idx + 1) else uriLower
            val withoutSlashes = withoutScheme.removePrefix("//")
            val atIdx = withoutSlashes.lastIndexOf('@')
            val withoutUserinfo = if (atIdx >= 0) withoutSlashes.substring(atIdx + 1) else withoutSlashes
            val authority = withoutUserinfo.substringBefore('/').substringBefore('?').substringBefore('#')
            return if (authority.startsWith("[")) {
                authority.substring(1).substringBefore(']')
            } else {
                authority.substringBefore(':')
            }
        }
    }
}

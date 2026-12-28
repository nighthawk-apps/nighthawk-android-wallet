package com.nighthawkapps.lib.android.sdk.chat.call

import com.nighthawkapps.lib.android.sdk.chat.ChatText
import java.util.Locale

// ICE server order: TLS relay first, then plain relay, then STUN.
private const val PRIORITY_TURNS = 0
private const val PRIORITY_TURN = 1
private const val PRIORITY_STUNS = 2
private const val PRIORITY_STUN = 3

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
    /**
     * True only for blackhawk's in-process Nym or embedded Arti SOCKS5 proxy, which requires
     * RFC 1929 credentials. External local Tor proxies (`useEmbeddedTor = false`) must not
     * receive those in-process credentials.
     */
    val relaySocksUseInProcessAuth: Boolean = true,
    /**
     * The user asked for the relay to go through Nym or Tor, but that proxy is not reachable on
     * this device. The call then gets no ICE servers and stays relay-only, so it fails instead of
     * falling back to plain UDP TURN from the device's own IP.
     */
    val relayUnreachable: Boolean = false,
) {
    enum class IcePolicy {
        TurnRelayOnly,
        AllowDirectWithWarning,
    }

    val requiresTurnRelay: Boolean
        get() =
            icePolicy == IcePolicy.TurnRelayOnly ||
                disableDirectConnection ||
                relaySocksPort != null ||
                relayUnreachable

    /**
     * True when at least one relay the call engine can use is configured: a plain UDP `turn:`
     * entry normally, or a `turns:` entry when the relay goes through [relaySocksPort]. Anything
     * else must not report "Relayed".
     */
    val hasTurnServer: Boolean
        get() =
            !relayUnreachable &&
                iceServers.any { raw ->
                    val lower = raw.trim().lowercase(Locale.ROOT)
                    val usable = if (relaySocksPort != null) isStreamTurn(lower) else isPlainUdpTurn(lower)
                    usable && !isProhibitedGoogleHost(extractHost(lower))
                }

    /** True whenever TURN relay should be preferred over direct P2P candidates. */
    val prefersTurnRelay: Boolean
        get() = requiresTurnRelay || hasTurnServer

    /** Validated servers ordered `turns:` -> `turn:` -> `stuns:` -> `stun:`. */
    fun preferredIceServers(): List<String> = if (relayUnreachable) emptyList() else orderedIceServers()

    private fun orderedIceServers(): List<String> =
        iceServers
            .mapNotNull { raw ->
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) return@mapNotNull null
                val lower = trimmed.lowercase(Locale.ROOT)
                if (isProhibitedGoogleHost(extractHost(lower))) return@mapNotNull null
                if (relaySocksPort != null && !isStreamTurn(lower)) return@mapNotNull null
                val priority =
                    when {
                        lower.startsWith("turns:") -> PRIORITY_TURNS
                        isPlainUdpTurn(lower) -> PRIORITY_TURN
                        lower.startsWith("stuns:") -> if (requiresTurnRelay) return@mapNotNull null else PRIORITY_STUNS
                        lower.startsWith("stun:") -> if (requiresTurnRelay) return@mapNotNull null else PRIORITY_STUN
                        else -> return@mapNotNull null
                    }
                priority to trimmed
            }.sortedBy { it.first }
            .map { it.second }

    fun policySummary(): ChatText =
        when {
            hasTurnServer && requiresTurnRelay -> RELAYED
            hasTurnServer -> RELAY_PREFERRED
            requiresTurnRelay -> RELAY_MISSING
            else -> DIRECT
        }

    /** Which calls the configured servers can relay (shown under the server field in Chat settings). */
    enum class RelayCoverage {
        /** No server entered. */
        None,

        /** Only `stun:`/`stuns:`, which cannot relay media. */
        StunOnly,

        /** A plain UDP `turn:` server: calls that go direct to the relay. */
        DirectOnly,

        /** A `turns:` server: calls whose relay goes through Nym or Tor. */
        PrivacyNetworkOnly,

        /** Both kinds. */
        Both,
    }

    companion object {
        private val SERVER_SCHEMES = listOf("turns:", "turn:", "stuns:", "stun:")
        private const val MAX_PORT = 65535

        /** Server entries from the settings field: one per line (commas also split, as stored). */
        fun parseServerList(text: String): List<String> =
            text
                .split('\n', ',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }

        /**
         * A `turns:`, `turn:`, `stuns:` or `stun:` URI the call engine can dial: a host, an
         * optional numeric port, and no Google host. Credentials go in the URI, as
         * `turns:user:password@host:443?transport=tcp`. Never `turn:` over TCP, which would show
         * the login to the Tor exit.
         */
        fun isSupportedServerUri(raw: String): Boolean {
            val lower = raw.trim().lowercase(Locale.ROOT)
            val host = extractHost(lower)
            val port = extractPort(lower)
            return lower.isNotEmpty() &&
                lower.none { it.isWhitespace() } &&
                SERVER_SCHEMES.any { lower.startsWith(it) } &&
                (!lower.startsWith("turn:") || isPlainUdpTurn(lower)) &&
                host.isNotEmpty() &&
                !isProhibitedGoogleHost(host) &&
                (port == null || port.toIntOrNull() in 1..MAX_PORT)
        }

        fun relayCoverage(servers: List<String>): RelayCoverage {
            val usable =
                servers
                    .map { it.trim().lowercase(Locale.ROOT) }
                    .filter { isSupportedServerUri(it) }
            val udp = usable.any { isPlainUdpTurn(it) }
            val stream = usable.any { isStreamTurn(it) }
            return when {
                udp && stream -> RelayCoverage.Both
                udp -> RelayCoverage.DirectOnly
                stream -> RelayCoverage.PrivacyNetworkOnly
                usable.isNotEmpty() -> RelayCoverage.StunOnly
                else -> RelayCoverage.None
            }
        }

        /** The port text after the host, or null when the URI has none. */
        private fun extractPort(uriLower: String): String? {
            val withoutScheme = uriLower.substringAfter(':').removePrefix("//")
            val authority =
                withoutScheme
                    .substringAfterLast('@')
                    .substringBefore('/')
                    .substringBefore('?')
                    .substringBefore('#')
            val portText =
                if (authority.startsWith("[")) {
                    authority.substringAfter(']', "").removePrefix(":")
                } else {
                    authority.substringAfter(':', "")
                }
            return portText.ifEmpty { null }
        }

        /** Media goes through the relay; the contact never sees this phone's IP. */
        val RELAYED = ChatText.CALL_RELAYED
        val RELAY_PREFERRED = ChatText.CALL_RELAY_PREFERRED

        /** Relay-only is on but no relay server is set, so media cannot connect. */
        val RELAY_MISSING = ChatText.CALL_RELAY_MISSING

        /** Opt-in direct media: the contact can see this phone's IP. */
        val DIRECT = ChatText.CALL_DIRECT

        fun isProhibitedGoogleHost(host: String): Boolean {
            val h = host.trimEnd('.').lowercase(Locale.ROOT)
            return h == "google.com" ||
                h.endsWith(".google.com") ||
                h == "googleusercontent.com" ||
                h.endsWith(".googleusercontent.com")
        }

        /** `turn:` without `transport=tcp`: what the engine dials from its own UDP port. */
        internal fun isPlainUdpTurn(uriLower: String): Boolean {
            if (!uriLower.startsWith("turn:")) return false
            // Credentials first, as in the engine: a password may hold a `?` or a `#`.
            val query = uriLower.substringAfterLast('@').substringBefore('#').substringAfter('?', "")
            return query.split('&').none { it == "transport=tcp" || it == "transport=tls" }
        }

        /** `turns:`: what the engine dials through a SOCKS proxy. */
        internal fun isStreamTurn(uriLower: String): Boolean = uriLower.startsWith("turns:")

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

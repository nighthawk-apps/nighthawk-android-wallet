package com.nighthawkapps.lib.android.sdk.chat.call

import com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork

/** How the call's TURN relay is reached. */
sealed interface CallRelayRoute {
    /** Plain UDP TURN from this device: relay-over-privacy is off or chat runs Direct, both by choice. */
    data object PlainUdp : CallRelayRoute

    /** TURN over TCP/TLS through the local Nym or Tor SOCKS proxy on 127.0.0.1:[port]. */
    data class Socks(
        val port: Int,
        val useInProcessAuth: Boolean = true,
    ) : CallRelayRoute

    /** The relay must go through Nym or Tor, but no usable proxy is on this device: the call must not start. */
    data object Blocked : CallRelayRoute
}

/** Hosts the call engine reaches as 127.0.0.1. It dials only that address. */
private val IPV4_LOOPBACK_SOCKS_HOSTS = setOf("127.0.0.1", "localhost")

/** Where the device's Tor SOCKS proxy is, as stored in chat settings. */
data class TorProxySettings(
    /** In-process Arti, which always listens on 127.0.0.1:[port]. */
    val embedded: Boolean,
    val host: String,
    val port: Int,
) {
    /** True when the call engine, which dials only 127.0.0.1, can reach this proxy. */
    val reachableByCallEngine: Boolean
        get() = embedded || host.isBlank() || host.trim().lowercase() in IPV4_LOOPBACK_SOCKS_HOSTS
}

/**
 * Chooses the call relay route. The relay has to go through Nym or Tor when the user asked for it or
 * disabled direct connections. If that cannot be honoured (an external Tor proxy on another host, or
 * on IPv6 `::1`, which the engine cannot dial), the answer is [CallRelayRoute.Blocked], never plain UDP.
 */
fun callRelayRoute(
    relayOverPrivacyNetwork: Boolean,
    disableDirectConnection: Boolean,
    network: PrivacyNetwork,
    tor: TorProxySettings,
    nymSocksPort: Int,
): CallRelayRoute {
    if (!relayOverPrivacyNetwork && !disableDirectConnection) return CallRelayRoute.PlainUdp
    return when (network) {
        PrivacyNetwork.Nym -> {
            CallRelayRoute.Socks(nymSocksPort, useInProcessAuth = true)
        }

        PrivacyNetwork.Tor -> {
            if (tor.reachableByCallEngine) {
                CallRelayRoute.Socks(tor.port, useInProcessAuth = tor.embedded)
            } else {
                CallRelayRoute.Blocked
            }
        }

        PrivacyNetwork.Direct -> {
            if (disableDirectConnection) CallRelayRoute.Blocked else CallRelayRoute.PlainUdp
        }
    }
}

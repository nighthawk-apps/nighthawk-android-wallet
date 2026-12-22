package com.nighthawkapps.lib.android.sdk.chat.call

import com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallRelayRouteTest {
    private fun route(
        relay: Boolean = true,
        network: PrivacyNetwork = PrivacyNetwork.Tor,
        embedded: Boolean = false,
        host: String = "127.0.0.1",
        directDisabled: Boolean = false,
    ) = callRelayRoute(
        relayOverPrivacyNetwork = relay,
        disableDirectConnection = directDisabled,
        network = network,
        tor = TorProxySettings(embedded = embedded, host = host, port = 9150),
        nymSocksPort = 1080,
    )

    @Test
    fun externalTorOnAnotherHostBlocksTheCallInsteadOfPlainUdp() {
        // The old code returned null here, which meant plain UDP TURN from the device's IP.
        assertEquals(CallRelayRoute.Blocked, route(host = "192.168.1.20"))
        assertEquals(CallRelayRoute.Blocked, route(host = "tor.example.org"))
    }

    @Test
    fun externalTorOnIpv6LoopbackBlocksBecauseTheEngineDialsOnly127001() {
        assertEquals(CallRelayRoute.Blocked, route(host = "::1"))
        assertEquals(CallRelayRoute.Blocked, route(host = "[::1]"))
    }

    @Test
    fun embeddedTorUsesItsLoopbackPortWhateverHostIsStored() {
        assertEquals(
            CallRelayRoute.Socks(9150, useInProcessAuth = true),
            route(embedded = true, host = "192.168.1.20"),
        )
    }

    @Test
    fun localExternalTorUsesTheSocksPort() {
        assertEquals(CallRelayRoute.Socks(9150, useInProcessAuth = false), route(host = "127.0.0.1"))
        assertEquals(CallRelayRoute.Socks(9150, useInProcessAuth = false), route(host = " LocalHost "))
        assertEquals(CallRelayRoute.Socks(9150, useInProcessAuth = false), route(host = ""))
    }

    @Test
    fun nymUsesTheNymPort() {
        assertEquals(
            CallRelayRoute.Socks(1080, useInProcessAuth = true),
            route(network = PrivacyNetwork.Nym, host = "192.168.1.20"),
        )
    }

    @Test
    fun plainUdpOnlyWhenTheUserChoseIt() {
        assertEquals(CallRelayRoute.PlainUdp, route(relay = false, host = "192.168.1.20"))
        assertEquals(CallRelayRoute.PlainUdp, route(network = PrivacyNetwork.Direct))
    }

    @Test
    fun disablingDirectConnectionsCoversTheCallRelay() {
        assertEquals(CallRelayRoute.Socks(9150, useInProcessAuth = false), route(relay = false, directDisabled = true))
        assertEquals(
            CallRelayRoute.Socks(1080),
            route(relay = false, network = PrivacyNetwork.Nym, directDisabled = true),
        )
        assertEquals(CallRelayRoute.Blocked, route(network = PrivacyNetwork.Direct, directDisabled = true))
    }

    @Test
    fun unreachableRelayGivesTheEngineNoServersAndStaysRelayOnly() {
        val config =
            NhCallIceConfig(
                icePolicy = NhCallIceConfig.IcePolicy.AllowDirectWithWarning,
                iceServers = listOf("turn:relay.example.org:3478", "turns:relay.example.org:5349"),
                relayUnreachable = true,
            )
        assertTrue(config.preferredIceServers().isEmpty())
        assertTrue(config.requiresTurnRelay)
        assertFalse(config.hasTurnServer)
        assertEquals(NhCallIceConfig.RELAY_MISSING, config.policySummary())
    }
}

package com.nighthawkapps.lib.android.sdk.chat.call

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NhCallIceConfigTest {
    @Test
    fun iceConfigDoesNotCountTlsOrTcpOnlyTurnAsRelay() {
        val tlsOnly =
            NhCallIceConfig(
                iceServers =
                    listOf(
                        "turns:turn.nighthawkapps.com:443?transport=tcp",
                        "turn:turn.nighthawkapps.com:3478?transport=tcp",
                    ),
            )
        assertFalse(tlsOnly.hasTurnServer)
        assertEquals(NhCallIceConfig.RELAY_MISSING, tlsOnly.policySummary())

        val udp = tlsOnly.copy(iceServers = tlsOnly.iceServers + "turn:turn.nighthawkapps.com:3478")
        assertTrue(udp.hasTurnServer)
        assertEquals(NhCallIceConfig.RELAYED, udp.policySummary())

        // A password may hold any character.
        val oddPassword = tlsOnly.copy(iceServers = listOf("turn:u:p?transport=tcp@turn.nighthawkapps.com:3478"))
        assertTrue(oddPassword.hasTurnServer)
        val hashInPassword = "turn:u:p#w@turn.nighthawkapps.com:3478"
        assertTrue(tlsOnly.copy(iceServers = listOf(hashInPassword)).hasTurnServer)
        assertFalse(NhCallIceConfig.isSupportedServerUri("$hashInPassword?transport=tcp"))
        assertFalse(NhCallIceConfig.isSupportedServerUri("turn:u:p@turn.nighthawkapps.com:3478?transport=tcp#x"))
    }

    /** The engine gets only what it can dial. A login never goes to a relay in the clear. */
    @Test
    fun theEngineGetsOnlyServersItMayDial() {
        val tcp = "turn:u:p@relay.nighthawkapps.com:3478?transport=tcp"
        val udp = "turn:u:p@relay.nighthawkapps.com:3478"
        val tls = "turns:u:p@relay.nighthawkapps.com:443?transport=tcp"
        val direct =
            NhCallIceConfig(
                icePolicy = NhCallIceConfig.IcePolicy.AllowDirectWithWarning,
                iceServers = listOf(tcp, udp, tls),
            )
        assertEquals(listOf(tls, udp), direct.preferredIceServers())
        assertEquals(listOf(tls), direct.copy(relaySocksPort = 1080).preferredIceServers())
    }

    @Test
    fun relayOverPrivacyNetworkCountsOnlyStreamTurnAndForcesRelayOnly() {
        val viaNym =
            NhCallIceConfig(
                icePolicy = NhCallIceConfig.IcePolicy.AllowDirectWithWarning,
                iceServers = listOf("turn:turn.nighthawkapps.com:3478"),
                relaySocksPort = 1080,
            )
        assertTrue(viaNym.requiresTurnRelay)
        assertFalse(viaNym.hasTurnServer)
        // The exit would see the TURN login of a relay without TLS, so the engine refuses it.
        assertFalse(viaNym.copy(iceServers = listOf("turn:turn.nighthawkapps.com:3478?transport=tcp")).hasTurnServer)

        val withTls = viaNym.copy(iceServers = viaNym.iceServers + "turns:turn.nighthawkapps.com:443?transport=tcp")
        assertTrue(withTls.hasTurnServer)
        assertEquals(NhCallIceConfig.RELAYED, withTls.policySummary())
    }

    @Test
    fun iceConfigPrefersTurnAndBlocksGoogleStunAndDirectWhenDisabled() {
        val mixed =
            NhCallIceConfig(
                icePolicy = NhCallIceConfig.IcePolicy.AllowDirectWithWarning,
                iceServers =
                    listOf(
                        "stun:stun.l.google.com:19302",
                        "stun:stun.nighthawkapps.com:3478",
                        "turn:turn.nighthawkapps.com:3478?transport=udp",
                        "turns:turn.nighthawkapps.com:443?transport=tcp",
                    ),
                disableDirectConnection = false,
            )
        assertTrue(mixed.prefersTurnRelay)
        assertEquals(
            listOf(
                "turns:turn.nighthawkapps.com:443?transport=tcp",
                "turn:turn.nighthawkapps.com:3478?transport=udp",
                "stun:stun.nighthawkapps.com:3478",
            ),
            mixed.preferredIceServers(),
        )

        val strict = mixed.copy(disableDirectConnection = true)
        assertTrue(strict.requiresTurnRelay)
        assertEquals(
            listOf(
                "turns:turn.nighthawkapps.com:443?transport=tcp",
                "turn:turn.nighthawkapps.com:3478?transport=udp",
            ),
            strict.preferredIceServers(),
        )
    }
}

package com.nighthawkapps.lib.android.sdk.chat.call

import com.nighthawkapps.lib.android.sdk.chat.call.NhCallIceConfig.RelayCoverage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Chat settings relay field: what it accepts and what it says the servers cover. */
class NhCallIceServerEntryTest {
    @Test
    fun acceptsTurnAndStunUrisWithCredentialsAndPorts() {
        listOf(
            "turns:nighthawk:pa:ss/+w=@turn.nighthawkapps.com:443?transport=tcp",
            "turn:nighthawk:secret@turn.nighthawkapps.com:3478",
            "TURN:turn.nighthawkapps.com",
            "turn:[2001:db8::1]:3478",
            "stun:stun.example.org:3478",
            "stuns:stun.example.org",
            "turn:turn.nighthawkapps.com:3478?transport=udp",
            "turn:nighthawk:pa?transport=tcp@turn.nighthawkapps.com:3478",
        ).forEach { assertTrue(it, NhCallIceConfig.isSupportedServerUri(it)) }
    }

    @Test
    fun rejectsOtherSchemesMissingHostsBadPortsSpacesAndGoogle() {
        listOf(
            "",
            "https://turn.nighthawkapps.com",
            "turn.nighthawkapps.com:443",
            "turns:",
            "turns:user:pass@",
            "turn:turn.nighthawkapps.com:99999",
            "turn:turn.nighthawkapps.com:port",
            "turn:turn.night hawkapps.com",
            "stun:stun.l.google.com:19302",
            "turn:user:pass@google.com",
            "turn:turn.nighthawkapps.com:3478?transport=tcp",
            "turn:turn.nighthawkapps.com:3478?ttl=1&Transport=TCP",
        ).forEach { assertFalse(it, NhCallIceConfig.isSupportedServerUri(it)) }
    }

    @Test
    fun splitsTheFieldOnLinesAndCommasLikeTheStoredValue() {
        assertEquals(
            listOf("turns:a@h:443?transport=tcp", "turn:a@h:3478", "stun:s"),
            NhCallIceConfig.parseServerList("  turns:a@h:443?transport=tcp \n\nturn:a@h:3478, stun:s\n"),
        )
    }

    @Test
    fun coverageFollowsWhichRelayFormsTheEngineDials() {
        val tls = "turns:u:p@turn.nighthawkapps.com:443?transport=tcp"
        val tcp = "turn:u:p@turn.nighthawkapps.com:3478?transport=tcp"
        val udp = "turn:u:p@turn.nighthawkapps.com:3478"
        assertEquals(RelayCoverage.None, NhCallIceConfig.relayCoverage(emptyList()))
        assertEquals(RelayCoverage.StunOnly, NhCallIceConfig.relayCoverage(listOf("stun:stun.example.org")))
        assertEquals(RelayCoverage.DirectOnly, NhCallIceConfig.relayCoverage(listOf(udp)))
        assertEquals(RelayCoverage.PrivacyNetworkOnly, NhCallIceConfig.relayCoverage(listOf(tls)))
        // Cleartext TURN over TCP: the engine dials it neither way.
        assertEquals(RelayCoverage.None, NhCallIceConfig.relayCoverage(listOf(tcp)))
        assertEquals(RelayCoverage.Both, NhCallIceConfig.relayCoverage(listOf(tls, udp)))
        // A Google relay never counts.
        assertEquals(RelayCoverage.None, NhCallIceConfig.relayCoverage(listOf("turn:u:p@google.com")))
    }
}

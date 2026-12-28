package com.nighthawkapps.lib.android.sdk.net

import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatPreferences
import com.nighthawkapps.lib.android.sdk.chat.TorIntegrationHelper
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircP2pTransport
import com.nighthawkapps.lib.android.sdk.tor.AppTorCoordinator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TorOutboundSocksTest {
    private val application = RuntimeEnvironment.getApplication()

    @Test
    fun isLocalLoopbackHost_ipv4_ipv6_localhost_keyword_and_blank() {
        assertTrue(TorOutboundSocks.isLocalLoopbackHost("127.0.0.1"))
        assertTrue(TorOutboundSocks.isLocalLoopbackHost("LOCALHOST"))
        assertTrue(TorOutboundSocks.isLocalLoopbackHost("::1"))
        assertTrue(TorOutboundSocks.isLocalLoopbackHost(""))
        assertTrue(TorOutboundSocks.isLocalLoopbackHost("   "))
        assertTrue(TorOutboundSocks.isLocalLoopbackHost("10.0.2.2"))
    }

    @Test
    fun isLocalLoopbackHost_falseForCleartextPeers() {
        assertFalse(TorOutboundSocks.isLocalLoopbackHost("10.0.0.6"))
        assertFalse(TorOutboundSocks.isLocalLoopbackHost("darkirc.example"))
    }

    @Test
    fun privacyNetwork_defaultsToNym_andHttpUsesNymSocks() {
        val prefs = DarkfiChatPreferences(application)
        assertEquals(PrivacyNetwork.Nym, prefs.privacyNetwork)
        val proxy = TorOutboundSocks.proxyForClearnetHttp(application)!!
        assertEquals(
            InetSocketAddress(PrivacyNetwork.NYM_SOCKS_HOST, PrivacyNetwork.DEFAULT_NYM_SOCKS_PORT),
            proxy.address(),
        )
    }

    @Test
    fun proxyForClearnetHttp_whenDirect_isNull() {
        DarkfiChatPreferences(application).privacyNetwork = PrivacyNetwork.Direct
        assertNull(TorOutboundSocks.proxyForClearnetHttp(application))
    }

    @Test
    fun proxyForClearnetHttp_whenTor_usesSocksInetAddressFromPrefs() {
        val prefs = DarkfiChatPreferences(application)
        prefs.privacyNetwork = PrivacyNetwork.Tor
        prefs.useEmbeddedTor = false
        prefs.socksHost = ""
        prefs.socksPort = 9150

        val proxy = TorOutboundSocks.proxyForClearnetHttp(application)
        assertNotNull(proxy)
        assertEquals(InetSocketAddress(TorIntegrationHelper.DEFAULT_SOCKS_HOST, 9150), proxy!!.address())

        prefs.socksHost = "127.10.33.77"
        val proxyCustom = TorOutboundSocks.proxyForClearnetHttp(application)!!
        assertEquals(InetSocketAddress("127.10.33.77", 9150), proxyCustom.address())
    }

    @Test
    fun builtInTor_isOnThisDevice_evenAfterAProxyElsewhere() {
        val prefs = DarkfiChatPreferences(application)
        prefs.privacyNetwork = PrivacyNetwork.Tor
        prefs.socksHost = "10.0.0.5"
        prefs.useEmbeddedTor = true

        val wallet = TorOutboundSocks.proxyForClearnetHttp(application)!!.address()
        assertEquals(InetSocketAddress(TorIntegrationHelper.DEFAULT_SOCKS_HOST, prefs.socksPort), wallet)
        assertEquals(
            DarkircP2pTransport.TorViaSocks5(TorIntegrationHelper.DEFAULT_SOCKS_HOST, prefs.socksPort),
            AppTorCoordinator.resolveDarkircP2pTransport(application),
        )
    }

    @Test
    fun walletProxy_ignoresChatTorToggle() {
        val prefs = DarkfiChatPreferences(application)
        prefs.privacyNetwork = PrivacyNetwork.Nym
        prefs.routeOutboundThroughTor = false
        prefs.nymSocksPort = 1090
        assertEquals(
            InetSocketAddress(PrivacyNetwork.NYM_SOCKS_HOST, 1090),
            TorOutboundSocks.proxyForOutboundTcpDestination(application, "relay.example")!!.address(),
        )
    }

    @Test
    fun proxyForOutboundTcp_whenDirect_isNull_evenForRemoteHosts() {
        DarkfiChatPreferences(application).privacyNetwork = PrivacyNetwork.Direct
        assertNull(TorOutboundSocks.proxyForOutboundTcpDestination(application, "relay.example"))
    }

    @Test
    fun proxyForOutboundTcp_loopbackBypassesSocksButHttpStillProxied() {
        val prefs = DarkfiChatPreferences(application)
        prefs.privacyNetwork = PrivacyNetwork.Tor
        prefs.socksHost = TorIntegrationHelper.DEFAULT_SOCKS_HOST
        prefs.socksPort = TorIntegrationHelper.DEFAULT_SOCKS_PORT

        assertNull(TorOutboundSocks.proxyForOutboundTcpDestination(application, "127.0.0.1"))
        assertNotNull(TorOutboundSocks.proxyForClearnetHttp(application))

        assertNotNull(TorOutboundSocks.proxyForOutboundTcpDestination(application, "relay.example"))
    }

    /**
     * JSON-RPC callers must converge on SOCKS for [.onion] names (often treated as opaque strings,
     * not IPv4 literals).
     */
    @Test
    fun proxyForOutboundTcp_tor_returnsSocksProxyForOnionHost() {
        DarkfiChatPreferences(application).privacyNetwork = PrivacyNetwork.Tor
        assertNotNull(
            TorOutboundSocks.proxyForOutboundTcpDestination(
                application,
                "g7fxelebievvpr27w7gt24lflptpw3jeeuvafovgliq5utdst6xyruyd.onion",
            ),
        )
    }
}

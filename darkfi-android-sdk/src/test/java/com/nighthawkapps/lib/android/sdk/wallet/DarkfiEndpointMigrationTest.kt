package com.nighthawkapps.lib.android.sdk.wallet

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DarkfiEndpointMigrationTest {
    @Test
    fun fromJson_migratesRetiredNgrokHostToCloudflareTestnet() {
        val json =
            JSONObject().apply {
                put("host", "EPIDERMIS-SANDBOX-MARSHLAND.NGROK-FREE.DEV")
                put("port", 443)
                put("tls", true)
            }
        val endpoint = DarkfiEndpoint.fromJson(json)
        assertEquals(DarkfiEndpoint.PUBLIC_TESTNET_LWD_HOST, endpoint.host)
        assertEquals(443, endpoint.port)
        assertTrue(endpoint.isTls)
    }

    @Test
    fun fromJson_keepsCustomEndpointUnchanged() {
        val json =
            JSONObject().apply {
                put("host", "127.0.0.1")
                put("port", 9067)
                put("tls", false)
            }
        val endpoint = DarkfiEndpoint.fromJson(json)
        assertEquals("127.0.0.1", endpoint.host)
        assertEquals(9067, endpoint.port)
        assertFalse(endpoint.isTls)
    }
}

package com.nighthawkapps.lib.android.sdk.wallet

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DarkfiEndpointJsonTest {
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

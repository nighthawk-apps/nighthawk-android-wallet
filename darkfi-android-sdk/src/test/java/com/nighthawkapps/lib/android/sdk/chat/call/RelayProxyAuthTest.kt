package com.nighthawkapps.lib.android.sdk.chat.call

import com.nighthawkapps.lib.android.sdk.net.SocksAuthCredentials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class RelayProxyAuthTest {
    private val creds = SocksAuthCredentials(username = "u-123", password = "p-456")

    @Test
    fun relayedCallCarriesTheProxyCredentials() {
        assertEquals(creds, relayProxyAuth(9050) { creds })
    }

    @Test
    fun plainUdpCallNeverReadsTheCredentials() {
        var read = false
        val auth =
            relayProxyAuth(null) {
                read = true
                creds
            }
        assertNull(auth)
        assertFalse(read)
    }

    @Test
    fun externalTorNeverReadsInProcessCredentials() {
        var read = false
        val auth =
            relayProxyAuth(9050, useInProcessAuth = false) {
                read = true
                creds
            }
        assertNull(auth)
        assertFalse(read)
    }

    @Test
    fun missingCredentialsStayMissing() {
        assertNull(relayProxyAuth(9050) { null })
    }

    @Test
    fun toStringNeverShowsThePassword() {
        assertFalse(creds.toString().contains("p-456"))
        assertFalse(creds.toString().contains("u-123"))
    }
}

package com.nighthawkapps.lib.android.sdk.uniffi

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nighthawkapps.lib.android.sdk.net.TransportNative
import com.nighthawkapps.lib.android.sdk.nym.PlatformTls
import com.nighthawkapps.lib.uniffi.blackhawk.DarkircEventCallback
import com.nighthawkapps.lib.uniffi.blackhawk.DarkircTransport
import com.nighthawkapps.lib.uniffi.blackhawk.darkircConnectionPhase
import com.nighthawkapps.lib.uniffi.blackhawk.darkircStatus
import com.nighthawkapps.lib.uniffi.blackhawk.isNymRunning
import com.nighthawkapps.lib.uniffi.blackhawk.sendChatMessage
import com.nighthawkapps.lib.uniffi.blackhawk.startDarkirc
import com.nighthawkapps.lib.uniffi.blackhawk.startNymProxy
import com.nighthawkapps.lib.uniffi.blackhawk.stopDarkirc
import com.nighthawkapps.lib.uniffi.blackhawk.stopNymProxy
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Default network setup on a live device: wallet traffic over the in-process Nym tunnel while
 * DarkIRC runs its own P2P transport in the same process. Needs internet; skipped if the mixnet
 * cannot bootstrap in time.
 */
@RunWith(AndroidJUnit4::class)
class NymDarkircCoexistenceInstrumentedTest {
    @Test
    fun darkircRoundTrip_whileNymTunnelServesHttps() {
        assumeTrue(DarkfiNativeProbe.run() is DarkfiNativeProbe.Ok)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(PlatformTls.ensureInitialized(context), "native TLS verifier init failed")

        startNymProxy(NYM_PORT.toString())
        try {
            assumeTrue("Nym mixnet did not bootstrap", awaitNym())
            assertEquals(200, httpsStatusOverSocks("api.ipify.org"))

            val token = "nym-coexist-${System.currentTimeMillis()}"
            val latch = CountDownLatch(1)
            val callback =
                object : DarkircEventCallback {
                    override fun onMessage(
                        eventId: String,
                        channel: String,
                        nick: String,
                        message: String,
                        timestamp: ULong,
                        isOutgoing: Boolean,
                    ) {
                        if (message.contains(token)) latch.countDown()
                    }

                    override fun onDelivered(
                        channel: String,
                        messageId: String,
                    ) {
                        // Delivery receipts are not part of this test.
                    }
                }
            val dbDir = File(context.cacheDir, "nym_darkirc_db_${System.currentTimeMillis()}").apply { mkdirs() }
            startDarkirc(dbDir.absolutePath, DarkircTransport.NYM, NYM_PORT.toInt().toUShort(), callback)
            try {
                assertTrue(awaitDarkircRunning(), "darkirc never reached running state")
                assumeTrue("darkirc peers/DAG sync unavailable", awaitDarkircConnected())
                sendChatMessage("#nighthawk_nym", "nym_tester", "$token hello")
                assertTrue(latch.await(45, TimeUnit.SECONDS), "darkirc message not relayed back")
                assertTrue(isNymRunning(), "Nym tunnel went down while darkirc was running")
            } finally {
                stopDarkirc()
                dbDir.deleteRecursively()
            }
        } finally {
            stopNymProxy()
        }
    }

    /**
     * Android's `java.net` SOCKS client offers NO_AUTH and then fails RFC 1929
     * ("SOCKS : authentication failed"). The app tunnels with
     * [com.nighthawkapps.lib.android.network.util.Socks5AuthSocketFactory], which
     * offers only username/password. Mirror that handshake here.
     */
    private fun httpsStatusOverSocks(host: String): Int {
        val auth = checkNotNull(TransportNative.socksAuth()) { "Nym SOCKS credentials were not published" }
        val sock = java.net.Socket()
        sock.connect(InetSocketAddress("127.0.0.1", NYM_PORT), 20_000)
        sock.soTimeout = 60_000
        try {
            val out = sock.getOutputStream()
            val inp = java.io.DataInputStream(sock.getInputStream())
            out.write(byteArrayOf(0x05, 0x01, 0x02))
            out.flush()
            val greeting = ByteArray(2)
            inp.readFully(greeting)
            if (greeting[0] != 0x05.toByte() || greeting[1] != 0x02.toByte()) {
                fail("SOCKS greeting rejected method=${greeting[1].toInt() and 0xff}")
            }
            val user = auth.username.toByteArray(Charsets.UTF_8)
            val pass = auth.password.toByteArray(Charsets.UTF_8)
            val authReq = java.io.ByteArrayOutputStream()
            authReq.write(0x01)
            authReq.write(user.size)
            authReq.write(user)
            authReq.write(pass.size)
            authReq.write(pass)
            out.write(authReq.toByteArray())
            out.flush()
            val authReply = ByteArray(2)
            inp.readFully(authReply)
            if (authReply[1] != 0.toByte()) {
                fail("SOCKS RFC 1929 rejected")
            }
            val hostBytes = host.toByteArray(Charsets.UTF_8)
            val connect = java.io.ByteArrayOutputStream()
            connect.write(0x05)
            connect.write(0x01)
            connect.write(0x00)
            connect.write(0x03)
            connect.write(hostBytes.size)
            connect.write(hostBytes)
            connect.write(0x01)
            connect.write(0xBB)
            out.write(connect.toByteArray())
            out.flush()
            val header = ByteArray(4)
            inp.readFully(header)
            if (header[1] != 0.toByte()) {
                fail("SOCKS CONNECT failed reply=${header[1].toInt() and 0xff}")
            }
            when (header[3].toInt() and 0xff) {
                0x01 -> {
                    inp.readFully(ByteArray(6))
                }

                0x04 -> {
                    inp.readFully(ByteArray(18))
                }

                0x03 -> {
                    val n = inp.readUnsignedByte()
                    inp.readFully(ByteArray(n + 2))
                }
            }
            val factory =
                javax.net.ssl.SSLSocketFactory
                    .getDefault() as javax.net.ssl.SSLSocketFactory
            val ssl = factory.createSocket(sock, host, 443, true) as javax.net.ssl.SSLSocket
            ssl.startHandshake()
            val req = "GET / HTTP/1.1\r\nHost: $host\r\nConnection: close\r\n\r\n"
            ssl.outputStream.write(req.toByteArray())
            ssl.outputStream.flush()
            val status =
                ssl.inputStream
                    .bufferedReader()
                    .readLine()
                    .orEmpty()
            val code = status.split(" ").getOrNull(1)?.toIntOrNull() ?: -1
            ssl.close()
            return code
        } finally {
            runCatching { sock.close() }
        }
    }

    private fun awaitNym(timeoutMs: Long = 180_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (isNymRunning()) return true
            Thread.sleep(500)
        }
        return false
    }

    private fun awaitDarkircRunning(timeoutMs: Long = 90_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (darkircStatus() == "running") return true
            Thread.sleep(250)
        }
        return false
    }

    /** Sends are refused until the event graph has synced with real peers. */
    private fun awaitDarkircConnected(timeoutMs: Long = 300_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            when (darkircConnectionPhase()) {
                "connected" -> return true
                "failed" -> return false
            }
            Thread.sleep(1_000)
        }
        return false
    }

    private companion object {
        const val NYM_PORT = 19180
    }
}

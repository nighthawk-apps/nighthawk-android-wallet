package com.nighthawkapps.lib.android.sdk.wallet.rpc

import android.content.Context
import com.nighthawkapps.lib.android.sdk.net.TorOutboundSocks
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.io.Reader
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets.UTF_8

/**
 * darkfid TCP JSON-RPC: one request per line, terminated with CRLF (`write_to_stream` in upstream
 * [darkfi/src/rpc/common.rs](https://git.dark.fi/darkrenaissance/darkfi)).
 */
class DarkfidLineJsonRpcCaller(
    appContext: Context,
    endpoint: DarkfiEndpoint,
) : DarkfidJsonRpcCaller {
    private val applicationContext = appContext.applicationContext
    private val resolvedEndpoint = endpoint

    override suspend fun invoke(requestPayload: JSONObject): JSONObject =
        withContext(Dispatchers.IO) {
            if (resolvedEndpoint.isTls) {
                throw DarkfidRpcException(
                    method = "invoke",
                    message = "TLS-wrapped darkfid endpoints are not supported on this caller yet.",
                )
            }
            val host = resolvedEndpoint.host.trim()
            val port = resolvedEndpoint.port
            val proxy =
                TorOutboundSocks.proxyForOutboundTcpDestination(applicationContext, host)
            val bareSocket =
                when (proxy) {
                    null -> Socket(java.net.Proxy.NO_PROXY)
                    else -> Socket(proxy)
                }
            // SOCKS must see an unresolved name so the proxy does DNS. A resolved
            // InetSocketAddress looks the hostname up on clearnet first.
            val address =
                if (proxy == null) {
                    InetSocketAddress(host, port)
                } else {
                    InetSocketAddress.createUnresolved(host, port)
                }
            bareSocket.use { socket ->
                socket.soTimeout = CONNECT_AND_READ_TIMEOUT_MS
                socket.connect(
                    address,
                    CONNECT_AND_READ_TIMEOUT_MS,
                )
                // Do not close socket.getOutputStream() — on the JDK that closes the whole socket.
                val writer = socket.getOutputStream().bufferedWriter(UTF_8)
                writer.write(requestPayload.toString())
                writer.write(CRLF)
                writer.flush()
                val line =
                    socket.getInputStream().bufferedReader(UTF_8).use { reader ->
                        reader.readLineUpTo(MAX_RESPONSE_CHARS)
                    }
                        ?: throw DarkfidRpcException(
                            method = "invoke",
                            message = "empty JSON-RPC response from $host:$port",
                        )
                JSONObject(line.trim())
            }
        }

    companion object {
        private const val CONNECT_AND_READ_TIMEOUT_MS: Int = 30_000
        private const val MAX_RESPONSE_CHARS = 1 shl 20
        private const val CRLF = "\r\n"
    }
}

/** `readLine()` for a peer that may never end the line. */
internal fun Reader.readLineUpTo(maxChars: Int): String? {
    val line = StringBuilder()
    while (true) {
        val next = read()
        if (next == -1) return line.toString().ifEmpty { null }
        if (next == '\n'.code) return line.toString()
        if (line.length == maxChars) throw IOException("the answer is longer than $maxChars characters")
        line.append(next.toChar())
    }
}

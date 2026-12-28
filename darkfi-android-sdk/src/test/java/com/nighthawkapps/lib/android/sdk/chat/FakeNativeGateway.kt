package com.nighthawkapps.lib.android.sdk.chat

import android.content.Context
import com.nighthawkapps.lib.android.sdk.net.SocksAuthCredentials
import com.nighthawkapps.lib.uniffi.blackhawk.DarkircEventCallback
import com.nighthawkapps.lib.uniffi.blackhawk.DarkircTransport
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import java.util.concurrent.CopyOnWriteArrayList

/** A DarkIRC daemon that only remembers what it was told. */
internal class FakeNativeGateway : DarkircNativeGateway {
    var daemonStatus: String = "running"
    var phase: String = "connected"
    var sendHandler: (channel: String, nick: String, message: String) -> String = { _, _, _ -> "" }
    var resendHandler: (
        channel: String,
        nick: String,
        message: String,
        messageId: String,
    ) -> Unit = { _, _, _, _ -> }
    var retryDelaySecsHandler: (UInt) -> ULong? = { 60uL }
    var syncContactsCalls: Int = 0
    val sentCalls = mutableListOf<Triple<String, String, String>>()
    val resentCalls = mutableListOf<Pair<String, String>>()

    var nymPort: Int? = 9_061
    var statusAfterStart: String = "running"
    val startedTransports = CopyOnWriteArrayList<DarkircTransport>()

    @Volatile
    var callback: DarkircEventCallback? = null

    @Volatile
    var nymConnects = false

    @Volatile
    var login = SocksAuthCredentials("chat", "first")

    override suspend fun nymSocksPort(context: Context): Int? = if (nymConnects) awaitCancellation() else nymPort

    override fun proxyLogin() = login

    override fun configure(
        dagsCount: UInt,
        fastMode: Boolean,
    ) = Unit

    override fun start(
        datastorePath: String,
        transport: DarkircTransport,
        socksPort: UShort,
        callback: DarkircEventCallback,
    ) {
        startedTransports += transport
        this.callback = callback
        daemonStatus = statusAfterStart
    }

    @Volatile
    var stops = 0

    @Volatile
    var stopHangs = false

    override fun stop() {
        stops += 1
        if (!stopHangs) daemonStatus = "not_running"
    }

    override fun status(): String = daemonStatus

    override fun connectionPhase(): String = phase

    override fun sendMessage(
        channel: String,
        nick: String,
        message: String,
    ): String {
        sentCalls += Triple(channel, nick, message)
        return sendHandler(channel, nick, message)
    }

    override fun resendMessage(
        channel: String,
        nick: String,
        message: String,
        messageId: String,
    ) {
        resentCalls += channel to messageId
        resendHandler(channel, nick, message, messageId)
    }

    override fun retryDelaySecs(attempt: UInt): ULong? = retryDelaySecsHandler(attempt)

    override fun syncContactsToNative(context: Context) {
        syncContactsCalls += 1
    }

    override fun cancelReconnectWork(context: Context) = Unit

    override fun scheduleReconnectWork(context: Context) = Unit
}

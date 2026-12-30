package com.nighthawkapps.lib.android.sdk.chat

import android.app.Application
import com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork
import com.nighthawkapps.lib.android.sdk.net.SocksAuthCredentials
import com.nighthawkapps.lib.uniffi.blackhawk.DarkircTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Which network chat connects over, and when it moves to another one. */
@RunWith(RobolectricTestRunner::class)
class ChatNetworkTest {
    private val app: Application
        get() = RuntimeEnvironment.getApplication() as Application

    @get:Rule
    val storage = ChatStorageRule()

    private val queueStore get() = storage.queueStore

    /** Without a tap on "Continue without Nym" no chat server may ever see the phone's own address. */
    @Test
    fun chatConnectsDirectlyOnlyAfterTheUserChoosesIt() {
        val nymTunnelDown = FakeNativeGateway().apply { nymPort = null }
        val nymReachesNobody = FakeNativeGateway().apply { statusAfterStart = "failed" }
        for (gateway in listOf(nymTunnelDown, nymReachesNobody)) {
            gateway.daemonStatus = "not_running"
            gateway.phase = "waiting_for_peers"
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val controller = DarkfiChatController(scope, app, queueStore, gateway)
            try {
                controller.connectOrRetry()
                runBlocking { withTimeout(10_000L) { controller.canContinueWithoutNym.first { it } } }
                assertFalse(DarkircTransport.DIRECT in gateway.startedTransports)

                gateway.statusAfterStart = "running"
                controller.continueWithoutNym()
                val deadline = System.currentTimeMillis() + 10_000L
                while (DarkircTransport.DIRECT !in gateway.startedTransports && System.currentTimeMillis() < deadline) {
                    Thread.sleep(20L)
                }
                assertEquals(DarkircTransport.DIRECT, gateway.startedTransports.last())
                assertFalse(controller.canContinueWithoutNym.value)
            } finally {
                scope.cancel()
            }
        }
    }

    /** "Continue without Nym" is no answer to a question about Tor: a later switch to Tor must not connect directly. */
    @Test
    fun theDirectConnectionChosenOverNymEndsWhenTheUserPicksTor() {
        val gateway = FakeNativeGateway().apply { nymPort = null }
        gateway.daemonStatus = "not_running"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, queueStore, gateway)
        try {
            controller.connectOrRetry()
            runBlocking {
                withTimeout(20_000L) {
                    controller.canContinueWithoutNym.first { it }
                    controller.continueWithoutNym()
                    while (gateway.startedTransports.isEmpty()) delay(20L)
                    assertEquals(listOf(DarkircTransport.DIRECT), gateway.startedTransports.toList())
                    delay(500L)

                    // The daemon dies by itself, so nothing called stop() before the switch.
                    gateway.daemonStatus = "failed"
                    val preferences = DarkfiChatPreferences(app)
                    preferences.useEmbeddedTor = false
                    // AppTorCoordinator.ensureSocksReady probes 9050/9150 on 127.0.0.1; a non-loopback host
                    // keeps this unit test isolated from any Tor daemon running on the host machine.
                    preferences.socksHost = "tor.invalid"
                    preferences.socksPort = 1
                    preferences.privacyNetwork = PrivacyNetwork.Tor
                    controller.connectionState.first { it == DarkfiChatConnectionState.Error }
                    controller.restartIfNetworkChanged()

                    val torWasTried = setOf(ChatText.STATUS_WAITING_FOR_TOR, ChatText.STATUS_TOR_UNREACHABLE)
                    while (controller.diagnosticDetail.value !in torWasTried && gateway.startedTransports.size == 1) {
                        delay(20L)
                    }
                    assertTrue(controller.diagnosticDetail.value in torWasTried)
                }
            }
            assertEquals(listOf(DarkircTransport.DIRECT), gateway.startedTransports.toList())
        } finally {
            scope.cancel()
        }
    }

    /** Settings restarts the daemon with a stop inside. That stop must not cancel the restart. */
    @Test
    fun aRestartStartsTheDaemonAgainAndALaterStopEndsIt() {
        val gateway = FakeNativeGateway().apply { nymPort = 9_061 }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, queueStore, gateway)
        try {
            runBlocking { withTimeout(20_000L) { assertTrue(controller.restartDaemon()) } }
            assertEquals(1, gateway.startedTransports.size)
            controller.stop()
            assertEquals("not_running", gateway.daemonStatus)
        } finally {
            scope.cancel()
        }
    }

    /** The user closes chat while the restart still waits for the old daemon. */
    @Test
    fun aStopDuringARestartLeavesTheDaemonStopped() {
        val gateway = FakeNativeGateway().apply { daemonStatus = "not_running" }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, queueStore, gateway)
        try {
            controller.connectOrRetry()
            val deadline = System.currentTimeMillis() + 10_000L
            while (gateway.startedTransports.isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(20L)
            assertEquals(listOf(DarkircTransport.NYM), gateway.startedTransports.toList())
            Thread.sleep(500L)

            gateway.stopHangs = true
            val stopsBefore = gateway.stops
            DarkfiChatPreferences(app).apply {
                disableDirectConnection = false
                privacyNetwork = PrivacyNetwork.Direct
            }
            controller.restartIfNetworkChanged()
            while (gateway.stops == stopsBefore && System.currentTimeMillis() < deadline) Thread.sleep(20L)
            assertTrue(gateway.stops > stopsBefore)
            controller.stop()
            gateway.stopHangs = false
            gateway.daemonStatus = "not_running"
            Thread.sleep(1_500L)
            assertEquals(listOf(DarkircTransport.NYM), gateway.startedTransports.toList())
        } finally {
            scope.cancel()
        }
    }

    /** Nym can take minutes to connect. Another network chosen in that time counts at once. */
    @Test
    fun aNetworkChosenWhileNymStillConnectsIsUsed() {
        val gateway = FakeNativeGateway().apply { daemonStatus = "not_running" }
        gateway.nymConnects = true
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, queueStore, gateway)
        try {
            controller.connectOrRetry()
            runBlocking {
                withTimeout(10_000L) {
                    controller.diagnosticDetail.first { it == ChatText.STATUS_WAITING_FOR_NYM }
                    DarkfiChatPreferences(app).apply {
                        disableDirectConnection = false
                        privacyNetwork = PrivacyNetwork.Direct
                    }
                    controller.restartIfNetworkChanged()
                    while (gateway.startedTransports.isEmpty()) delay(20L)
                }
            }
            assertEquals(listOf(DarkircTransport.DIRECT), gateway.startedTransports.toList())
        } finally {
            scope.cancel()
        }
    }

    /** Picking the same network again gives its proxy a new password, which a running daemon never reads. */
    @Test
    fun chatRestartsWhenTheProxyHasANewPassword() {
        val gateway = FakeNativeGateway().apply { daemonStatus = "not_running" }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, queueStore, gateway)
        try {
            controller.connectOrRetry()
            runBlocking {
                withTimeout(10_000L) {
                    while (gateway.startedTransports.isEmpty()) delay(20L)
                    gateway.login = SocksAuthCredentials("chat", "second")
                    controller.restartIfNetworkChanged()
                    while (gateway.startedTransports.size < 2) delay(20L)
                }
            }
            assertEquals(listOf(DarkircTransport.NYM, DarkircTransport.NYM), gateway.startedTransports.toList())
        } finally {
            scope.cancel()
        }
    }

    /** Closing chat while it connects is no failure. */
    @Test
    fun aStopWhileNymConnectsShowsNoError() {
        val gateway = FakeNativeGateway().apply { daemonStatus = "not_running" }
        gateway.nymConnects = true
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, queueStore, gateway)
        try {
            controller.connectOrRetry()
            runBlocking {
                withTimeout(10_000L) { controller.diagnosticDetail.first { it == ChatText.STATUS_WAITING_FOR_NYM } }
            }
            controller.stop()
            Thread.sleep(500L)
            assertEquals(DarkfiChatConnectionState.Disconnected, controller.connectionState.value)
            assertEquals(null, controller.diagnosticDetail.value)
        } finally {
            scope.cancel()
        }
    }
}

package com.nighthawkapps.lib.android.sdk.chat

import android.app.Application
import com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork
import com.nighthawkapps.lib.uniffi.blackhawk.DarkircTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Closing chat after a restart sees the old daemon stopped must still prevent a new connection. */
@RunWith(RobolectricTestRunner::class)
class ChatRestartStopRaceTest {
    @get:Rule
    val storage = ChatStorageRule()

    private val app: Application
        get() = RuntimeEnvironment.getApplication() as Application

    private enum class Restart { Network, DirectFallback, Settings }

    private class PausingGateway(
        val fake: FakeNativeGateway,
    ) : DarkircNativeGateway by fake {
        val stopped = CountDownLatch(1)
        val reached = CountDownLatch(1)
        val release = CountDownLatch(1)
        val armed = AtomicBoolean(false)

        override fun stop() {
            fake.stop()
            stopped.countDown()
        }

        override fun status(): String {
            val status = fake.status()
            if (pauseBeforeReturning(status)) {
                reached.countDown()
                check(release.await(20, TimeUnit.SECONDS)) { "Paused restart was not released" }
            }
            return status
        }

        private fun pauseBeforeReturning(status: String): Boolean {
            if (status != "not_running" || !armed.get()) return false
            val awaitingDaemon =
                Thread.currentThread().stackTrace.any {
                    it.className == DarkfiChatController::class.java.name &&
                        it.methodName == "awaitDaemonNotRunning"
                }
            return awaitingDaemon && armed.compareAndSet(true, false)
        }
    }

    private fun controllerJob(
        controller: DarkfiChatController,
        name: String,
    ): Job? =
        DarkfiChatController::class.java
            .getDeclaredField(name)
            .apply { isAccessible = true }
            .get(controller) as Job?

    @Test
    fun networkRestartDoesNotStartAfterChatStops() = checkStop(Restart.Network)

    @Test
    fun directFallbackRestartDoesNotStartAfterChatStops() = checkStop(Restart.DirectFallback)

    @Test
    fun settingsRestartDoesNotStartAfterChatStops() = checkStop(Restart.Settings)

    private fun beginRestart(
        kind: Restart,
        controller: DarkfiChatController,
        scope: CoroutineScope,
    ): Job {
        if (kind == Restart.Settings) return scope.async { controller.restartDaemon() }
        DarkfiChatPreferences(app).apply {
            disableDirectConnection = false
            if (kind == Restart.Network) privacyNetwork = PrivacyNetwork.Direct
        }
        if (kind == Restart.Network) {
            controller.restartIfNetworkChanged()
        } else {
            controller.continueWithoutNym()
        }
        return checkNotNull(controllerJob(controller, "restartJob"))
    }

    private fun checkStop(kind: Restart) {
        val fake = FakeNativeGateway().apply { daemonStatus = "not_running" }
        val gateway = PausingGateway(fake)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, storage.queueStore, gateway)
        try {
            runBlocking {
                withTimeout(20_000L) {
                    if (kind == Restart.DirectFallback) fake.nymPort = null
                    controller.connectOrRetry()
                    controllerJob(controller, "connectJob")?.join()
                    if (kind == Restart.DirectFallback) controller.canContinueWithoutNym.first { it }
                    val before = if (kind == Restart.DirectFallback) emptyList() else listOf(DarkircTransport.NYM)
                    assertEquals(before, fake.startedTransports.toList())

                    fake.nymPort = 9_061
                    if (kind == Restart.DirectFallback) {
                        // Keep the daemon shutting down so the restart itself pauses in its wait.
                        fake.daemonStatus = "running"
                    }
                    fake.stopHangs = true
                    val restart = beginRestart(kind, controller, scope)
                    assertTrue(gateway.stopped.await(20, TimeUnit.SECONDS))
                    gateway.armed.set(true)
                    fake.daemonStatus = "not_running"
                    assertTrue(gateway.reached.await(20, TimeUnit.SECONDS))
                    assertTrue(restart.isActive)

                    fake.stopHangs = false
                    controller.stop()
                    gateway.release.countDown()
                    restart.join()
                    controllerJob(controller, "connectJob")?.join()

                    assertEquals(before, fake.startedTransports.toList())
                    assertEquals("not_running", fake.daemonStatus)
                    assertEquals(DarkfiChatConnectionState.Disconnected, controller.connectionState.value)

                    // Starting chat again after the stop must still connect.
                    fake.nymPort = 9_061
                    controller.connectOrRetry()
                    controllerJob(controller, "connectJob")?.join()
                    assertEquals(before.size + 1, fake.startedTransports.size)
                    assertEquals("running", fake.daemonStatus)
                }
            }
        } finally {
            gateway.release.countDown()
            scope.cancel()
        }
    }
}

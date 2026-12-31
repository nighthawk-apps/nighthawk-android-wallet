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

/** Stops that land before a restart has taken the launch lock, or before a Settings restart stops the daemon. */
@RunWith(RobolectricTestRunner::class)
class ChatRestartStopGapTest {
    @get:Rule
    val storage = ChatStorageRule()

    private val app: Application
        get() = RuntimeEnvironment.getApplication() as Application

    private fun controllerJob(
        controller: DarkfiChatController,
        name: String,
    ): Job? =
        DarkfiChatController::class.java
            .getDeclaredField(name)
            .apply { isAccessible = true }
            .get(controller) as Job?

    private class PausingGateway(
        val fake: FakeNativeGateway,
    ) : DarkircNativeGateway by fake {
        val statusReached = CountDownLatch(1)
        val statusRelease = CountDownLatch(1)
        val statusArmed = AtomicBoolean(false)

        val configureReached = CountDownLatch(1)
        val configureRelease = CountDownLatch(1)
        val configureArmed = AtomicBoolean(false)

        override fun status(): String {
            val status = fake.status()
            if (statusArmed.get() && fromRestartDecision() && statusArmed.compareAndSet(true, false)) {
                statusReached.countDown()
                check(statusRelease.await(20, TimeUnit.SECONDS)) { "Paused network-change decision was not released" }
            }
            return status
        }

        override fun configure(
            dagsCount: UInt,
            fastMode: Boolean,
        ) {
            fake.configure(dagsCount, fastMode)
            if (configureArmed.get() && fromSettingsRestart() && configureArmed.compareAndSet(true, false)) {
                configureReached.countDown()
                check(configureRelease.await(20, TimeUnit.SECONDS)) { "Paused Settings restart was not released" }
            }
        }

        private fun fromRestartDecision(): Boolean =
            Thread.currentThread().stackTrace.any {
                it.className == DarkfiChatController::class.java.name &&
                    it.methodName == "restartForNetworkChange"
            }

        private fun fromSettingsRestart(): Boolean =
            Thread.currentThread().stackTrace.any {
                it.className.startsWith(DarkfiChatController::class.java.name) &&
                    (it.methodName == "restartDaemon" || it.className.contains("restartDaemon"))
            }
    }

    /**
     * The network change has read that chat is running, then the user closes chat,
     * and only then does the restart take the launch lock.
     */
    @Test
    fun aStopBeforeTheNetworkChangeTakesTheLockLeavesTheDaemonStopped() {
        val fake = FakeNativeGateway().apply { daemonStatus = "not_running" }
        val gateway = PausingGateway(fake)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, storage.queueStore, gateway)
        val caller =
            Thread {
                controller.restartIfNetworkChanged()
            }
        try {
            runBlocking {
                withTimeout(20_000L) {
                    controller.connectOrRetry()
                    controllerJob(controller, "connectJob")?.join()
                    assertEquals(listOf(DarkircTransport.NYM), fake.startedTransports.toList())

                    DarkfiChatPreferences(app).apply {
                        disableDirectConnection = false
                        privacyNetwork = PrivacyNetwork.Direct
                    }
                    gateway.statusArmed.set(true)
                    caller.start()
                    assertTrue(gateway.statusReached.await(20, TimeUnit.SECONDS))

                    controller.stop()
                    gateway.statusRelease.countDown()
                    caller.join(20_000L)
                    controllerJob(controller, "restartJob")?.join()
                    controllerJob(controller, "connectJob")?.join()

                    assertEquals(listOf(DarkircTransport.NYM), fake.startedTransports.toList())
                    assertEquals("not_running", fake.daemonStatus)
                    assertEquals(DarkfiChatConnectionState.Disconnected, controller.connectionState.value)
                }
            }
        } finally {
            gateway.statusRelease.countDown()
            scope.cancel()
        }
    }

    /**
     * Settings starts a restart, the user closes chat and opens it again,
     * and only then does the old restart stop the daemon.
     */
    @Test
    fun aSettingsRestartDoesNotStopAConnectionStartedAfterAStop() {
        val fake = FakeNativeGateway().apply { daemonStatus = "not_running" }
        val gateway = PausingGateway(fake)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, storage.queueStore, gateway)
        try {
            runBlocking {
                withTimeout(20_000L) {
                    controller.connectOrRetry()
                    controllerJob(controller, "connectJob")?.join()
                    assertEquals(listOf(DarkircTransport.NYM), fake.startedTransports.toList())

                    gateway.configureArmed.set(true)
                    val restart = scope.async { controller.restartDaemon() }
                    assertTrue(gateway.configureReached.await(20, TimeUnit.SECONDS))

                    controller.stop()
                    controller.connectOrRetry()
                    controllerJob(controller, "connectJob")?.join()
                    assertEquals(2, fake.startedTransports.size)
                    assertEquals("running", fake.daemonStatus)

                    gateway.configureRelease.countDown()
                    restart.await()
                    controllerJob(controller, "connectJob")?.join()

                    assertEquals("running", fake.daemonStatus)
                    assertEquals(2, fake.startedTransports.size)
                }
            }
        } finally {
            gateway.configureRelease.countDown()
            scope.cancel()
        }
    }
}

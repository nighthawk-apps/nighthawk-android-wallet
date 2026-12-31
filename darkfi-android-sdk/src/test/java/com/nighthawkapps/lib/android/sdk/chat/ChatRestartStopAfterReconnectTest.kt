package com.nighthawkapps.lib.android.sdk.chat

import android.app.Application
import com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** A cancelled restart must not stop a connection the user started after closing chat. */
@RunWith(RobolectricTestRunner::class)
class ChatRestartStopAfterReconnectTest {
    @get:Rule
    val storage = ChatStorageRule()

    private val app: Application
        get() = RuntimeEnvironment.getApplication() as Application

    private enum class Restart { Network, DirectFallback }

    private fun controllerJob(
        controller: DarkfiChatController,
        name: String,
    ): Job? =
        DarkfiChatController::class.java
            .getDeclaredField(name)
            .apply { isAccessible = true }
            .get(controller) as Job?

    private fun launchLock(controller: DarkfiChatController): Any =
        checkNotNull(
            DarkfiChatController::class.java
                .getDeclaredField("connectLaunchLock")
                .apply { isAccessible = true }
                .get(controller),
        )

    private fun connectIsWaitingForLock(): Boolean =
        Thread.getAllStackTraces().any { (thread, stack) ->
            thread.state == Thread.State.BLOCKED &&
                stack.any {
                    it.className.startsWith(DarkfiChatController::class.java.name) &&
                        it.methodName == "startDaemon"
                }
        }

    private fun restartIsWaitingForLock(): Boolean =
        Thread.getAllStackTraces().any { (thread, stack) ->
            thread.state == Thread.State.BLOCKED &&
                stack.any {
                    it.className.startsWith(DarkfiChatController::class.java.name) &&
                        (
                            it.methodName == "stopDaemon" ||
                                it.methodName == "stopDaemonForRestart" ||
                                it.methodName == "stopAndAwait"
                        )
                }
        }

    @Test
    fun aNetworkRestartDoesNotStopAConnectionStartedAfterAStop() = checkReconnect(Restart.Network)

    @Test
    fun aDirectFallbackRestartDoesNotStopAConnectionStartedAfterAStop() = checkReconnect(Restart.DirectFallback)

    private fun awaitIoSaturated(ioBusy: AtomicInteger) {
        val busyDeadline = System.currentTimeMillis() + 10_000L
        var lastBusy = -1
        var stableSince = System.currentTimeMillis()
        while (System.currentTimeMillis() < busyDeadline) {
            val nowBusy = ioBusy.get()
            if (nowBusy != lastBusy) {
                lastBusy = nowBusy
                stableSince = System.currentTimeMillis()
            } else if (nowBusy > 0 && System.currentTimeMillis() - stableSince >= 300L) {
                break
            }
            Thread.sleep(10L)
        }
        assertTrue(ioBusy.get() > 0)
    }

    private fun beginRestart(
        kind: Restart,
        controller: DarkfiChatController,
        fake: FakeNativeGateway,
    ) {
        if (kind == Restart.Network) {
            DarkfiChatPreferences(app).apply {
                disableDirectConnection = false
                privacyNetwork = PrivacyNetwork.Direct
            }
            controller.restartIfNetworkChanged()
        } else {
            DarkfiChatPreferences(app).apply { disableDirectConnection = false }
            fake.nymPort = 9_061
            controller.continueWithoutNym()
        }
    }

    private fun saturateIo(
        scope: CoroutineScope,
        ioBusy: AtomicInteger,
        holdIo: CountDownLatch,
    ) {
        repeat(64) {
            scope.launch(Dispatchers.IO) {
                ioBusy.incrementAndGet()
                holdIo.await(30, TimeUnit.SECONDS)
            }
        }
        awaitIoSaturated(ioBusy)
    }

    private fun checkReconnect(kind: Restart) {
        val fake = FakeNativeGateway().apply { daemonStatus = "not_running" }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, storage.queueStore, fake)
        val holdIo = CountDownLatch(1)
        val ioBusy = AtomicInteger(0)
        val lock = launchLock(controller)
        try {
            runBlocking {
                withTimeout(30_000L) {
                    if (kind == Restart.DirectFallback) fake.nymPort = null
                    controller.connectOrRetry()
                    controllerJob(controller, "connectJob")?.join()
                    if (kind == Restart.DirectFallback) controller.canContinueWithoutNym.first { it }
                    val before = fake.startedTransports.toList()

                    saturateIo(scope, ioBusy, holdIo)
                    beginRestart(kind, controller, fake)
                    val restart = checkNotNull(controllerJob(controller, "restartJob"))

                    var stopsAfterExplicitStop = -1
                    var reconnect: Job? = null
                    synchronized(lock) {
                        holdIo.countDown()
                        val waitDeadline = System.currentTimeMillis() + 10_000L
                        while (!restartIsWaitingForLock() && System.currentTimeMillis() < waitDeadline) {
                            Thread.sleep(10L)
                        }
                        assertTrue("Restart did not block before stopping the daemon", restartIsWaitingForLock())

                        controller.stop()
                        fake.nymPort = 9_061
                        controller.connectOrRetry()
                        val startDeadline = System.currentTimeMillis() + 10_000L
                        while (!connectIsWaitingForLock() && System.currentTimeMillis() < startDeadline) {
                            Thread.sleep(10L)
                        }
                        assertTrue("Reconnect did not block before starting the daemon", connectIsWaitingForLock())
                        stopsAfterExplicitStop = fake.stops
                        reconnect = checkNotNull(controllerJob(controller, "connectJob"))
                    }

                    restart.join()
                    reconnect?.join()

                    // A stale restart can stop the daemon and start another one, leaving a running daemon.
                    assertEquals(
                        "A cancelled restart stopped the daemon again",
                        stopsAfterExplicitStop,
                        fake.stops,
                    )
                    assertSame(reconnect, controllerJob(controller, "connectJob"))
                    assertTrue("The user's reconnect was cancelled", reconnect?.isCancelled == false)
                    assertEquals("running", fake.daemonStatus)
                    assertEquals(before.size + 1, fake.startedTransports.size)
                }
            }
        } finally {
            holdIo.countDown()
            scope.cancel()
        }
    }
}

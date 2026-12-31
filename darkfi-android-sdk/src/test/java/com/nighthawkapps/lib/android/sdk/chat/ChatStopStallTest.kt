package com.nighthawkapps.lib.android.sdk.chat

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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

/** Closing chat must not wait for a peer nudge that is stuck inside a refresh of the running daemon. */
@RunWith(RobolectricTestRunner::class)
class ChatStopStallTest {
    @get:Rule
    val storage = ChatStorageRule()

    private val app: Application
        get() = RuntimeEnvironment.getApplication() as Application

    /** Blocks the phase read that decides whether to nudge, which happens before the nudge itself. */
    private class BlockingPhaseGateway(
        val fake: FakeNativeGateway,
    ) : DarkircNativeGateway by fake {
        val phaseReached = CountDownLatch(1)
        val phaseRelease = CountDownLatch(1)
        val armed = AtomicBoolean(false)

        override fun connectionPhase(): String {
            val phase = fake.connectionPhase()
            if (armed.get() && fromNudgeCheck() && armed.compareAndSet(true, false)) {
                phaseReached.countDown()
                check(phaseRelease.await(20, TimeUnit.SECONDS)) { "Blocked phase read was not released" }
            }
            return phase
        }

        private fun fromNudgeCheck(): Boolean =
            Thread.currentThread().stackTrace.any {
                it.className == DarkfiChatController::class.java.name &&
                    (it.methodName == "maybeNudgeStalledPeers" || it.methodName == "nudgeStalledPeersIfCurrent")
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

    /**
     * Chat is running and waiting for peers. A network check that keeps the same route refreshes
     * the daemon and nudges peers. That refresh is stuck, and the user closes chat.
     */
    @Test
    fun stopReturnsWhileARefreshNudgeIsBlocked() {
        val fake = FakeNativeGateway().apply { daemonStatus = "not_running" }
        val gateway = BlockingPhaseGateway(fake)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = DarkfiChatController(scope, app, storage.queueStore, gateway)
        val stopped = CountDownLatch(1)
        val stopper =
            Thread {
                controller.stop()
                stopped.countDown()
            }
        val refresher = Thread { controller.restartIfNetworkChanged() }
        try {
            runBlocking {
                withTimeout(40_000L) {
                    controller.connectOrRetry()
                    controllerJob(controller, "connectJob")?.join()
                    assertEquals(1, fake.startedTransports.size)
                    fake.phase = "waiting_for_peers"

                    gateway.armed.set(true)
                    refresher.start()
                    assertTrue(
                        "Refresh did not reach the nudge check",
                        gateway.phaseReached.await(10, TimeUnit.SECONDS),
                    )

                    stopper.start()
                    val returnedBeforeRelease = stopped.await(3, TimeUnit.SECONDS)
                    val startsWhileBlocked = fake.startedTransports.size
                    gateway.phaseRelease.countDown()
                    stopper.join(10_000L)
                    refresher.join(10_000L)
                    Thread.sleep(500L)

                    assertTrue("stop() waited for the blocked refresh", returnedBeforeRelease)
                    assertEquals(1, startsWhileBlocked)
                    assertEquals("not_running", fake.daemonStatus)
                    assertEquals(1, fake.startedTransports.size)
                    assertEquals(DarkfiChatConnectionState.Disconnected, controller.connectionState.value)
                }
            }
        } finally {
            gateway.phaseRelease.countDown()
            scope.cancel()
        }
    }
}

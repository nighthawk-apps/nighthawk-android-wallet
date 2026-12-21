package com.nighthawkapps.lib.android.sdk.chat

import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Drives the outgoing-queue worker's drain ([runHeadlessDrain]) the way the chat controller runs
 * it, with a fake daemon. Claims stand in for the controller's public `connectOrRetry()`,
 * `onAppResume()`, `restartIfNetworkChanged()` and `restartDaemon()`, which all claim first.
 */
class HeadlessDaemonOwnershipTest {
    private class FakeDaemon(
        var status: String? = "not_running",
        var phase: String = "stopped",
        /** Whether connect brings the daemon up with peers. */
        private val connectComesUp: Boolean = true,
        var drained: Boolean = true,
        var awaitingAck: Boolean = false,
        var foreground: Boolean = false,
        var call: Boolean = false,
        var keepAlive: Boolean = false,
        var connectInFlight: Boolean = false,
    ) : HeadlessDrainHost {
        var connects = 0
        var stops = 0
        var onDrain: () -> Unit = {}
        var onStop: () -> Unit = {}

        override fun daemonStatus(): String? = status

        override fun connectionPhase(): String = phase

        override fun connectInFlight(): Boolean = connectInFlight

        override fun connect() {
            connects++
            if (connectComesUp) {
                status = "running"
                phase = "connected"
            }
        }

        override suspend fun drainQueue(): Boolean {
            onDrain()
            return drained
        }

        override fun awaitingAck(): Boolean = awaitingAck

        override fun appInForeground(): Boolean = foreground

        override fun callInProgress(): Boolean = call

        override fun keepAliveServiceActive(): Boolean = keepAlive

        override fun stop() {
            stops++
            status = "not_running"
            phase = "stopped"
            onStop()
        }
    }

    private suspend fun HeadlessDaemonOwnership.drain(daemon: FakeDaemon) =
        runHeadlessDrain(host = daemon, timeoutMs = TIMEOUT_MS, ackWaitMs = ACK_WAIT_MS)

    @Test
    fun aDrainThatStartedDaemonStopsItInTheBackgroundOnceDrained() =
        runTest {
            val ownership = HeadlessDaemonOwnership()
            val daemon = FakeDaemon()
            assertTrue(ownership.drain(daemon))
            assertEquals(1, daemon.connects)
            assertEquals(1, daemon.stops)
            assertFalse(ownership.ownedByHeadlessDrain)
        }

    @Test
    fun aDaemonAlreadyUpForSomeoneElseIsNeverStopped() =
        runTest {
            // Studio phones, run 1: the callee was connected and waiting for a call when its
            // warm-up DM queued the worker. The worker stopped DarkIRC and the offer was missed.
            for (status in listOf("running", "starting")) {
                val ownership = HeadlessDaemonOwnership()
                val daemon = FakeDaemon(status = status, phase = "waiting_for_peers")
                assertTrue(status, ownership.drain(daemon))
                assertEquals(status, 0, daemon.stops)
            }
        }

    @Test
    fun aConnectFromTheTestDuringTheDrainKeepsTheDaemon() =
        runTest {
            // Studio phones, run 2: the worker started DarkIRC first, the test then connected to
            // it, and the worker stopped it under the test when its drain ended.
            val ownership = HeadlessDaemonOwnership()
            val daemon = FakeDaemon()
            daemon.onDrain = { ownership.claimedByOtherCaller() }
            assertTrue(ownership.drain(daemon))
            assertEquals(0, daemon.stops)
        }

    @Test
    fun openingTheAppDuringTheAckWaitKeepsTheDaemon() =
        runTest {
            val ownership = HeadlessDaemonOwnership()
            val daemon = FakeDaemon(awaitingAck = true)
            launch {
                delay(ACK_WAIT_MS / 2)
                // onAppResume(): the chat screen attaches, then the user locks the phone.
                ownership.claimedByOtherCaller()
            }
            assertFalse(ownership.drain(daemon))
            assertEquals(0, daemon.stops)
        }

    @Test
    fun theKeepAliveServiceACallOrTheForegroundKeepTheDaemon() =
        runTest {
            val cases =
                listOf(
                    "keep-alive" to FakeDaemon(keepAlive = true),
                    "call" to FakeDaemon(call = true),
                    "foreground" to FakeDaemon(foreground = true),
                )
            for ((name, daemon) in cases) {
                val ownership = HeadlessDaemonOwnership()
                ownership.drain(daemon)
                assertEquals(name, 0, daemon.stops)
            }
        }

    @Test
    fun aClaimThatLandsWhileTheStopRunsGetsChatBack() =
        runTest {
            val ownership = HeadlessDaemonOwnership()
            val daemon = FakeDaemon()
            daemon.onStop = { ownership.claimedByOtherCaller() }
            ownership.drain(daemon)
            assertEquals(1, daemon.stops)
            assertEquals(2, daemon.connects)
            assertEquals("running", daemon.status)
        }

    @Test
    fun aConnectAlreadyInFlightOrAnUnreadableStatusBelongsToSomeoneElse() =
        runTest {
            val inFlight = FakeDaemon(connectInFlight = true)
            HeadlessDaemonOwnership().drain(inFlight)
            assertEquals(0, inFlight.stops)

            val unreadable = FakeDaemon(status = null)
            HeadlessDaemonOwnership().drain(unreadable)
            assertEquals(0, unreadable.stops)
        }

    @Test
    fun aDaemonLeftUpForARetryIsStoppedByTheNextDrainUnlessSomeoneConnected() =
        runTest {
            val ownership = HeadlessDaemonOwnership()
            // First run: the queue does not drain, so the daemon stays up for the retry.
            val daemon = FakeDaemon(drained = false)
            assertFalse(ownership.drain(daemon))
            assertEquals(0, daemon.stops)
            assertTrue(ownership.ownedByHeadlessDrain)
            // The retry finds it running; it is still the worker's, so the drained retry stops it.
            daemon.drained = true
            assertTrue(ownership.drain(daemon))
            assertEquals(1, daemon.stops)

            val claimed = HeadlessDaemonOwnership()
            val other = FakeDaemon(drained = false)
            claimed.drain(other)
            claimed.claimedByOtherCaller()
            other.drained = true
            claimed.drain(other)
            assertEquals(0, other.stops)
        }

    @Test
    fun aDaemonThatNeverComesUpTimesOutAndIsNotStoppedUndrained() =
        runTest {
            val ownership = HeadlessDaemonOwnership()
            val daemon = FakeDaemon(connectComesUp = false, drained = false)
            assertFalse(ownership.drain(daemon))
            assertEquals(1, daemon.connects)
            assertEquals(0, daemon.stops)
        }

    @Test
    fun claimLandingAfterSnapshotPreventsHeadlessOwnership() =
        runTest {
            val ownership = HeadlessDaemonOwnership()
            val token = ownership.claimToken()
            // Another caller claims ownership between daemonStatus() and headlessDrainConnecting().
            ownership.claimedByOtherCaller()
            ownership.headlessDrainConnecting(
                daemonStatus = "not_running",
                otherConnectInFlight = false,
                claimToken = token,
                appInForeground = false,
            )
            assertFalse(ownership.ownedByHeadlessDrain)

            // Foreground app also prevents headless drain from taking ownership.
            val fg = HeadlessDaemonOwnership()
            val fgToken = fg.claimToken()
            fg.headlessDrainConnecting(
                daemonStatus = "not_running",
                otherConnectInFlight = false,
                claimToken = fgToken,
                appInForeground = true,
            )
            assertFalse(fg.ownedByHeadlessDrain)
        }

    private companion object {
        const val TIMEOUT_MS = 60_000L
        const val ACK_WAIT_MS = 20_000L
    }
}

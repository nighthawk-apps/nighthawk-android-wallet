package com.nighthawkapps.lib.android.sdk.nym

import com.nighthawkapps.lib.android.sdk.tor.TorBootstrapUiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NymConnectorTest {
    private class FakeProxy(
        var status: String = "stopped",
        var canStart: Boolean = true,
        val onStart: (Int) -> String,
    ) : NymProxy {
        var starts = 0

        override fun start(): Boolean {
            starts++
            status = onStart(starts)
            return canStart
        }

        override fun status(): String = status
    }

    private val reported = mutableListOf<TorBootstrapUiState>()
    private var wanted = true
    private var foreground = true

    private fun TestScope.follow(proxy: NymProxy) =
        backgroundScope.launch {
            NymConnector(proxy, { wanted }, { foreground }) { if (reported.lastOrNull() != it) reported += it }.run()
        }

    @Test
    fun oneFailureIsRetriedBeforeTheUserIsTold() =
        runTest {
            val proxy = FakeProxy { if (it == 1) "failed" else "bootstrapping" }
            val job = follow(proxy)
            advanceTimeBy(5_000)
            assertEquals(listOf(TorBootstrapUiState.Bootstrapping), reported)
            proxy.status = "connected"
            advanceTimeBy(1_000)
            assertEquals(listOf(TorBootstrapUiState.Bootstrapping, TorBootstrapUiState.Ready), reported)
            assertEquals(2, proxy.starts)
            assertTrue(job.isCompleted)
        }

    @Test
    fun aFailureEndsByItselfOnceNymConnects() =
        runTest {
            val proxy = FakeProxy { if (it < 4) "failed" else "connected" }
            follow(proxy)
            advanceTimeBy(5_000)
            assertEquals(TorBootstrapUiState.Failed, reported.last())
            advanceTimeBy(30_000)
            assertEquals(TorBootstrapUiState.Ready, reported.last())
            assertEquals(4, proxy.starts)
        }

    @Test
    fun aTunnelThatComesUpAfterTwoMinutesIsNoticed() =
        runTest {
            val proxy = FakeProxy { "bootstrapping" }
            follow(proxy)
            advanceTimeBy(NymConnector.SLOW_MS - 1_000)
            assertEquals(TorBootstrapUiState.Bootstrapping, reported.last())
            advanceTimeBy(2_000)
            assertEquals(TorBootstrapUiState.Failed, reported.last())
            proxy.status = "connected"
            advanceTimeBy(1_000)
            assertEquals(TorBootstrapUiState.Ready, reported.last())
            assertEquals("Rust was still trying", 1, proxy.starts)
        }

    @Test
    fun aProxyThatCannotStartFailsAtOnce() =
        runTest {
            follow(FakeProxy(canStart = false) { "stopped" })
            runCurrent()
            assertEquals(listOf(TorBootstrapUiState.Failed), reported)
        }

    /** Rust refuses a start while the proxy before it is still stopping. */
    @Test
    fun aRefusedStartIsTriedAgainBeforeTheUserIsTold() =
        runTest {
            follow(FakeProxy { if (it == 1) "stopped" else "connected" })
            advanceTimeBy(5_000)
            assertEquals(listOf(TorBootstrapUiState.Bootstrapping, TorBootstrapUiState.Ready), reported)
        }

    @Test
    fun aFailedStartIsRarelyRepeatedInTheBackground() =
        runTest {
            foreground = false
            val proxy = FakeProxy { "failed" }
            follow(proxy)
            advanceTimeBy(240_000)
            assertEquals(2, proxy.starts)
            advanceTimeBy(120_000)
            assertEquals(3, proxy.starts)
        }

    @Test
    fun anotherNetworkEndsTheWaitAndDoesNotRestartNym() =
        runTest {
            val proxy = FakeProxy { "bootstrapping" }
            val job = follow(proxy)
            advanceTimeBy(2_000)
            wanted = false
            proxy.status = "stopped"
            advanceTimeBy(20_000)
            assertEquals(TorBootstrapUiState.Disabled, reported.last())
            assertEquals(1, proxy.starts)
            assertFalse(job.isActive)
        }
}

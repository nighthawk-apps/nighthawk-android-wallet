package com.nighthawkapps.lib.android.ui.design.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlowSyncStreamTest {
    @Test
    fun downloadSpikeLeadsPedersenAndTrialHasNoOmr() {
        val sampler = FlowStreamSampler()
        sampler.ingest(0, unifomr = false, statusMessage = "", nowMs = 0.0)
        val burst = sampler.ingest(10, unifomr = false, statusMessage = "trial", nowMs = 1000.0)
        val last = burst.last()
        assertTrue(last.download > 0.9f)
        assertTrue(last.pedersen > 0f)
        assertEquals(0f, last.unifomr, 0.001f)

        val trailing = sampler.ingest(10, unifomr = false, statusMessage = "trial", nowMs = 2000.0).last()
        assertTrue(trailing.download < 0.05f)
        assertTrue(trailing.pedersen > 0f)
    }

    @Test
    fun unifomrTakesTheLargerLowerShare() {
        val sampler = FlowStreamSampler()
        sampler.ingest(0, unifomr = true, statusMessage = "UnifOMR 2/2", nowMs = 0.0)
        val last =
            sampler
                .ingest(
                    4,
                    unifomr = true,
                    statusMessage = "UnifOMR 2/2 digest",
                    nowMs = 1000.0,
                ).last()
        assertTrue(last.unifomr > last.pedersen)
        assertEquals(0.0, FlowStreamSampler.omrWeight(false, "UnifOMR"), 0.001)
    }

    @Test
    fun startupFlightFillsLightlyBeforeAnyProgressAndNeverFakesWork() {
        val sampler = FlowStreamSampler()
        val first = sampler.ingest(500, unifomr = false, statusMessage = "", nowMs = 0.0, startupFlight = true).last()
        assertTrue(first.download > 0f)
        assertTrue(first.download <= 0.5f)
        assertEquals(0f, first.pedersen + first.unifomr, 0.001f)

        val levels =
            (1..4).map { step ->
                sampler
                    .ingest(500, unifomr = false, statusMessage = "", nowMs = step * 1000.0, startupFlight = true)
                    .last()
                    .download
            }
        assertTrue("flight should step, not sit flat", levels.toSet().size > 1)
        assertTrue(levels.all { it > 0f && it <= 0.5f })
        assertTrue(sampler.inStartupFlight)
    }

    @Test
    fun firstRealProgressEndsStartupFlight() {
        val sampler = FlowStreamSampler()
        sampler.ingest(100, unifomr = false, statusMessage = "", nowMs = 0.0, startupFlight = true)
        val moved = sampler.ingest(110, unifomr = false, statusMessage = "", nowMs = 1000.0, startupFlight = true).last()
        assertFalse(sampler.inStartupFlight)
        assertTrue(moved.download > 0.9f)
        assertTrue(moved.pedersen > 0f)

        // A stall after real progress shows the real (zero) download rate, not flight.
        val stalled = sampler.ingest(110, unifomr = false, statusMessage = "", nowMs = 2000.0, startupFlight = true).last()
        assertTrue(stalled.download < 0.05f)

        sampler.reset()
        assertTrue(sampler.inStartupFlight)
    }

    @Test
    fun withoutStartupFlightIdleStripStaysEmpty() {
        val sampler = FlowStreamSampler()
        sampler.ingest(0, unifomr = false, statusMessage = "", nowMs = 0.0)
        val last = sampler.ingest(0, unifomr = false, statusMessage = "", nowMs = 1000.0).last()
        assertEquals(0f, last.download, 0.001f)
    }
}

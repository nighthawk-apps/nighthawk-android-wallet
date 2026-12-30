package com.nighthawkapps.lib.android.ui.design.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlowSyncStreamTest {
    @Test
    fun downloadBurstFillsNetworkAndWorkRowsTrailIt() {
        val sampler = FlowStreamSampler()
        sampler.ingest(0, unifomr = false, statusMessage = "", nowMs = 0.0)
        val burst = sampler.ingest(10, unifomr = false, statusMessage = "trial", nowMs = 1000.0)
        assertTrue(burst.rows.getValue(FlowRowName.Network).level > 0.9f)
        assertTrue(burst.rows.getValue(FlowRowName.Decrypt).level > 0f)
        assertTrue(burst.rows.getValue(FlowRowName.Tree).level > 0f)
        assertEquals(0f, burst.rows.getValue(FlowRowName.Omr).level, 0.001f)
        assertNull(burst.flight)

        // Within the hold the wave keeps flowing at the measured rate.
        val held = sampler.ingest(10, unifomr = false, statusMessage = "trial", nowMs = 2000.0)
        assertTrue(held.rows.getValue(FlowRowName.Network).level > 0.9f)

        val after = sampler.ingest(10, unifomr = false, statusMessage = "trial", nowMs = 3000.0)
        assertTrue(after.rows.getValue(FlowRowName.Network).level < 0.05f)
        assertTrue("peak stays tinted", after.rows.getValue(FlowRowName.Network).peak > 0.9f)
        assertTrue("hashing keeps draining", after.rows.getValue(FlowRowName.Tree).level > 0f)

        (4..7).forEach { sampler.ingest(10, unifomr = false, statusMessage = "trial", nowMs = it * 1000.0) }
        val settled = sampler.ingest(10, unifomr = false, statusMessage = "trial", nowMs = 8000.0)
        assertEquals(0f, settled.rows.getValue(FlowRowName.Network).peak, 0.001f)
    }

    @Test
    fun unifomrSyncLightsTheOmrRow() {
        val sampler = FlowStreamSampler()
        sampler.ingest(0, unifomr = true, statusMessage = "UnifOMR 2/2", nowMs = 0.0)
        val grid = sampler.ingest(4, unifomr = true, statusMessage = "UnifOMR 2/2 digest", nowMs = 1000.0)
        assertTrue(grid.rows.getValue(FlowRowName.Omr).level > 0f)
        assertEquals(0.0, FlowStreamSampler.omrWeight(false, "UnifOMR"), 0.001)
        assertEquals(0.75, FlowStreamSampler.omrWeight(true, "Fetching compact PIR"), 0.001)
        assertEquals(0.75, FlowStreamSampler.omrWeight(true, "Uploading session key"), 0.001)
    }

    @Test
    fun startupScanStepsWithoutFakingWorkAndEndsOnProgress() {
        val sampler = FlowStreamSampler()
        val first = sampler.ingest(500, unifomr = false, statusMessage = "", nowMs = 0.0, startupFlight = true)
        assertNotNull(first.flight)
        FlowRowName.entries.forEach { assertEquals(0f, first.rows.getValue(it).level, 0.001f) }
        val positions =
            (1..4).map {
                sampler
                    .ingest(500, unifomr = false, statusMessage = "", nowMs = it * 1000.0, startupFlight = true)
                    .flight
            }
        assertTrue("scan should step", positions.toSet().size > 1)
        assertTrue(sampler.inStartupFlight)

        val moved = sampler.ingest(510, unifomr = false, statusMessage = "", nowMs = 5000.0, startupFlight = true)
        assertFalse(sampler.inStartupFlight)
        assertNull(moved.flight)
        assertTrue(moved.rows.getValue(FlowRowName.Network).level > 0.9f)
        sampler.reset()
        assertTrue(sampler.inStartupFlight)
    }

    @Test
    fun rebaseKeepsTheScanAcrossTheFirstSnapshot() {
        val sampler = FlowStreamSampler()
        sampler.ingest(0, unifomr = false, statusMessage = "", nowMs = 0.0, startupFlight = true)
        sampler.rebase(1_500_000, 1500.0)
        val handed =
            sampler.ingest(1_500_000, unifomr = false, statusMessage = "", nowMs = 2000.0, startupFlight = true)
        assertTrue(sampler.inStartupFlight)
        assertNotNull(handed.flight)
    }

    @Test
    fun idleWithoutScanStaysEmpty() {
        val sampler = FlowStreamSampler()
        sampler.ingest(0, unifomr = false, statusMessage = "", nowMs = 0.0)
        val idle = sampler.ingest(0, unifomr = false, statusMessage = "", nowMs = 1000.0)
        FlowRowName.entries.forEach {
            assertEquals(0f, idle.rows.getValue(it).level, 0.001f)
            assertEquals(0f, idle.rows.getValue(it).peak, 0.001f)
        }
    }

    @Test
    fun timelineColumnsScaleEachHalfToItsPeakAndRatesAverage() {
        val sampler = FlowStreamSampler()
        sampler.ingest(0, unifomr = false, statusMessage = "", nowMs = 0.0)
        sampler.ingest(10, unifomr = false, statusMessage = "trial", nowMs = 1000.0)
        sampler.ingest(15, unifomr = false, statusMessage = "trial", nowMs = 2000.0)
        val columns = sampler.columns()
        assertEquals(FLOW_WINDOW, columns.size)
        // The 10-block burst is the network peak; the 5-block second is half of it.
        assertEquals(1f, columns[FLOW_WINDOW - 2].first, 0.001f)
        assertEquals(0.5f, columns[FLOW_WINDOW - 1].first, 0.001f)
        assertTrue(columns.all { it.first in 0f..1f && it.second in 0f..1f })
        // Header rate: the mean of the last FLOW_PEAK_HOLD seconds (0, 10 and 5 blocks).
        assertEquals(15 * 768.0 / FLOW_PEAK_HOLD, sampler.recentRates().network, 1.0)
    }

    @Test
    fun workFlowsDuringTheHoldThenPausesAndKeepsTheRateHonest() {
        val sampler = FlowStreamSampler()
        sampler.ingest(0, unifomr = false, statusMessage = "", nowMs = 0.0)
        sampler.ingest(4, unifomr = false, statusMessage = "", nowMs = 1000.0)
        val burstRate = 4 * 768.0 / 1.0
        // Every 100 ms column inside the hold carries the measured rate.
        var t = 1000.0
        repeat(5) {
            t += FLOW_COLUMN_MS
            val before = sampler.advances
            sampler.ingest(4, unifomr = false, statusMessage = "", nowMs = t)
            assertEquals(before + 1, sampler.advances)
        }
        assertEquals(burstRate, sampler.recentRates().network, 1.0)
        // Past the hold it drains the work backlog, then stops adding columns.
        while (true) {
            t += FLOW_COLUMN_MS
            val before = sampler.advances
            sampler.ingest(4, unifomr = false, statusMessage = "", nowMs = t)
            if (sampler.advances == before) break
        }
        val paused = sampler.advances
        repeat(10) {
            t += FLOW_COLUMN_MS
            sampler.ingest(4, unifomr = false, statusMessage = "", nowMs = t)
        }
        assertEquals("idle samples add no columns", paused, sampler.advances)
        // The next move is measured over the whole time since the last one.
        t += FLOW_COLUMN_MS
        sampler.ingest(8, unifomr = false, statusMessage = "", nowMs = t)
        assertEquals(paused + 1, sampler.advances)
        val expected = 4 * 768.0 / ((t - 1000.0) / 1000.0)
        assertEquals(expected / FLOW_PEAK_HOLD, sampler.recentRates().network, 1.0)
    }
}

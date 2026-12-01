package com.nighthawkapps.lib.android.ui.design.component

import org.junit.Assert.assertEquals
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
}

package com.nighthawkapps.lib.android.sdk.mesh

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MeshPowerPolicyTest {
    @Test
    fun aloneInTheForegroundTheScanHardlyPauses() {
        val d =
            MeshPowerPolicy.scanDuty(
                foreground = true,
                hasPeers = false,
                charging = false,
                gatewayArmed = false,
            )
        assertTrue(d.scanOffMs * 100 < d.scanOnMs)
        // Android turns a scan that never restarts into an opportunistic one.
        assertFalse(d.isContinuous)
    }

    @Test
    fun foregroundBalancedDuty() {
        val d =
            MeshPowerPolicy.scanDuty(
                foreground = true,
                hasPeers = true,
                charging = false,
                gatewayArmed = false,
            )
        assertEquals(8_000, d.scanOnMs)
        assertEquals(2_000, d.scanOffMs)
        assertFalse(d.isContinuous)
    }

    @Test
    fun backgroundAloneIsSparse() {
        val d =
            MeshPowerPolicy.scanDuty(
                foreground = false,
                hasPeers = false,
                charging = false,
                gatewayArmed = false,
            )
        assertEquals(1_000, d.scanOnMs)
        assertEquals(59_000, d.scanOffMs)
    }

    @Test
    fun chargingGatewayIsContinuous() {
        val d =
            MeshPowerPolicy.scanDuty(
                foreground = false,
                hasPeers = false,
                charging = true,
                gatewayArmed = true,
            )
        assertTrue(d.isContinuous)
    }

    @Test
    fun gatewayNeedsChargingAndUnmetered() {
        assertFalse(MeshPowerPolicy.gatewayReady(true, true, false, true))
        assertFalse(MeshPowerPolicy.gatewayReady(true, true, true, false))
        assertTrue(MeshPowerPolicy.gatewayReady(true, true, true, true))
    }

    @Test
    fun cannotStartFgsFromBackground() {
        assertFalse(MeshPowerPolicy.mayStartForegroundServiceFromBackground)
    }

    @Test
    fun unifomrBulkIsForegroundOnly() {
        assertFalse(MeshPowerPolicy.mayStartUnifOmrBulk(foreground = false, gatewayReady = true))
        assertTrue(MeshPowerPolicy.mayStartUnifOmrBulk(foreground = true, gatewayReady = true))
        assertFalse(
            MeshPowerPolicy.mayStartUnifOmrBulk(
                foreground = true,
                gatewayReady = true,
                fromBackgroundWorker = true,
            ),
        )
    }

    @Test
    fun alwaysOnOffStopsBackgroundScan() {
        val d =
            MeshPowerPolicy.scanDuty(
                foreground = false,
                hasPeers = false,
                charging = false,
                gatewayArmed = false,
                alwaysOn = false,
            )
        assertEquals(0, d.scanOnMs)
    }

    @Test
    fun backgroundAlwaysOnIsSparseNotStopped() {
        val d =
            MeshPowerPolicy.scanDuty(
                foreground = false,
                hasPeers = false,
                charging = false,
                gatewayArmed = false,
                alwaysOn = true,
            )
        assertEquals(1_000, d.scanOnMs)
        assertEquals(59_000, d.scanOffMs)
    }

    @Test
    fun lwdCtrlOriginateIsForegroundOnly() {
        assertFalse(MeshPowerPolicy.mayOriginateLwdCtrl(foreground = false))
        assertTrue(MeshPowerPolicy.mayOriginateLwdCtrl(foreground = true))
    }

    @Test
    fun sameDutyDoesNotRestartARunningOrRecoveringScan() {
        val always = MeshScanDuty(scanOnMs = Long.MAX_VALUE, scanOffMs = 0)
        val sparse = MeshScanDuty(scanOnMs = 1_000, scanOffMs = 29_000)
        // Continuous scan already running, nothing changed: keep it.
        assertTrue(MeshPowerPolicy.keepsCurrentScan(always, always, false, scanning = true, restartPending = false))
        // A pending recovery restart is kept even when the scan is stopped.
        assertTrue(MeshPowerPolicy.keepsCurrentScan(sparse, sparse, false, scanning = false, restartPending = true))
        // A sparse duty cycles on its own timers, so it is re-applied.
        assertFalse(MeshPowerPolicy.keepsCurrentScan(sparse, sparse, false, scanning = true, restartPending = false))
        // A changed duty or foreground state always restarts.
        assertFalse(MeshPowerPolicy.keepsCurrentScan(always, sparse, false, scanning = true, restartPending = true))
        assertFalse(MeshPowerPolicy.keepsCurrentScan(always, always, true, scanning = true, restartPending = true))
    }
}

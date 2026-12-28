package com.nighthawkapps.lib.android.sdk.mesh

/**
 * Scan duty cycle for the mesh radio.
 */
data class MeshScanDuty(
    val scanOnMs: Long,
    val scanOffMs: Long,
) {
    val isContinuous: Boolean get() = scanOffMs == 0L
}

object MeshPowerPolicy {
    const val mayStartForegroundServiceFromBackground: Boolean = false

    private const val FOREGROUND_SCAN_ON_MS: Long = 8_000L
    private const val FOREGROUND_SCAN_OFF_MS: Long = 2_000L

    // Alone in the foreground the scan hardly pauses, because a phone in the background advertises
    // so rarely that a pause misses it. Android slows down a scan that runs for too long, so it
    // still starts over now and then.
    private const val SOLO_SCAN_ON_MS: Long = 120_000L
    private const val SOLO_SCAN_OFF_MS: Long = 500L
    private const val PEER_SCAN_ON_MS: Long = 1_000L
    private const val PEER_SCAN_OFF_MS: Long = 29_000L
    private const val IDLE_SCAN_ON_MS: Long = 1_000L
    private const val IDLE_SCAN_OFF_MS: Long = 59_000L

    fun scanDuty(
        foreground: Boolean,
        hasPeers: Boolean,
        charging: Boolean,
        gatewayArmed: Boolean,
        alwaysOn: Boolean = true,
    ): MeshScanDuty {
        val forced = forcedDuty(charging, gatewayArmed, alwaysOn, foreground)
        if (forced != null) return forced
        return routineDuty(foreground, hasPeers)
    }

    fun gatewayReady(
        meshOn: Boolean,
        gatewayOptIn: Boolean,
        charging: Boolean,
        unmetered: Boolean,
    ): Boolean = meshOn && gatewayOptIn && charging && unmetered

    fun mayStartUnifOmrBulk(
        foreground: Boolean,
        gatewayReady: Boolean,
        fromBackgroundWorker: Boolean = false,
    ): Boolean = foreground && gatewayReady && !fromBackgroundWorker

    fun mayOriginateLwdCtrl(foreground: Boolean): Boolean = foreground

    /**
     * True when re-applying [duty] would only stop and restart the scan: the duty and the
     * foreground state are unchanged, and a scan is already running continuously or a recovery
     * restart is pending. That churn (e.g. on battery broadcasts) triggers
     * SCAN_FAILED_SCANNING_TOO_FREQUENTLY or cuts a recovery backoff short.
     */
    fun keepsCurrentScan(
        duty: MeshScanDuty,
        lastDuty: MeshScanDuty?,
        foregroundChanged: Boolean,
        scanning: Boolean,
        restartPending: Boolean,
    ): Boolean {
        val unchanged = duty == lastDuty && !foregroundChanged
        return unchanged && (restartPending || (scanning && duty.isContinuous))
    }

    private fun forcedDuty(
        charging: Boolean,
        gatewayArmed: Boolean,
        alwaysOn: Boolean,
        foreground: Boolean,
    ): MeshScanDuty? {
        if (charging && gatewayArmed) {
            return MeshScanDuty(scanOnMs = Long.MAX_VALUE, scanOffMs = 0)
        }
        return pausedDuty(alwaysOn, foreground)
    }

    private fun pausedDuty(
        alwaysOn: Boolean,
        foreground: Boolean,
    ): MeshScanDuty? {
        if (alwaysOn || foreground) return null
        return MeshScanDuty(scanOnMs = 0, scanOffMs = Long.MAX_VALUE)
    }

    private fun routineDuty(
        foreground: Boolean,
        hasPeers: Boolean,
    ): MeshScanDuty =
        when {
            foreground && !hasPeers -> MeshScanDuty(SOLO_SCAN_ON_MS, SOLO_SCAN_OFF_MS)
            foreground -> MeshScanDuty(FOREGROUND_SCAN_ON_MS, FOREGROUND_SCAN_OFF_MS)
            hasPeers -> MeshScanDuty(PEER_SCAN_ON_MS, PEER_SCAN_OFF_MS)
            else -> MeshScanDuty(IDLE_SCAN_ON_MS, IDLE_SCAN_OFF_MS)
        }
}

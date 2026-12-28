package com.nighthawkapps.lib.android.sdk.mesh

/**
 * BLE scan-failure policy. Android keeps a scanner registration after
 * [android.bluetooth.le.ScanCallback.onScanFailed], so the next start reports
 * already-started unless that registration is stopped first. Feature-unsupported
 * is permanent. Other codes retry with a capped backoff.
 *
 * Adapted from BitChat's scan recovery. GATT UUIDs and packet bytes stay Nighthawk.
 */
internal object MeshScanRecovery {
    const val ALREADY_STARTED: Int = 1
    const val REGISTRATION_FAILED: Int = 2
    const val INTERNAL_ERROR: Int = 3
    const val FEATURE_UNSUPPORTED: Int = 4
    const val OUT_OF_HARDWARE_RESOURCES: Int = 5
    const val SCANNING_TOO_FREQUENTLY: Int = 6

    const val BASE_MS: Long = 3_000L
    const val MAX_MS: Long = 30_000L
    private const val HARDWARE_RESOURCE_MULTIPLIER: Int = 3
    private const val THROTTLED_BASE_MS: Long = 10_000L

    /** `AdvertiseCallback.ADVERTISE_FAILED_*`: these two do not go away. */
    private const val ADVERTISE_DATA_TOO_LARGE: Int = 1
    private const val ADVERTISE_FEATURE_UNSUPPORTED: Int = 5

    fun shouldRetry(errorCode: Int): Boolean = errorCode != FEATURE_UNSUPPORTED

    fun shouldRetryAdvertising(errorCode: Int): Boolean =
        errorCode != ADVERTISE_DATA_TOO_LARGE && errorCode != ADVERTISE_FEATURE_UNSUPPORTED

    fun delayMs(
        errorCode: Int,
        attempt: Int,
    ): Long {
        val base =
            when (errorCode) {
                OUT_OF_HARDWARE_RESOURCES -> BASE_MS * HARDWARE_RESOURCE_MULTIPLIER
                SCANNING_TOO_FREQUENTLY -> THROTTLED_BASE_MS
                else -> BASE_MS
            }
        return (base * attempt.coerceAtLeast(1)).coerceAtMost(MAX_MS)
    }
}

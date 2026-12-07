package com.nighthawkapps.lib.android.sdk.wallet

private const val CHECKPOINT_INTERVAL = 1_000L

/**
 * Birthday for a freshly created wallet: the greatest multiple of 1000 strictly
 * below the lightwalletd [tip]. `0` only when the tip is at or below 1000.
 *
 * Same rule as blackhawk `checkpoint_birthday` and Moonshine. Checkpoints are
 * published every 1000 blocks, so sync restores from one at or below this height.
 */
fun checkpointBirthday(tip: Long): Long {
    require(tip >= 0) { "chain tip must be non-negative, got $tip" }
    if (tip == 0L) {
        return 0L
    }
    val behind = tip - 1
    return behind - (behind % CHECKPOINT_INTERVAL)
}

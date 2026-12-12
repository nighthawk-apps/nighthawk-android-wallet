package com.nighthawkapps.lib.android.sdk.time

private const val MILLIS_PER_SECOND = 1_000L

/** Current wall-clock time in whole Unix seconds. */
internal fun nowUnixSeconds(): Long = System.currentTimeMillis() / MILLIS_PER_SECOND

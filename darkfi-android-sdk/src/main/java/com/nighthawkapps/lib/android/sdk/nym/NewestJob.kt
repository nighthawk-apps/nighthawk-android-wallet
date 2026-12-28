package com.nighthawkapps.lib.android.sdk.nym

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Runs one job at a time. A new one ends the one under way, and starts when that has let go. */
internal class NewestJob(
    private val scope: CoroutineScope,
) {
    private val lock = Any()
    private var current: Job? = null

    fun launch(block: suspend () -> Unit): Job =
        synchronized(lock) {
            val before = current
            before?.cancel()
            scope
                .launch {
                    before?.join()
                    block()
                }.also { current = it }
        }
}

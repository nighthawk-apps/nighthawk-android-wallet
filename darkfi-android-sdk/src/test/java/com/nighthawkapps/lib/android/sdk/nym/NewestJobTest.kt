package com.nighthawkapps.lib.android.sdk.nym

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NewestJobTest {
    /** The user picks Nym, and Tor while Nym still connects. Nym must not stop Tor when its wait ends. */
    @Test
    fun aSecondChoiceEndsTheFirstAndWaitsForItToLetGo() =
        runTest {
            val steps = mutableListOf<String>()
            val changes = NewestJob(backgroundScope)
            changes.launch {
                steps += "nym starts"
                try {
                    delay(60_000L)
                    steps += "nym applied"
                } finally {
                    withContext(NonCancellable) { delay(100L) }
                    steps += "nym lets go"
                }
            }
            runCurrent()
            changes.launch { steps += "tor applied" }
            advanceUntilIdle()
            testScheduler.advanceTimeBy(120_000L)
            assertEquals(listOf("nym starts", "nym lets go", "tor applied"), steps)
        }
}

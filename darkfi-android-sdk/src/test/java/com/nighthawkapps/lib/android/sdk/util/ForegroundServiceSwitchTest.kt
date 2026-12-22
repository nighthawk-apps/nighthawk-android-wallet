package com.nighthawkapps.lib.android.sdk.util

import android.app.Application
import android.app.Service
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.IBinder
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class ForegroundServiceSwitchTest {
    private class SomeService : Service() {
        override fun onBind(intent: Intent?): IBinder? = null
    }

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val switch = ForegroundServiceSwitch(SomeService::class.java)

    private fun nextIsStop(): Boolean = ForegroundServiceSwitch.isStop(shadowOf(app).nextStartedService)

    /**
     * `stopService()` right after `startForegroundService()` destroys the service before it can
     * call `startForeground()`, and Android then kills the app.
     */
    @Test
    fun aStopQueuesBehindThePendingStart() {
        assertTrue(switch.start(app))
        switch.stop(app)
        assertNull(shadowOf(app).nextStoppedService)
        assertFalse(nextIsStop())
        assertTrue(nextIsStop())
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun aStartRightAfterAStopIsNotLost() {
        repeat(3) {
            switch.start(app)
            switch.stop(app)
        }
        switch.start(app)
        val commands = List(7) { nextIsStop() }
        assertEquals(listOf(false, true, false, true, false, true, false), commands)
    }

    @Test
    fun repeatedStartsAndStopsAreSentOnce() {
        switch.stop(app)
        assertNull(shadowOf(app).nextStartedService)
        switch.start(app)
        assertTrue(switch.start(app))
        switch.stop(app)
        switch.stop(app)
        assertEquals(listOf(false, true), List(2) { nextIsStop() })
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun theSystemEndingOrRestartingTheServiceIsRemembered() {
        switch.start(app)
        shadowOf(app).clearStartedServices()
        switch.onServiceChanged(running = false)
        assertTrue(switch.start(app))
        assertFalse(nextIsStop())

        val restarted = ForegroundServiceSwitch(SomeService::class.java)
        restarted.onServiceChanged(running = true)
        restarted.stop(app)
        assertTrue(nextIsStop())
    }

    @Test
    fun aRefusedStartCanBeTriedAgainAndARefusedStopFallsBack() {
        var refuse = true
        val background =
            object : ContextWrapper(app) {
                override fun getApplicationContext(): Context = this

                override fun startForegroundService(service: Intent) =
                    if (refuse) error("not allowed from the background") else super.startForegroundService(service)

                override fun startService(service: Intent) =
                    if (refuse) error("not allowed from the background") else super.startService(service)
            }
        assertFalse(switch.start(background))
        refuse = false
        assertTrue(switch.start(background))
        refuse = true
        switch.stop(background)
        assertEquals(SomeService::class.java.name, shadowOf(app).nextStoppedService.component?.className)
    }
}

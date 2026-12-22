package com.nighthawkapps.lib.android.sdk.util

import android.app.Service
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.nighthawkapps.lib.android.spackle.Twig

/**
 * Starts and stops one foreground service without the race that crashes the app: Android kills the
 * process when a service started with `startForegroundService()` is destroyed before it called
 * `startForeground()`, which a quick `stopService()` does. Here a stop is a command that queues
 * behind the start, so the service always gets to promote itself first.
 *
 * The service must answer [isStop] with `stopSelf(startId)`. A start that came after the stop then
 * keeps it running.
 */
class ForegroundServiceSwitch(
    private val service: Class<out Service>
) {
    private var on = false

    /** True if the service is running or was asked to start. */
    @Synchronized
    fun start(context: Context): Boolean {
        if (on) return true
        on =
            runCatching { ContextCompat.startForegroundService(context, Intent(context, service)) }
                // Background starts are restricted on Android 12+; resume paths start it later.
                .onFailure { Twig.error(it) { "Failed to start ${service.simpleName}" } }
                .isSuccess
        return on
    }

    @Synchronized
    fun stop(context: Context) {
        if (!on) return
        on = false
        val app = context.applicationContext
        runCatching { app.startService(Intent(app, service).setAction(ACTION_STOP)) }
            // Refused from the background, where no start is pending.
            .onFailure { app.stopService(Intent(app, service)) }
    }

    /** Android restarted the service by itself, or the service is ending by itself. */
    @Synchronized
    fun onServiceChanged(running: Boolean) {
        on = running
    }

    companion object {
        private const val ACTION_STOP = "com.nighthawkapps.lib.android.sdk.STOP_SERVICE"

        fun isStop(intent: Intent?): Boolean = intent?.action == ACTION_STOP
    }
}

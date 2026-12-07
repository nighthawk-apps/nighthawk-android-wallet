package com.nighthawkapps.lib.android.global

import android.content.Context
import com.nighthawkapps.lib.android.sdk.chat.call.NhCallRinger
import com.nighthawkapps.lib.android.sdk.daemon.DarkfiDaemonLifecycleCoordinator
import com.nighthawkapps.lib.android.ui.sound.NighthawkSounds

object AppDaemonCoordinator {
    fun install(
        context: Context,
        autoStart: Boolean = true,
    ) {
        val app = context.applicationContext
        NhCallRinger.install(
            object : NhCallRinger.Listener {
                override fun onStartRing(video: Boolean) {
                    NighthawkSounds.ring(app, video)
                }

                override fun onStopRing() {
                    NighthawkSounds.stopRing()
                }
            },
        )
        DarkfiDaemonLifecycleCoordinator.install(app, autoStart = autoStart) {
            AppWalletCoordinator.get(app)
        }
    }

    fun get(): DarkfiDaemonLifecycleCoordinator = DarkfiDaemonLifecycleCoordinator.get()
}

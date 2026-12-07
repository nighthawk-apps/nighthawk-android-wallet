package com.nighthawkapps.lib.android.sdk.chat.call

import android.os.Handler
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry

/**
 * Process-wide CameraX lifecycle so video capture survives Activity `ON_STOP` (Home).
 * Paused from [DarkfiChatController] when the call ends, even if Compose is not collecting.
 * [LifecycleRegistry] is main-thread only, so off-main callers are posted to the main looper.
 */
object NhCallCameraLifecycle : LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    private val mainHandler = Handler(Looper.getMainLooper())
    override val lifecycle: Lifecycle = registry

    fun resume() = onMain { setState(Lifecycle.State.RESUMED) }

    fun pause() = onMain { setState(Lifecycle.State.CREATED) }

    private fun setState(state: Lifecycle.State) {
        if (registry.currentState == Lifecycle.State.DESTROYED) return
        registry.currentState = state
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }
}

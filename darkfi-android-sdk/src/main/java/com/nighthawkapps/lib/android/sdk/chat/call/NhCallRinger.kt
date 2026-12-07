package com.nighthawkapps.lib.android.sdk.chat.call

/**
 * Process-wide ringer bridge so call ring start/stop works regardless of whether
 * `ChatScreen` is visible or `MainActivity` is in `STOPPED` state after Home.
 *
 * Listener callbacks are invoked while holding [lock] so start/stop/replay reach the
 * listener in the same order the state changed. Otherwise a racing `install` replay or
 * `startRing` could land after `stopRing` and leave the ringtone looping after answer.
 * Listeners must therefore be non-blocking and must not call back into this object.
 */
object NhCallRinger {
    interface Listener {
        fun onStartRing(video: Boolean)

        fun onStopRing()
    }

    private val lock = Any()
    private var listener: Listener? = null

    @Volatile
    var isRinging: Boolean = false
        private set

    @Volatile
    var ringingVideo: Boolean? = null
        private set

    fun install(newListener: Listener?) {
        synchronized(lock) {
            listener = newListener
            if (isRinging) {
                newListener?.onStartRing(ringingVideo == true)
            }
        }
    }

    fun startRing(video: Boolean) {
        synchronized(lock) {
            isRinging = true
            ringingVideo = video
            listener?.onStartRing(video)
        }
    }

    fun stopRing() {
        synchronized(lock) {
            isRinging = false
            ringingVideo = null
            listener?.onStopRing()
        }
    }

    internal fun resetForTesting() {
        synchronized(lock) {
            listener = null
            isRinging = false
            ringingVideo = null
        }
    }
}

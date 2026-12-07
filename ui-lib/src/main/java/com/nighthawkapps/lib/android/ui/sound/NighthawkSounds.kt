@file:Suppress("MagicNumber")

package com.nighthawkapps.lib.android.ui.sound

import android.content.Context
import android.media.MediaPlayer
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.preference.StandardPreferenceKeys
import com.nighthawkapps.lib.android.ui.preference.StandardPreferenceSingleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Kenney Interface Sounds, CC0.
 * Chat is a short glass tick, connect and send are confirmation tones,
 * and receive is switch 003.
 * Audio rings use question 002; video rings use glass 004.
 */
object NighthawkSounds {
    const val RECEIVE_WINDOW_MS = 180_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val ringLock = Any()
    private var ringGeneration = 0
    private var player: MediaPlayer? = null
    private var ringer: MediaPlayer? = null
    private var ringRes: Int? = null

    fun play(
        context: Context,
        resId: Int,
    ) {
        val app = context.applicationContext
        scope.launch {
            val prefs = StandardPreferenceSingleton.getInstance(app)
            if (!StandardPreferenceKeys.SOUNDS_ENABLED.getValue(prefs)) return@launch
            withContext(Dispatchers.Main) {
                player?.release()
                val next = MediaPlayer.create(app, resId) ?: return@withContext
                player = next
                next.setOnCompletionListener { finished ->
                    finished.release()
                    if (player === finished) {
                        player = null
                    }
                }
                next.start()
            }
        }
    }

    fun chat(context: Context) = play(context, R.raw.sound_chat)

    fun connected(context: Context) = play(context, R.raw.sound_connected)

    fun sent(context: Context) = play(context, R.raw.sound_sent)

    fun receive(context: Context) = play(context, R.raw.sound_receive)

    /** Loops a Kenney ring while an incoming call is ringing. */
    fun ring(
        context: Context,
        video: Boolean
    ) {
        val app = context.applicationContext
        val resId = if (video) R.raw.sound_ring_video else R.raw.sound_ring_audio
        val generation =
            synchronized(ringLock) {
                ringGeneration += 1
                ringGeneration
            }
        scope.launch {
            val prefs = StandardPreferenceSingleton.getInstance(app)
            if (!StandardPreferenceKeys.SOUNDS_ENABLED.getValue(prefs)) return@launch
            withContext(Dispatchers.Main) {
                if (generation != synchronized(ringLock) { ringGeneration }) return@withContext
                if (ringer != null && ringRes == resId) return@withContext
                ringer?.release()
                val next = MediaPlayer.create(app, resId) ?: return@withContext
                if (generation != synchronized(ringLock) { ringGeneration }) {
                    next.release()
                    return@withContext
                }
                ringer = next
                ringRes = resId
                next.isLooping = true
                next.start()
            }
        }
    }

    fun stopRing() {
        synchronized(ringLock) {
            ringGeneration += 1
        }
        scope.launch(Dispatchers.Main) {
            ringer?.release()
            ringer = null
            ringRes = null
        }
    }
}

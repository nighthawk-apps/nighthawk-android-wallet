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
 */
object NighthawkSounds {
    const val RECEIVE_WINDOW_MS = 180_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var player: MediaPlayer? = null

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
}

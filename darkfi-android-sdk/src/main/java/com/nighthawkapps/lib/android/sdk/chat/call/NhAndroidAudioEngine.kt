package com.nighthawkapps.lib.android.sdk.chat.call

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.NoiseSuppressor
import androidx.core.content.ContextCompat
import com.nighthawkapps.lib.android.spackle.Twig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

private const val SAMPLE_RATE_HZ = 48_000
private const val FRAME_MS = 20L

/** 20 ms of 48 kHz mono 16-bit speech. */
private const val FRAME_BYTES = 1_920
private const val BUFFERED_FRAMES = 4

/**
 * Microphone and speaker of a call, in 20 ms frames of 48 kHz mono 16-bit little-endian speech.
 *
 * Records with `VOICE_COMMUNICATION` plus the phone's echo canceller and noise suppressor. Without
 * a usable microphone it sends silence, so the call goes on and the peer sees no difference.
 *
 * @param pull20ms the next frame to play, silence included. Null once the call is over.
 */
internal class NhAndroidAudioEngine(
    private val context: Context,
    private val scope: CoroutineScope,
    private val push20ms: (ByteArray) -> Unit,
    private val pull20ms: () -> ByteArray?,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val running = AtomicBoolean(false)
    private var previousAudioMode: Int? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        audioManager()?.let { manager ->
            previousAudioMode = manager.mode
            runCatching { manager.mode = AudioManager.MODE_IN_COMMUNICATION }
        }
        launchLoop("capture") { capture() }
        launchLoop("playback") { play() }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        previousAudioMode?.let { mode -> runCatching { audioManager()?.mode = mode } }
        previousAudioMode = null
    }

    @Suppress("TooGenericExceptionCaught")
    private fun launchLoop(
        name: String,
        loop: suspend () -> Unit,
    ) {
        scope.launch(dispatcher) {
            // The call may be over before its turn comes: leave the microphone alone then.
            if (!running.get()) return@launch
            try {
                loop()
            } catch (t: Exception) {
                Twig.warn(t) { "Call audio $name stopped" }
            }
        }
    }

    private suspend fun capture() {
        val recorder = openRecorder()
        val effects = recorder?.let { voiceEffects(it.audioSessionId) }.orEmpty()
        val silence = ByteArray(FRAME_BYTES)
        val frame = ByteArray(FRAME_BYTES)
        try {
            while (running.get()) {
                if (recorder != null && recorder.readFully(frame)) {
                    push20ms(frame)
                } else {
                    push20ms(silence)
                    delay(FRAME_MS)
                }
            }
        } finally {
            effects.forEach { it.release() }
            recorder?.release()
        }
    }

    private fun AudioRecord.readFully(frame: ByteArray): Boolean {
        var filled = 0
        while (filled < frame.size) {
            val read = read(frame, filled, frame.size - filled)
            if (read <= 0) return false
            filled += read
        }
        return true
    }

    /** Null without the microphone permission, or when another app holds the microphone. */
    @SuppressLint("MissingPermission")
    private fun openRecorder(): AudioRecord? {
        val allowed =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        if (!allowed) return null
        val smallest =
            AudioRecord.getMinBufferSize(
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
        val recorder =
            runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(smallest, FRAME_BYTES * BUFFERED_FRAMES),
                )
            }.getOrNull() ?: return null
        val started =
            recorder.state == AudioRecord.STATE_INITIALIZED &&
                runCatching { recorder.startRecording() }.isSuccess
        if (!started) recorder.release()
        return recorder.takeIf { started }
    }

    private fun voiceEffects(sessionId: Int): List<AudioEffect> =
        listOfNotNull(
            if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(sessionId) else null,
            if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(sessionId) else null,
        ).onEach { effect -> runCatching { effect.enabled = true } }

    /** [AudioTrack.write] blocks until there is room, which sets the pace. */
    private fun play() {
        val track = openTrack() ?: return
        try {
            track.play()
            while (running.get()) {
                val frame = pull20ms() ?: return
                if (track.write(frame, 0, frame.size) < 0) return
            }
        } finally {
            track.release()
        }
    }

    private fun openTrack(): AudioTrack? {
        val smallest =
            AudioTrack.getMinBufferSize(
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
        val track =
            runCatching {
                AudioTrack
                    .Builder()
                    .setAudioAttributes(
                        AudioAttributes
                            .Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    ).setAudioFormat(
                        AudioFormat
                            .Builder()
                            .setSampleRate(SAMPLE_RATE_HZ)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .build(),
                    ).setBufferSizeInBytes(maxOf(smallest, FRAME_BYTES * BUFFERED_FRAMES))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: return null
        val usable = track.state == AudioTrack.STATE_INITIALIZED
        if (!usable) track.release()
        return track.takeIf { usable }
    }

    private fun audioManager() = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
}

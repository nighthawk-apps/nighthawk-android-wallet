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
import android.media.audiofx.NoiseSuppressor
import androidx.core.content.ContextCompat
import com.nighthawkapps.lib.android.spackle.Twig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

private const val BYTES_PER_SAMPLE = 2
private const val BUFFERED_FRAMES = 4
private const val PLAYBACK_IDLE_POLL_MS = 10L

/**
 * 48 kHz mono 20 ms (960 samples) `AudioRecord` / `AudioTrack` voice bridge
 * for `blackhawk_rtc::CallEngine`.
 *
 * Uses `VOICE_COMMUNICATION` + platform `AcousticEchoCanceler` / `NoiseSuppressor`
 * when available, and degrades gracefully to silent 20 ms keepalive frames if
 * `RECORD_AUDIO` permission or mic hardware is unavailable.
 */
internal class NhAndroidAudioEngine(
    private val context: Context,
    private val scope: CoroutineScope,
    private val pushPcm20ms: (List<Short>, Long) -> Unit,
    private val popPcm20ms: () -> List<Short>?,
) {
    private val running = AtomicBoolean(false)
    private var captureJob: Job? = null
    private var playbackJob: Job? = null
    private var previousAudioMode: Int? = null
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audioManager != null) {
            previousAudioMode = runCatching { audioManager.mode }.getOrNull()
            runCatching {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            }
        }

        captureJob = scope.launch(Dispatchers.IO) { runCaptureLoop() }
        playbackJob = scope.launch(Dispatchers.IO) { runPlaybackLoop() }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        captureJob?.cancel()
        playbackJob?.cancel()
        captureJob = null
        playbackJob = null

        runCatching { aec?.release() }
        runCatching { ns?.release() }
        aec = null
        ns = null

        val prev = previousAudioMode
        previousAudioMode = null
        if (prev != null) {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            runCatching { audioManager?.mode = prev }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun runCaptureLoop() {
        val hasMicPerm =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        val minBufBytes =
            AudioRecord.getMinBufferSize(
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
        var recorder: AudioRecord? = null
        if (hasMicPerm && minBufBytes > 0) {
            val bufBytes = maxOf(minBufBytes, FRAME_SAMPLES * BYTES_PER_SAMPLE * BUFFERED_FRAMES)
            recorder =
                runCatching {
                    AudioRecord(
                        MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                        SAMPLE_RATE_HZ,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufBytes,
                    )
                }.getOrNull()
            if (recorder?.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { recorder?.release() }
                recorder = null
            } else {
                val sessionId = recorder.audioSessionId
                if (AcousticEchoCanceler.isAvailable()) {
                    aec =
                        runCatching {
                            AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
                        }.getOrNull()
                }
                if (NoiseSuppressor.isAvailable()) {
                    ns =
                        runCatching {
                            NoiseSuppressor.create(sessionId)?.apply { enabled = true }
                        }.getOrNull()
                }
                runCatching { recorder.startRecording() }
            }
        }

        val buf = ShortArray(FRAME_SAMPLES)
        val silence = List(FRAME_SAMPLES) { 0.toShort() }
        var timestampMs = 0L

        try {
            while (scope.isActive && running.get()) {
                val rec = recorder
                if (rec != null) {
                    var offset = 0
                    while (offset < FRAME_SAMPLES && running.get()) {
                        val read = rec.read(buf, offset, FRAME_SAMPLES - offset)
                        if (read > 0) {
                            offset += read
                        } else {
                            break
                        }
                    }
                    if (offset == FRAME_SAMPLES) {
                        val list = ArrayList<Short>(FRAME_SAMPLES)
                        for (s in buf) list.add(s)
                        runCatching { pushPcm20ms(list, timestampMs) }
                    } else {
                        runCatching { pushPcm20ms(silence, timestampMs) }
                        delay(FRAME_MS)
                    }
                } else {
                    runCatching { pushPcm20ms(silence, timestampMs) }
                    delay(FRAME_MS)
                }
                timestampMs += FRAME_MS
            }
        } catch (t: Throwable) {
            Twig.warn(t) { "Audio capture loop stopped" }
        } finally {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
        }
    }

    private suspend fun runPlaybackLoop() {
        val minBufBytes =
            AudioTrack.getMinBufferSize(
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
        if (minBufBytes <= 0) return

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
                    ).setBufferSizeInBytes(maxOf(minBufBytes, FRAME_SAMPLES * BYTES_PER_SAMPLE * BUFFERED_FRAMES))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: return

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { track.release() }
            return
        }

        val outBuf = ShortArray(FRAME_SAMPLES)
        try {
            track.play()
            while (scope.isActive && running.get()) {
                val frame = runCatching { popPcm20ms() }.getOrNull()
                if (frame != null && frame.size == FRAME_SAMPLES) {
                    for (i in 0 until FRAME_SAMPLES) {
                        outBuf[i] = frame[i]
                    }
                    track.write(outBuf, 0, FRAME_SAMPLES)
                } else {
                    delay(PLAYBACK_IDLE_POLL_MS)
                }
            }
        } catch (t: Throwable) {
            Twig.warn(t) { "Audio playback loop stopped" }
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    companion object {
        const val SAMPLE_RATE_HZ = 48_000
        const val FRAME_SAMPLES = 960
        const val FRAME_MS = 20L
    }
}

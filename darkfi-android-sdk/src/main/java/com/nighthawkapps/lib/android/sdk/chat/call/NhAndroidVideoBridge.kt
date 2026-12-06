package com.nighthawkapps.lib.android.sdk.chat.call

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.view.Surface
import com.nighthawkapps.lib.android.spackle.Twig
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Hardware `MediaCodec` H.264 Annex-B encoder / decoder bridge for `CallEngine`.
 *
 * - CameraX `ImageAnalysis` (or test caller) feeds I420/NV12 YUV frames into [pushYuvFrame].
 * - Encoded Annex-B NAL units are handed to `CallEngine.pushEncodedVideo`.
 * - Remote Annex-B frames popped from `CallEngine.popEncodedVideo` are decoded to the
 *   attached remote [Surface] when present.
 */
internal class NhAndroidVideoBridge(
    private val scope: CoroutineScope,
    private val pushEncodedH264: (ByteArray, Boolean, UInt) -> Unit,
    private val popEncodedH264: () -> DecodedVideoInput?,
) {
    data class DecodedVideoInput(
        val keyframe: Boolean,
        val timestamp90kHz: UInt,
        val payload: ByteArray,
    )

    private val running = AtomicBoolean(false)
    private val encoderLock = Any()
    private val decoderLock = Any()

    private var encoder: MediaCodec? = null
    private var encoderWidth = 0
    private var encoderHeight = 0
    private var cachedSpsPps: ByteArray? = null

    private var decoder: MediaCodec? = null
    private var remoteSurface: Surface? = null
    private var decodeJob: Job? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        decodeJob = scope.launch(Dispatchers.IO) { runDecodeLoop() }
    }

    fun attachRemoteSurface(surface: Surface?) {
        synchronized(decoderLock) {
            if (remoteSurface === surface) return
            remoteSurface = surface
            releaseDecoderLocked()
        }
    }

    fun pushI420Frame(i420: ByteArray, width: Int, height: Int, timestampUs: Long) {
        if (!running.get() || width <= 0 || height <= 0) return
        val expectedBytes = width * height * 3 / 2
        if (i420.size < expectedBytes) return

        synchronized(encoderLock) {
            val enc = ensureEncoderLocked(width, height) ?: return
            try {
                val inIdx = enc.dequeueInputBuffer(0)
                if (inIdx >= 0) {
                    val buf: ByteBuffer = enc.getInputBuffer(inIdx) ?: return
                    buf.clear()
                    val len = minOf(expectedBytes, buf.remaining())
                    buf.put(i420, 0, len)
                    enc.queueInputBuffer(inIdx, 0, len, timestampUs, 0)
                }
                drainEncoderLocked(enc)
            } catch (t: Throwable) {
                Twig.warn(t) { "H264 encoder error; resetting" }
                releaseEncoderLocked()
            }
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        decodeJob?.cancel()
        decodeJob = null
        synchronized(encoderLock) { releaseEncoderLocked() }
        synchronized(decoderLock) { releaseDecoderLocked() }
    }

    private fun ensureEncoderLocked(width: Int, height: Int): MediaCodec? {
        if (encoder != null && encoderWidth == width && encoderHeight == height) {
            return encoder
        }
        releaseEncoderLocked()
        return runCatching {
            val format =
                MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                    setInteger(
                        MediaFormat.KEY_COLOR_FORMAT,
                        MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
                    )
                    setInteger(MediaFormat.KEY_BIT_RATE, 450_000)
                    setInteger(MediaFormat.KEY_FRAME_RATE, 15)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                }
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
                encoderWidth = width
                encoderHeight = height
                encoder = this
            }
        }.getOrNull()
    }

    private fun drainEncoderLocked(enc: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        while (true) {
            val outIdx = enc.dequeueOutputBuffer(info, 0)
            if (outIdx < 0) break
            val outBuf = enc.getOutputBuffer(outIdx)
            if (outBuf != null && info.size > 0) {
                val bytes = ByteArray(info.size)
                outBuf.position(info.offset)
                outBuf.limit(info.offset + info.size)
                outBuf.get(bytes)

                val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                val isKey = (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                if (isConfig) {
                    cachedSpsPps = bytes
                } else {
                    val payload =
                        if (isKey && cachedSpsPps != null && !containsSps(bytes)) {
                            cachedSpsPps!! + bytes
                        } else {
                            bytes
                        }
                    val ts90k = ((info.presentationTimeUs * 90L) / 1000L).toUInt()
                    runCatching { pushEncodedH264(payload, isKey, ts90k) }
                }
            }
            enc.releaseOutputBuffer(outIdx, false)
        }
    }

    private suspend fun runDecodeLoop() {
        while (scope.isActive && running.get()) {
            val pkt = runCatching { popEncodedH264() }.getOrNull()
            if (pkt == null) {
                delay(15L)
                continue
            }
            synchronized(decoderLock) {
                val surface = remoteSurface ?: return@synchronized
                val dec = ensureDecoderLocked(surface) ?: return@synchronized
                try {
                    val inIdx = dec.dequeueInputBuffer(5_000)
                    if (inIdx >= 0) {
                        val inBuf = dec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            inBuf.clear()
                            val len = minOf(pkt.payload.size, inBuf.remaining())
                            inBuf.put(pkt.payload, 0, len)
                            val ptsUs = pkt.timestamp90kHz.toLong() * 1000L / 90L
                            val flags = if (pkt.keyframe) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                            dec.queueInputBuffer(inIdx, 0, len, ptsUs, flags)
                        }
                    }
                    val info = MediaCodec.BufferInfo()
                    while (true) {
                        val outIdx = dec.dequeueOutputBuffer(info, 0)
                        if (outIdx < 0) break
                        dec.releaseOutputBuffer(outIdx, true)
                    }
                } catch (t: Throwable) {
                    Twig.warn(t) { "H264 decoder error; resetting" }
                    releaseDecoderLocked()
                }
            }
        }
    }

    private fun ensureDecoderLocked(surface: Surface): MediaCodec? {
        if (decoder != null) return decoder
        return runCatching {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, 640, 480)
            MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(format, surface, null, 0)
                start()
                decoder = this
            }
        }.getOrNull()
    }

    private fun releaseEncoderLocked() {
        runCatching { encoder?.stop() }
        runCatching { encoder?.release() }
        encoder = null
        encoderWidth = 0
        encoderHeight = 0
        cachedSpsPps = null
    }

    private fun releaseDecoderLocked() {
        runCatching { decoder?.stop() }
        runCatching { decoder?.release() }
        decoder = null
    }

    private fun containsSps(annexB: ByteArray): Boolean {
        for (i in 0 until annexB.size - 4) {
            if (annexB[i] == 0.toByte() &&
                annexB[i + 1] == 0.toByte() &&
                annexB[i + 2] == 0.toByte() &&
                annexB[i + 3] == 1.toByte()
            ) {
                if ((annexB[i + 4].toInt() and 0x1F) == 7) return true
            }
        }
        return false
    }
}

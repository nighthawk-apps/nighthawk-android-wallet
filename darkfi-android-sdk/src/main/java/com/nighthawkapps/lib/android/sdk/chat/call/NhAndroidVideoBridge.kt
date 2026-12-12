package com.nighthawkapps.lib.android.sdk.chat.call

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.ImageFormat.YUV_420_888
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraDevice.TEMPLATE_PREVIEW
import android.hardware.camera2.CameraManager
import android.media.Image
import android.media.ImageReader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaFormat.MIMETYPE_VIDEO_AVC
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import androidx.core.content.ContextCompat
import com.nighthawkapps.lib.android.spackle.Twig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

private const val YUV420_SIZE_NUM = 3
private const val YUV420_SIZE_DEN = 2
private const val FALLBACK_CAMERA_DELAY_MS = 600L
private const val CAPTURE_WIDTH = 320
private const val CAPTURE_HEIGHT = 240
private const val CAPTURE_MAX_IMAGES = 2
private const val ENCODER_BIT_RATE = 450_000
private const val ENCODER_FRAME_RATE = 15
private const val RTP_TICKS_PER_MS = 90L
private const val MICROS_PER_MS = 1_000L
private const val DECODE_IDLE_POLL_MS = 15L
private const val DECODER_INPUT_TIMEOUT_US = 5_000L
private const val DECODER_MAX_WIDTH = 640
private const val DECODER_MAX_HEIGHT = 480
private val START_CODE = byteArrayOf(0, 0, 0, 1)
private const val NAL_TYPE_MASK = 0x1F
private const val NAL_TYPE_SPS = 7

/**
 * Hardware `MediaCodec` H.264 Annex-B encoder / decoder bridge for `CallEngine`.
 *
 * - CameraX `ImageAnalysis` in `CallVideoStrip` feeds I420 frames into [pushI420Frame] while UI is mounted.
 * - When the call is active in background / another tab / notification answer without `CallVideoStrip` mounted,
 *   a lightweight Camera2 `YUV_420_888` fallback keeps local video flowing until UI preview attaches or call ends.
 * - Remote Annex-B frames popped from `CallEngine.popEncodedVideo` are decoded to the attached remote [Surface].
 */
internal class NhAndroidVideoBridge(
    private val context: Context,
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
    private val videoEnabled = AtomicBoolean(true)
    private val uiCameraAttached = AtomicBoolean(false)
    private val encoderLock = Any()
    private val decoderLock = Any()
    private val fallbackCamLock = Any()

    private var encoder: MediaCodec? = null
    private var encoderWidth = 0
    private var encoderHeight = 0
    private var cachedSpsPps: ByteArray? = null

    private var decoder: MediaCodec? = null
    private var remoteSurface: Surface? = null
    private var decodeJob: Job? = null
    private var fallbackCameraJob: Job? = null

    private var camThread: HandlerThread? = null
    private var camHandler: Handler? = null
    private var imageReader: ImageReader? = null
    private var captureSession: CameraCaptureSession? = null
    private var cameraDevice: CameraDevice? = null

    // Bumped by every start/stop so a late Camera2 callback from an earlier attempt (rapid
    // attach/detach) closes its own device instead of leaking it or replacing the current one.
    private var fallbackGeneration = 0
    private var fallbackOpenPending = false

    fun start() {
        if (!running.compareAndSet(false, true)) return
        decodeJob = scope.launch(Dispatchers.IO) { runDecodeLoop() }
        scheduleFallbackCameraIfNeeded()
    }

    fun setVideoEnabled(enabled: Boolean) {
        videoEnabled.set(enabled)
        if (!enabled) {
            stopFallbackCamera()
        } else {
            scheduleFallbackCameraIfNeeded()
        }
    }

    fun setUiCameraAttached(attached: Boolean) {
        uiCameraAttached.set(attached)
        if (attached) {
            stopFallbackCamera()
        } else {
            scheduleFallbackCameraIfNeeded()
        }
    }

    fun attachRemoteSurface(surface: Surface?) {
        synchronized(decoderLock) {
            if (remoteSurface === surface) return
            remoteSurface = surface
            releaseDecoderLocked()
        }
    }

    fun pushI420Frame(
        i420: ByteArray,
        width: Int,
        height: Int,
        timestampUs: Long
    ) {
        if (!running.get() || !videoEnabled.get() || width <= 0 || height <= 0) return
        val expectedBytes = width * height * YUV420_SIZE_NUM / YUV420_SIZE_DEN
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
        stopFallbackCamera()
        synchronized(encoderLock) { releaseEncoderLocked() }
        synchronized(decoderLock) { releaseDecoderLocked() }
    }

    private fun scheduleFallbackCameraIfNeeded() {
        if (!running.get() || !videoEnabled.get() || uiCameraAttached.get()) return
        synchronized(fallbackCamLock) {
            if (cameraDevice != null || camThread != null || fallbackCameraJob?.isActive == true) return
            fallbackCameraJob =
                scope.launch(Dispatchers.IO) {
                    delay(FALLBACK_CAMERA_DELAY_MS)
                    if (running.get() && videoEnabled.get() && !uiCameraAttached.get()) {
                        startFallbackCamera()
                    }
                }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startFallbackCamera() {
        val hasPerm =
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        if (!hasPerm) return

        synchronized(fallbackCamLock) {
            if (!running.get() || !videoEnabled.get() || uiCameraAttached.get() || cameraDevice != null) return
            if (camThread != null) return
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
            val cameraId =
                runCatching {
                    manager.cameraIdList.firstOrNull { id ->
                        manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) ==
                            CameraCharacteristics.LENS_FACING_FRONT
                    } ?: manager.cameraIdList.firstOrNull()
                }.getOrNull() ?: return

            val thread = HandlerThread("nh-rtc-cam2").apply { start() }
            val handler = Handler(thread.looper)
            val reader =
                ImageReader.newInstance(CAPTURE_WIDTH, CAPTURE_HEIGHT, YUV_420_888, CAPTURE_MAX_IMAGES).apply {
                    setOnImageAvailableListener(
                        { ir ->
                            val img =
                                runCatching { ir.acquireLatestImage() }.getOrNull()
                                    ?: return@setOnImageAvailableListener
                            try {
                                if (running.get() && videoEnabled.get() && !uiCameraAttached.get()) {
                                    val i420 = mediaImageToI420(img)
                                    pushI420Frame(
                                        i420 = i420,
                                        width = img.width,
                                        height = img.height,
                                        timestampUs = img.timestamp / 1000L,
                                    )
                                }
                            } catch (_: Throwable) {
                            } finally {
                                runCatching { img.close() }
                            }
                        },
                        handler,
                    )
                }

            camThread = thread
            camHandler = handler
            imageReader = reader
            val generation = ++fallbackGeneration
            fallbackOpenPending = true

            runCatching {
                manager.openCamera(
                    cameraId,
                    object : CameraDevice.StateCallback() {
                        override fun onOpened(camera: CameraDevice) {
                            synchronized(fallbackCamLock) {
                                if (generation != fallbackGeneration) {
                                    // stopFallbackCamera() left this thread alive for us.
                                    runCatching { camera.close() }
                                    thread.quitSafely()
                                    return
                                }
                                fallbackOpenPending = false
                                if (!running.get() || !videoEnabled.get() || uiCameraAttached.get()) {
                                    runCatching { camera.close() }
                                    return
                                }
                                cameraDevice = camera
                                val surface = imageReader?.surface ?: return
                                runCatching {
                                    @Suppress("DEPRECATION")
                                    camera.createCaptureSession(
                                        listOf(surface),
                                        object : CameraCaptureSession.StateCallback() {
                                            override fun onConfigured(session: CameraCaptureSession) {
                                                synchronized(fallbackCamLock) {
                                                    if (!running.get() || cameraDevice !== camera) {
                                                        runCatching { session.close() }
                                                        return
                                                    }
                                                    captureSession = session
                                                    runCatching {
                                                        val req = camera.createCaptureRequest(TEMPLATE_PREVIEW)
                                                        req.addTarget(surface)
                                                        session.setRepeatingRequest(req.build(), null, camHandler)
                                                    }
                                                }
                                            }

                                            override fun onConfigureFailed(session: CameraCaptureSession) {
                                                runCatching { session.close() }
                                            }
                                        },
                                        camHandler,
                                    )
                                }
                            }
                        }

                        override fun onDisconnected(camera: CameraDevice) {
                            runCatching { camera.close() }
                            releaseFromCallback(camera, generation, thread)
                        }

                        override fun onError(
                            camera: CameraDevice,
                            error: Int
                        ) {
                            runCatching { camera.close() }
                            releaseFromCallback(camera, generation, thread)
                        }
                    },
                    handler,
                )
            }.onFailure {
                Twig.warn(it) { "Fallback Camera2 open failed" }
                fallbackOpenPending = false
                stopFallbackCamera()
            }
        }
    }

    private fun releaseFromCallback(
        camera: CameraDevice,
        generation: Int,
        thread: HandlerThread,
    ) {
        synchronized(fallbackCamLock) {
            if (generation != fallbackGeneration) {
                thread.quitSafely()
                return
            }
            fallbackOpenPending = false
            if (cameraDevice === camera) cameraDevice = null
        }
    }

    private fun stopFallbackCamera() {
        synchronized(fallbackCamLock) {
            fallbackGeneration++
            fallbackCameraJob?.cancel()
            fallbackCameraJob = null
            runCatching { captureSession?.close() }
            captureSession = null
            runCatching { cameraDevice?.close() }
            cameraDevice = null
            runCatching { imageReader?.close() }
            imageReader = null
            camHandler = null
            // An open still in flight needs its looper to deliver onOpened/onError, which then
            // closes the stale device and quits the thread itself.
            if (!fallbackOpenPending) runCatching { camThread?.quitSafely() }
            fallbackOpenPending = false
            camThread = null
        }
    }

    private fun mediaImageToI420(image: Image): ByteArray {
        val w = image.width
        val h = image.height
        val ySize = w * h
        val uvSize = (w / 2) * (h / 2)
        val out = ByteArray(ySize + uvSize * 2)
        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        var pos = 0
        val yBuf = yPlane.buffer
        for (row in 0 until h) {
            val rowStart = row * yPlane.rowStride
            for (col in 0 until w) {
                out[pos++] = yBuf.get(rowStart + col * yPlane.pixelStride)
            }
        }
        val uBuf = uPlane.buffer
        for (row in 0 until h / 2) {
            val rowStart = row * uPlane.rowStride
            for (col in 0 until w / 2) {
                out[pos++] = uBuf.get(rowStart + col * uPlane.pixelStride)
            }
        }
        val vBuf = vPlane.buffer
        for (row in 0 until h / 2) {
            val rowStart = row * vPlane.rowStride
            for (col in 0 until w / 2) {
                out[pos++] = vBuf.get(rowStart + col * vPlane.pixelStride)
            }
        }
        return out
    }

    private fun ensureEncoderLocked(
        width: Int,
        height: Int
    ): MediaCodec? {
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
                    setInteger(MediaFormat.KEY_BIT_RATE, ENCODER_BIT_RATE)
                    setInteger(MediaFormat.KEY_FRAME_RATE, ENCODER_FRAME_RATE)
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
                    val ts90k = ((info.presentationTimeUs * RTP_TICKS_PER_MS) / MICROS_PER_MS).toUInt()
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
                delay(DECODE_IDLE_POLL_MS)
                continue
            }
            synchronized(decoderLock) {
                val surface = remoteSurface ?: return@synchronized
                val dec = ensureDecoderLocked(surface) ?: return@synchronized
                try {
                    val inIdx = dec.dequeueInputBuffer(DECODER_INPUT_TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = dec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            inBuf.clear()
                            val len = minOf(pkt.payload.size, inBuf.remaining())
                            inBuf.put(pkt.payload, 0, len)
                            val ptsUs = pkt.timestamp90kHz.toLong() * MICROS_PER_MS / RTP_TICKS_PER_MS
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
            val format = MediaFormat.createVideoFormat(MIMETYPE_VIDEO_AVC, DECODER_MAX_WIDTH, DECODER_MAX_HEIGHT)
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
        for (i in 0 until annexB.size - START_CODE.size) {
            val atStartCode = START_CODE.indices.all { annexB[i + it] == START_CODE[it] }
            if (atStartCode && (annexB[i + START_CODE.size].toInt() and NAL_TYPE_MASK) == NAL_TYPE_SPS) return true
        }
        return false
    }
}

package com.nighthawkapps.lib.android.sdk.chat.call

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.view.Display
import android.view.Surface
import androidx.core.content.ContextCompat
import com.nighthawkapps.lib.android.spackle.Twig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Gives the call screen time to open or let go of the camera first. */
private const val OPEN_DELAY_MS = 600L
private const val CAPTURE_WIDTH = 320
private const val CAPTURE_HEIGHT = 240
private const val MAX_IMAGES = 2
private const val NANOS_PER_MICRO = 1_000L
private const val FULL_TURN = 360

/** Films with the front camera while no call screen does, without a preview. */
internal class NhBackgroundCamera(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onFrame: (CameraFrame) -> Unit,
) {
    private val lock = Any()
    private var wanted = false
    private var openJob: Job? = null
    private var shoot: Shoot? = null

    fun setWanted(on: Boolean) {
        synchronized(lock) {
            if (wanted == on) return
            wanted = on
            openJob?.cancel()
            if (on) {
                openJob =
                    scope.launch(Dispatchers.IO) {
                        delay(OPEN_DELAY_MS)
                        synchronized(lock) { if (wanted) shoot = open() }
                    }
            } else {
                shoot?.close()
                shoot = null
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun open(): Shoot? {
        val allowed =
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        if (!allowed || manager == null) return null
        return runCatching {
            val ids = manager.cameraIdList.associateWith { manager.getCameraCharacteristics(it) }
            val (id, traits) = ids.entries.firstOrNull { it.value.facesFront() } ?: ids.entries.first()
            val shoot = Shoot(traits)
            runCatching { manager.openCamera(id, shoot, shoot.handler) }.onFailure { shoot.abandon() }.getOrThrow()
            shoot
        }.onFailure { Twig.warn(it) { "Call video: camera did not open" } }.getOrNull()
    }

    private fun CameraCharacteristics.facesFront(): Boolean =
        get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT

    /** One use of the camera, from opening to closing. All callbacks come on its own thread. */
    private inner class Shoot(
        private val traits: CameraCharacteristics,
    ) : CameraDevice.StateCallback() {
        private val thread = HandlerThread("nh-call-camera").apply { start() }
        val handler = Handler(thread.looper)
        private val reader =
            ImageReader.newInstance(CAPTURE_WIDTH, CAPTURE_HEIGHT, ImageFormat.YUV_420_888, MAX_IMAGES)
        private var camera: CameraDevice? = null
        private var closed = false

        init {
            reader.setOnImageAvailableListener({ runCatching { forward(it) } }, handler)
        }

        /** An open still in flight answers on [thread], which therefore stops only after that. */
        fun close() {
            handler.post {
                closed = true
                camera?.let { finish(it) }
            }
        }

        /** The camera service refused to open: no callback will come. */
        fun abandon() {
            reader.close()
            thread.quitSafely()
        }

        override fun onOpened(device: CameraDevice) {
            camera = device
            if (closed) {
                finish(device)
                return
            }
            @Suppress("DEPRECATION")
            runCatching { device.createCaptureSession(listOf(reader.surface), sessionOf(device), handler) }
                .onFailure {
                    Twig.warn(it) { "Call video: camera session failed" }
                    finish(device)
                }
        }

        override fun onDisconnected(device: CameraDevice) = finish(device)

        override fun onError(
            device: CameraDevice,
            error: Int,
        ) = finish(device)

        private fun finish(device: CameraDevice) {
            device.close()
            reader.close()
            thread.quitSafely()
        }

        private fun sessionOf(device: CameraDevice) =
            object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    runCatching {
                        val request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                        request.addTarget(reader.surface)
                        session.setRepeatingRequest(request.build(), null, handler)
                    }
                }

                override fun onConfigureFailed(session: CameraCaptureSession) = finish(device)
            }

        private fun forward(source: ImageReader) {
            source.acquireLatestImage()?.use { image ->
                onFrame(
                    CameraFrame.fromYuv420(
                        planes = image.planes.map { YuvPlane(it.buffer, it.rowStride, it.pixelStride) },
                        width = image.width,
                        height = image.height,
                        timestampUs = image.timestamp / NANOS_PER_MICRO,
                        rotationDegrees = uprightTurn(),
                    ),
                )
            }
        }

        private fun uprightTurn(): Int {
            val displays = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            val screen = displays?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
            return uprightTurn(
                sensorDegrees = traits.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0,
                screenDegrees = screen * (FULL_TURN / 4),
                facesFront = traits.facesFront(),
            )
        }
    }
}

/** Clockwise turn that puts a picture from the sensor upright on a turned screen. */
internal fun uprightTurn(
    sensorDegrees: Int,
    screenDegrees: Int,
    facesFront: Boolean,
): Int = Math.floorMod(if (facesFront) sensorDegrees + screenDegrees else sensorDegrees - screenDegrees, FULL_TURN)

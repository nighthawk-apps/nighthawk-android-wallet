package com.nighthawkapps.lib.android.sdk.chat.call

import android.content.Context
import android.view.Surface
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.uniffi.blackhawk_rtc.RtcVideoFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val DECODE_IDLE_POLL_MS = 15L

/**
 * Camera and screen of a video call.
 *
 * The call screen sends camera pictures through [pushCameraFrame] while it is open. Otherwise, for
 * example after answering from the notification, [NhBackgroundCamera] keeps our picture going.
 */
internal class NhAndroidVideoBridge(
    context: Context,
    private val scope: CoroutineScope,
    push: (RtcVideoFrame) -> Unit,
    private val pop: () -> RtcVideoFrame?,
) {
    private val encoder = NhVideoEncoder(push)
    private val decoder = NhVideoDecoder()
    private val backgroundCamera = NhBackgroundCamera(context, scope, ::pushCameraFrame)

    @Volatile private var running = false

    @Volatile private var cameraOn = true

    @Volatile private var uiCameraAttached = false

    val remoteAspect: Float? get() = decoder.aspect

    fun start() {
        running = true
        scope.launch(Dispatchers.IO) { showReceived() }
        updateBackgroundCamera()
    }

    fun stop() {
        running = false
        updateBackgroundCamera()
        encoder.close()
        decoder.release()
    }

    fun setCameraOn(on: Boolean) {
        cameraOn = on
        updateBackgroundCamera()
    }

    fun setUiCameraAttached(attached: Boolean) {
        uiCameraAttached = attached
        updateBackgroundCamera()
    }

    fun attachRemoteSurface(surface: Surface?) = decoder.attach(surface)

    fun pushCameraFrame(frame: CameraFrame) {
        if (running && cameraOn) encoder.encode(frame)
    }

    fun tuneEncoder(
        bitrateBps: Int,
        keyframe: Boolean,
    ) = encoder.tune(bitrateBps, keyframe)

    private fun updateBackgroundCamera() = backgroundCamera.setWanted(running && cameraOn && !uiCameraAttached)

    private suspend fun showReceived() {
        while (running) {
            val frame = runCatching(pop).onFailure { Twig.warn(it) { "Call video stopped" } }
            if (frame.isFailure) return
            frame.getOrNull()?.let(decoder::decode) ?: delay(DECODE_IDLE_POLL_MS)
        }
        decoder.release()
    }
}

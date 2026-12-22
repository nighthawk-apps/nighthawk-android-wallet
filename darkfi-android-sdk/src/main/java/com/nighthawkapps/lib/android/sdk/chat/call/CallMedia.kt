package com.nighthawkapps.lib.android.sdk.chat.call

import android.view.Surface
import com.nighthawkapps.lib.uniffi.blackhawk_rtc.RtcCallEndReason
import java.nio.ByteBuffer

/** What the call screen shows and films. Any thread. */
internal interface CallScreen {
    /** Where to draw the peer's picture. */
    fun attachRemoteSurface(surface: Surface?)

    /** While attached, camera frames come from [pushCameraFrame]. */
    fun setUiCameraAttached(attached: Boolean)

    fun pushCameraFrame(frame: CameraFrame)
}

/** The encrypted media of one call at a time. Call it from a single thread, except for [CallScreen]. */
internal interface CallMedia : CallScreen {
    /** Called from a background thread. */
    interface Listener {
        /** Send [wire] to the peer over DarkIRC. */
        fun onOutgoingSignal(
            peerLabel: String,
            wire: String,
        )

        fun onEnded(
            callId: String,
            reason: RtcCallEndReason,
        )
    }

    var listener: Listener?

    /** False when the engine refused, for example because no relay server is set. */
    fun startOutgoing(
        peerLabel: String,
        callId: String,
        video: Boolean,
        iceConfig: NhCallIceConfig,
    ): Boolean

    /** Hands the engine an offer and tells the caller that it rings. False when the engine refused it. */
    fun prepareIncoming(
        peerLabel: String,
        callId: String,
        offerWire: String,
        iceConfig: NhCallIceConfig,
    ): Boolean

    /** False when [callId] is not the running call, or the engine refused. */
    fun acceptIncoming(
        callId: String,
        video: Boolean,
    ): Boolean

    /** The peer answered. [video] is true when both sides agreed on video. */
    fun applyAnswer(
        callId: String,
        wire: String,
        video: Boolean,
    ): Boolean

    fun applySignal(wire: String)

    fun setMuted(muted: Boolean)

    fun setCameraOn(on: Boolean)

    /** Looks for our addresses again after a network change. */
    fun regatherIce()

    /**
     * Ends [callId] if it is still the running call. Returns the frame that tells the peer so when
     * [sayGoodbye].
     */
    fun stop(
        callId: String,
        sayGoodbye: Boolean,
    ): String?
}

/** One plane of a camera picture. */
class YuvPlane(
    val buffer: ByteBuffer,
    val rowStride: Int,
    val pixelStride: Int,
)

/** A camera picture as the sensor sees it. */
class CameraFrame(
    val i420: ByteArray,
    val width: Int,
    val height: Int,
    val timestampUs: Long,
    /** Clockwise turn that puts the picture upright. */
    val rotationDegrees: Int,
) {
    companion object {
        /** Copies the Y, U and V [planes] of a `YUV_420_888` picture. */
        fun fromYuv420(
            planes: List<YuvPlane>,
            width: Int,
            height: Int,
            timestampUs: Long,
            rotationDegrees: Int,
        ): CameraFrame {
            val out = ByteBuffer.allocate(i420Size(width, height))
            planes.forEachIndexed { index, plane ->
                val planeWidth = planeSize(width, index)
                for (row in 0 until planeSize(height, index)) {
                    val start = row * plane.rowStride
                    for (col in 0 until planeWidth) {
                        out.put(plane.buffer.get(start + col * plane.pixelStride))
                    }
                }
            }
            return CameraFrame(out.array(), width, height, timestampUs, rotationDegrees)
        }

        internal fun i420Size(
            width: Int,
            height: Int,
        ): Int = width * height + 2 * planeSize(width, 1) * planeSize(height, 1)

        /** The colour planes are half as wide and half as high as the brightness plane. */
        private fun planeSize(
            size: Int,
            plane: Int,
        ): Int = if (plane == 0) size else size / 2
    }

    /** Writes this picture into the [planes] of an encoder's input image. */
    internal fun copyTo(planes: List<YuvPlane>) {
        var from = 0
        planes.forEachIndexed { index, plane ->
            val planeWidth = planeSize(width, index)
            for (row in 0 until planeSize(height, index)) {
                val start = row * plane.rowStride
                for (col in 0 until planeWidth) {
                    plane.buffer.put(start + col * plane.pixelStride, i420[from++])
                }
            }
        }
    }
}

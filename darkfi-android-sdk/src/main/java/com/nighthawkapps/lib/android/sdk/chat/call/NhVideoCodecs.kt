package com.nighthawkapps.lib.android.sdk.chat.call

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Bundle
import android.view.Surface
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.uniffi.blackhawk_rtc.RtcVideoFrame
import com.nighthawkapps.lib.uniffi.blackhawk_rtc.RtcVideoRotation

private const val MIME = MediaFormat.MIMETYPE_VIDEO_AVC
private const val FRAME_RATE = 15

/** Cameras run at 30 fps. Skipping frames closer than this leaves 15. */
private const val MIN_FRAME_GAP_US = 50_000L
private const val START_BITRATE_BPS = 450_000

/** For a peer that lost a frame without asking for a new one. */
private const val KEYFRAME_INTERVAL_S = 2
private const val DECODER_INPUT_TIMEOUT_US = 50_000L

/** Only a starting size: the decoder follows the size in the stream. */
private const val DECODER_WIDTH = 640
private const val DECODER_HEIGHT = 480

private val START_CODE = byteArrayOf(0, 0, 0, 1)
private const val NAL_TYPE_MASK = 0x1F
private const val NAL_TYPE_SPS = 7
private const val QUARTER_TURN = 90

/** Encodes camera pictures as H.264, in Annex B form with the parameter sets on each keyframe. */
internal class NhVideoEncoder(
    private val emit: (RtcVideoFrame) -> Unit,
) {
    private val lock = Any()
    private var closed = false
    private var codec: MediaCodec? = null
    private var width = 0
    private var height = 0
    private var rotationDegrees = 0
    private var lastTimestampUs: Long? = null
    private var parameterSets = ByteArray(0)
    private var bitrateBps = START_BITRATE_BPS

    fun encode(frame: CameraFrame) {
        synchronized(lock) {
            if (closed) return
            if (lastTimestampUs?.let { frame.timestampUs - it in 0 until MIN_FRAME_GAP_US } == true) return
            attempt("encoder") {
                val encoder = encoderFor(frame)
                // The peer rebuilds its decoder on a turn, which takes a keyframe.
                if (frame.rotationDegrees != rotationDegrees) requestKeyframe(encoder)
                rotationDegrees = frame.rotationDegrees
                feed(encoder, frame)
                drain(encoder)
            }
        }
    }

    fun tune(
        targetBps: Int,
        keyframe: Boolean,
    ) {
        synchronized(lock) {
            val changed = targetBps > 0 && targetBps != bitrateBps
            if (changed) bitrateBps = targetBps
            val encoder = codec ?: return
            attempt("encoder settings") {
                if (changed) {
                    encoder.setParameters(
                        Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, targetBps) },
                    )
                }
                if (keyframe) requestKeyframe(encoder)
            }
        }
    }

    /** For good: a picture that is still on its way must not open another encoder. */
    fun close() {
        synchronized(lock) {
            closed = true
            release()
        }
    }

    private fun release() {
        codec?.releaseQuietly()
        codec = null
        lastTimestampUs = null
        parameterSets = ByteArray(0)
    }

    private fun attempt(
        step: String,
        action: () -> Unit,
    ) {
        runCatching(action).onFailure {
            Twig.warn(it) { "Call video: $step failed" }
            release()
        }
    }

    private fun requestKeyframe(encoder: MediaCodec) {
        encoder.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
    }

    private fun encoderFor(frame: CameraFrame): MediaCodec {
        codec?.takeIf { width == frame.width && height == frame.height }?.let { return it }
        release()
        val format =
            MediaFormat.createVideoFormat(MIME, frame.width, frame.height).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
                )
                setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
                setInteger(MediaFormat.KEY_FRAME_RATE, FRAME_RATE)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, KEYFRAME_INTERVAL_S)
            }
        val encoder = MediaCodec.createEncoderByType(MIME)
        codec = encoder
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        encoder.start()
        width = frame.width
        height = frame.height
        return encoder
    }

    private fun feed(
        encoder: MediaCodec,
        frame: CameraFrame,
    ) {
        val index = encoder.dequeueInputBuffer(0)
        if (index < 0) return
        // The input image says how this phone's encoder lays out its colours. Few take plain I420.
        val image = encoder.getInputImage(index)
        if (image != null) {
            frame.copyTo(image.planes.map { YuvPlane(it.buffer, it.rowStride, it.pixelStride) })
        } else {
            encoder.getInputBuffer(index)?.put(frame.i420)
        }
        encoder.queueInputBuffer(index, 0, frame.i420.size, frame.timestampUs, 0)
        lastTimestampUs = frame.timestampUs
    }

    private fun drain(encoder: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        while (true) {
            val index = encoder.dequeueOutputBuffer(info, 0)
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) return
            if (index < 0) continue
            val bytes = ByteArray(info.size)
            encoder.getOutputBuffer(index)?.apply { position(info.offset) }?.get(bytes)
            encoder.releaseOutputBuffer(index, false)
            when {
                bytes.isEmpty() -> Unit
                info.has(MediaCodec.BUFFER_FLAG_CODEC_CONFIG) -> parameterSets = bytes
                else -> emit(bytes, info)
            }
        }
    }

    private fun emit(
        bytes: ByteArray,
        info: MediaCodec.BufferInfo,
    ) {
        val keyframe = info.has(MediaCodec.BUFFER_FLAG_KEY_FRAME)
        emit(
            RtcVideoFrame(
                keyframe = keyframe,
                timestampUs = info.presentationTimeUs.toULong(),
                rotation = videoRotation(rotationDegrees),
                payload = if (keyframe && !containsSps(bytes)) parameterSets + bytes else bytes,
            ),
        )
    }
}

private fun MediaCodec.BufferInfo.has(flag: Int) = flags and flag != 0

/** Draws received H.264 upright on a [Surface]. */
internal class NhVideoDecoder {
    private val lock = Any()
    private var codec: MediaCodec? = null
    private var surface: Surface? = null
    private var rotation = RtcVideoRotation.DEG0

    /** Width over height of the upright picture, once one was decoded. */
    @Volatile
    var aspect: Float? = null
        private set

    fun attach(target: Surface?) {
        synchronized(lock) {
            if (surface === target) return
            surface = target
            releaseLocked()
        }
    }

    /** Skips frames until a keyframe when there is no decoder yet. */
    fun decode(frame: RtcVideoFrame) {
        synchronized(lock) {
            val target = surface?.takeIf { it.isValid } ?: return
            if (frame.keyframe && frame.rotation != rotation) releaseLocked()
            if (codec == null && !frame.keyframe) return
            runCatching {
                val decoder = codec ?: open(target, frame.rotation)
                show(decoder)
                val index = decoder.dequeueInputBuffer(DECODER_INPUT_TIMEOUT_US)
                check(index >= 0) { "decoder is stuck" }
                decoder.getInputBuffer(index)?.put(frame.payload)
                val flags = if (frame.keyframe) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                decoder.queueInputBuffer(index, 0, frame.payload.size, frame.timestampUs.toLong(), flags)
                show(decoder)
            }.onFailure {
                Twig.warn(it) { "Call video: decoder failed" }
                releaseLocked()
            }
        }
    }

    fun release() {
        synchronized(lock) { releaseLocked() }
    }

    private fun open(
        target: Surface,
        turn: RtcVideoRotation,
    ): MediaCodec {
        val format =
            MediaFormat.createVideoFormat(MIME, DECODER_WIDTH, DECODER_HEIGHT).apply {
                setInteger(MediaFormat.KEY_ROTATION, turn.degrees())
            }
        val decoder = MediaCodec.createDecoderByType(MIME)
        codec = decoder
        rotation = turn
        decoder.configure(format, target, null, 0)
        decoder.start()
        return decoder
    }

    private fun show(decoder: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        while (true) {
            val index = decoder.dequeueOutputBuffer(info, 0)
            when {
                index >= 0 -> decoder.releaseOutputBuffer(index, true)
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> aspect = aspectOf(decoder.outputFormat)
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> return
            }
        }
    }

    /** The visible part of the picture: the decoder pads it to whole blocks. */
    private fun aspectOf(format: MediaFormat): Float {
        val cropped = format.containsKey("crop-right") && format.containsKey("crop-bottom")
        val width =
            if (cropped) {
                format.getInteger("crop-right") + 1 - format.getInteger("crop-left")
            } else {
                format.getInteger(MediaFormat.KEY_WIDTH)
            }
        val height =
            if (cropped) {
                format.getInteger("crop-bottom") + 1 - format.getInteger("crop-top")
            } else {
                format.getInteger(MediaFormat.KEY_HEIGHT)
            }
        val onItsSide = rotation == RtcVideoRotation.DEG90 || rotation == RtcVideoRotation.DEG270
        return if (onItsSide) height.toFloat() / width else width.toFloat() / height
    }

    private fun releaseLocked() {
        codec?.releaseQuietly()
        codec = null
    }
}

private fun MediaCodec.releaseQuietly() {
    runCatching { stop() }
    runCatching { release() }
}

internal fun videoRotation(degrees: Int): RtcVideoRotation =
    RtcVideoRotation.entries[Math.floorMod(degrees / QUARTER_TURN, RtcVideoRotation.entries.size)]

internal fun RtcVideoRotation.degrees(): Int = ordinal * QUARTER_TURN

/** Whether [annexB] carries its own parameter sets. */
internal fun containsSps(annexB: ByteArray): Boolean =
    (0 until annexB.size - START_CODE.size).any { at ->
        START_CODE.indices.all { annexB[at + it] == START_CODE[it] } &&
            annexB[at + START_CODE.size].toInt() and NAL_TYPE_MASK == NAL_TYPE_SPS
    }

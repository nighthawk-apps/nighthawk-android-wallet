package com.nighthawkapps.lib.android.sdk.chat.call

import com.nighthawkapps.lib.uniffi.blackhawk_rtc.RtcVideoRotation
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class CallVideoTest {
    @Test
    fun planesWithPaddingAndMixedColoursSurviveTheRoundTrip() {
        // 4x2 picture: brightness rows padded to 6 bytes, U and V interleaved.
        val y = byteArrayOf(1, 2, 3, 4, 0, 0, 5, 6, 7, 8)
        val uv = byteArrayOf(11, 21, 12, 22)
        val planes =
            listOf(
                YuvPlane(ByteBuffer.wrap(y), rowStride = 6, pixelStride = 1),
                YuvPlane(ByteBuffer.wrap(uv), rowStride = 4, pixelStride = 2),
                YuvPlane(ByteBuffer.wrap(uv, 1, 3).slice(), rowStride = 4, pixelStride = 2),
            )
        val frame = CameraFrame.fromYuv420(planes, width = 4, height = 2, timestampUs = 7, rotationDegrees = 270)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 11, 12, 21, 22), frame.i420)

        val outY = ByteArray(y.size)
        val outUv = ByteArray(uv.size)
        frame.copyTo(
            listOf(
                YuvPlane(ByteBuffer.wrap(outY), rowStride = 6, pixelStride = 1),
                YuvPlane(ByteBuffer.wrap(outUv), rowStride = 4, pixelStride = 2),
                YuvPlane(ByteBuffer.wrap(outUv, 1, 3).slice(), rowStride = 4, pixelStride = 2),
            ),
        )
        assertArrayEquals(y, outY)
        assertArrayEquals(uv, outUv)
    }

    @Test
    fun rotationsMatchTheEngine() {
        val turns = listOf(0, 90, 180, 270)
        assertEquals(RtcVideoRotation.entries.toList(), turns.map(::videoRotation))
        assertEquals(turns, RtcVideoRotation.entries.map { it.degrees() })
        assertEquals(RtcVideoRotation.DEG0, videoRotation(360))
    }

    @Test
    fun picturesAreTurnedUprightForBothCameras() {
        // Typical phone sensors: front at 270 degrees, back at 90.
        assertEquals(270, uprightTurn(sensorDegrees = 270, screenDegrees = 0, facesFront = true))
        assertEquals(0, uprightTurn(sensorDegrees = 270, screenDegrees = 90, facesFront = true))
        assertEquals(90, uprightTurn(sensorDegrees = 90, screenDegrees = 0, facesFront = false))
        assertEquals(180, uprightTurn(sensorDegrees = 90, screenDegrees = 270, facesFront = false))
    }

    @Test
    fun findsParameterSetsInAKeyframe() {
        assertTrue(containsSps(byteArrayOf(0, 0, 0, 1, 0x67, 1, 0, 0, 0, 1, 0x65)))
        assertTrue(containsSps(byteArrayOf(0, 0, 0, 1, 0x09, 0, 0, 0, 1, 0x67, 1)))
        assertFalse(containsSps(byteArrayOf(0, 0, 0, 1, 0x65, 1, 2, 3)))
        assertFalse(containsSps(byteArrayOf(0, 0)))
    }
}

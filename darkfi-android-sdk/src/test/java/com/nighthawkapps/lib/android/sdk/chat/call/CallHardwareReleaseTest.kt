package com.nighthawkapps.lib.android.sdk.chat.call

import android.Manifest
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.media.MediaCrypto
import android.media.MediaFormat
import android.view.Surface
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaCodec
import java.nio.ByteBuffer

/** A call that is over holds neither the microphone nor an encoder. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class CallHardwareReleaseTest {
    @After
    fun tearDown() = ShadowMediaCodec.clearCodecs()

    @Test
    fun aCallThatEndsAtOnceNeverOpensTheMicrophone() {
        assertEquals(0, microphonesOpened(endsAtOnce = true))
        assertEquals(1, microphonesOpened(endsAtOnce = false))
    }

    @Test
    fun aPictureThatComesAfterTheCallOpensNoEncoder() {
        var encoders = 0
        ShadowMediaCodec.addEncoder(
            MediaFormat.MIMETYPE_VIDEO_AVC,
            ShadowMediaCodec.CodecConfig(
                PICTURE_BYTES,
                PICTURE_BYTES,
                object : ShadowMediaCodec.CodecConfig.Codec {
                    override fun process(
                        input: ByteBuffer,
                        output: ByteBuffer,
                    ) = Unit

                    override fun onConfigured(
                        format: MediaFormat?,
                        surface: Surface?,
                        crypto: MediaCrypto?,
                        flags: Int,
                    ) {
                        encoders += 1
                    }
                },
            ),
        )
        val encoder = NhVideoEncoder {}
        encoder.encode(picture(timestampUs = 0))
        assertEquals(1, encoders)
        encoder.close()
        encoder.encode(picture(timestampUs = 1_000_000))
        assertEquals(1, encoders)
    }

    /** How often a call asked for the microphone. */
    private fun microphonesOpened(endsAtOnce: Boolean): Int {
        var opened = 0
        val context =
            object : ContextWrapper(ApplicationProvider.getApplicationContext()) {
                override fun checkPermission(
                    permission: String,
                    pid: Int,
                    uid: Int,
                ): Int {
                    if (permission == Manifest.permission.RECORD_AUDIO) opened += 1
                    return PackageManager.PERMISSION_DENIED
                }
            }
        runTest {
            lateinit var audio: NhAndroidAudioEngine
            audio =
                NhAndroidAudioEngine(
                    context = context,
                    scope = this,
                    push20ms = { audio.stop() },
                    pull20ms = { null },
                    dispatcher = StandardTestDispatcher(testScheduler),
                )
            audio.start()
            if (endsAtOnce) audio.stop()
        }
        return opened
    }

    private fun picture(timestampUs: Long) =
        CameraFrame(ByteArray(PICTURE_BYTES), width = 32, height = 32, timestampUs = timestampUs, rotationDegrees = 0)

    private companion object {
        const val PICTURE_BYTES = 32 * 32 * 3 / 2
    }
}

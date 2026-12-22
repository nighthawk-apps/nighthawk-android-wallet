package com.nighthawkapps.lib.android.sdk.chat.call

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Resources
import com.nighthawkapps.lib.android.sdk.R
import com.nighthawkapps.lib.android.sdk.chat.ChatNotificationPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class NhCallUnlockFailClosedTest {
    private val app: Application
        get() = RuntimeEnvironment.getApplication() as Application

    private lateinit var previousPolicy: () -> Boolean

    @Before
    fun setUp() {
        previousPolicy = ChatNotificationPolicy.callAnswerNeedsUnlock
        NhCallSession.resetForTesting()
    }

    @After
    fun tearDown() {
        ChatNotificationPolicy.callAnswerNeedsUnlock = previousPolicy
        NhCallSession.resetForTesting()
    }

    @Test
    fun buildCallNotification_failsClosedWhenUnlockPolicyThrows() {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        ChatNotificationPolicy.callAnswerNeedsUnlock = { error("PIN store unavailable") }
        val ctx = contextWithCallStrings()

        val notification =
            NhCallForegroundService.buildCallNotification(
                context = ctx,
                spec =
                    CallNotificationSpec(
                        video = false,
                        ringing = true,
                        incoming = true,
                        peerLabel = "alice",
                        audible = false,
                    ),
            )

        // With no launch intent and fail-closed needsUnlock=true, Answer is omitted (AnswerRoute.None).
        val actionTitles = notification.actions.orEmpty().map { it.title.toString() }
        assertTrue("Answer" !in actionTitles)
        assertTrue("Decline" in actionTitles)
    }

    private fun contextWithCallStrings(): Context {
        val res = Mockito.spy(app.resources)
        Mockito.doReturn("Incoming audio call").`when`(res).getString(R.string.nh_call_incoming_audio)
        Mockito.doReturn("Private call").`when`(res).getString(R.string.nh_call_notification_private)
        Mockito.doReturn("Answer").`when`(res).getString(R.string.nh_call_answer)
        Mockito.doReturn("Decline").`when`(res).getString(R.string.nh_call_decline)
        return object : ContextWrapper(app) {
            override fun getResources(): Resources = res
        }
    }

    @Test
    fun actionReceiverAnswer_failsClosedWhenUnlockPolicyThrows() {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val offer =
            NhCallSignal.Frame(
                kind = NhCallSignal.Kind.Offer,
                callId = "0011223344556677",
                unixS = 1_700_000_000L,
                video = false,
                iceUfrag = "Peer1234",
                dtlsFpHex = "ab".repeat(32),
            )
        assertEquals(
            NhCallSession.Transition.IncomingOffer,
            NhCallSession.applyIncoming("alice", offer, isOutgoing = false),
        )
        ChatNotificationPolicy.callAnswerNeedsUnlock = { error("PIN store unavailable") }

        NhCallActionReceiver().onReceive(app, Intent(NhCallForegroundService.ACTION_ANSWER))

        assertEquals(NhCallSession.Phase.Incoming, NhCallSession.snapshot.value?.phase)
    }
}

package com.nighthawkapps.lib.android.sdk.chat.call

import android.util.Log
import android.view.Surface
import com.nighthawkapps.lib.android.sdk.chat.ChatText
import com.nighthawkapps.lib.android.sdk.time.nowUnixSeconds
import com.nighthawkapps.lib.uniffi.blackhawk_rtc.RtcCallEndReason
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.security.SecureRandom

private const val TAG = "DarkfiChatCall"
private const val CALL_ID_BYTES = 8
private const val ENDED_CALL_CLEAR_DELAY_MS = 1_200L

/**
 * Runs 1:1 calls: takes the user's actions and the peer's `NHCALL2:` frames, and keeps the call
 * engine, [NhCallSession], the ringer and the call notification in step.
 *
 * @param sendSignal sends a frame to a peer over their encrypted DM.
 * @param record adds a line such as "Call ended" to the chat with a peer; the detail fills the line's placeholder.
 */
// Many small steps over one shared state, which belongs in one place.
@Suppress("TooManyFunctions", "LongParameterList")
internal class NhCallCoordinator(
    private val scope: CoroutineScope,
    dispatcher: CoroutineDispatcher,
    private val media: CallMedia,
    private val presence: CallPresence,
    private val iceConfig: () -> NhCallIceConfig,
    private val sendSignal: (peerLabel: String, wire: String) -> Unit,
    private val record: (peerLabel: String, text: ChatText, detail: ChatText?) -> Unit,
) {
    /**
     * Everything that touches the engine runs here, one at a time and in order: starting an engine
     * looks up the TURN server's name, and a hangup must not overtake the start it follows.
     */
    private val engineThread = dispatcher.limitedParallelism(1)
    private val earlyCandidates = EarlyCallCandidateBuffer()

    /** Keeps the ringer and the notification in line with the phase [NhCallSession] is in. */
    private val ringLock = Any()

    @Volatile
    private var endedClearJob: Job? = null

    init {
        media.listener =
            object : CallMedia.Listener {
                override fun onOutgoingSignal(
                    peerLabel: String,
                    wire: String,
                ) = sendSignal(peerLabel, wire)

                override fun onEnded(
                    callId: String,
                    reason: RtcCallEndReason,
                ) {
                    onEngine { endedByEngine(callId, reason) }
                }
            }
    }

    /** A frame from [peerLabel]. Never show these as chat: candidates hold IP addresses. */
    fun onFrame(
        peerLabel: String,
        wire: String,
    ) = onEngine {
        val frame = NhCallSignal.decode(wire, nowUnixSeconds())
        when {
            frame == null -> onUnreadableFrame(peerLabel, wire)
            frame.kind == NhCallSignal.Kind.Candidate -> onCandidate(peerLabel, frame.callId, wire)
            else -> onLifecycleFrame(peerLabel, frame, wire)
        }
    }

    fun place(
        peerLabel: String,
        video: Boolean,
    ) {
        val callId = randomCallId()
        val ice = iceConfig()
        synchronized(ringLock) {
            if (!NhCallSession.beginOutgoing(peerLabel, callId, video, ice)) return
            endedClearJob?.cancel()
            presence.show(peerLabel, video, ringing = true, incoming = false)
        }
        record(peerLabel, if (video) ChatText.CALL_OUTGOING_VIDEO else ChatText.CALL_OUTGOING_AUDIO)
        onEngine {
            if (!media.startOutgoing(peerLabel, callId, video, ice)) failed(callId)
        }
    }

    fun answer(withVideo: Boolean? = null) {
        val call = NhCallSession.accept(withVideo) ?: return
        synchronized(ringLock) {
            NhCallRinger.stopRing()
            presence.show(call.peerLabel, call.video, ringing = false, incoming = false)
        }
        record(call.peerLabel, if (call.video) ChatText.CALL_ACCEPTED_VIDEO else ChatText.CALL_ACCEPTED_AUDIO)
        onEngine {
            if (!media.acceptIncoming(call.callId, call.video)) failed(call.callId)
        }
    }

    /** Hang up, or decline while it rings. */
    fun hangUp() {
        val call = NhCallSession.end()
        // Also without a call (process restart): the notification's Hang up must still tear down
        // the service, the ringer and the camera.
        cleanUp()
        if (call == null) return
        val declined = call.phase == NhCallSession.Phase.Incoming
        record(call.peerLabel, if (declined) ChatText.CALL_DECLINED else ChatText.CALL_ENDED)
        onEngine {
            media.stop(call.callId, sayGoodbye = true)?.let { sendSignal(call.peerLabel, it) }
        }
    }

    fun toggleMute() {
        val muted = NhCallSession.toggleMute()
        onEngine { media.setMuted(muted) }
    }

    fun toggleVideo() {
        val on = NhCallSession.toggleVideo()
        onEngine { media.setCameraOn(on) }
    }

    /** The network or DarkIRC came back: our addresses may have changed. */
    fun onReconnected() =
        onEngine {
            if (NhCallSession.snapshot.value?.isLivePhase() == true) media.regatherIce()
        }

    fun attachRemoteSurface(surface: Surface?) = media.attachRemoteSurface(surface)

    fun setUiCameraAttached(attached: Boolean) = media.setUiCameraAttached(attached)

    fun pushCameraFrame(frame: CameraFrame) = media.pushCameraFrame(frame)

    fun clearEnded() {
        synchronized(ringLock) {
            if (NhCallSession.snapshot.value?.phase != NhCallSession.Phase.Ended) return
            endedClearJob?.cancel()
            NhCallRinger.stopRing()
            presence.hide()
            NhCallSession.clear()
        }
    }

    private fun onEngine(action: () -> Unit) {
        scope.launch(engineThread) { action() }
    }

    /** Says once that a contact with another version of the app tried to call. */
    private fun onUnreadableFrame(
        peerLabel: String,
        wire: String,
    ) {
        val callId = NhCallSignal.callIdOfForeignOffer(wire, nowUnixSeconds())
        if (callId == null) {
            Log.w(TAG, "RX call frame dropped (expired, malformed or of another version)")
        } else if (NhCallSession.refuse(peerLabel, callId)) {
            record(peerLabel, ChatText.CALL_MISSED_UPDATE_NEEDED)
        }
    }

    private fun onCandidate(
        peerLabel: String,
        callId: String,
        wire: String,
    ) {
        if (NhCallSession.ownsCandidate(peerLabel, callId)) {
            media.applySignal(wire)
        } else if (!NhCallSession.isTerminated(peerLabel, callId)) {
            // DarkIRC can hand us a candidate just before its offer.
            earlyCandidates.hold(peerLabel, callId, wire)
        }
    }

    private fun onLifecycleFrame(
        peerLabel: String,
        frame: NhCallSignal.Frame,
        wire: String,
    ) {
        val ice = iceConfig()
        val transition = NhCallSession.applyIncoming(peerLabel, frame, ice)
        Log.i(TAG, "RX ${frame.kind} callId=${frame.callId} transition=$transition")
        when (transition) {
            NhCallSession.Transition.IncomingOffer -> {
                ring(peerLabel, frame, wire, ice)
            }

            NhCallSession.Transition.RemoteRinging -> {
                media.applySignal(wire)
                record(peerLabel, ChatText.CALL_RINGING)
            }

            NhCallSession.Transition.Answered -> {
                answered(peerLabel, frame.callId, wire)
            }

            NhCallSession.Transition.EndedByPeer -> {
                stopped(peerLabel, frame.callId, ChatText.CALL_ENDED)
            }

            NhCallSession.Transition.RejectedByPeer -> {
                stopped(peerLabel, frame.callId, ChatText.CALL_DECLINED)
            }

            NhCallSession.Transition.Ignored -> {}
        }
    }

    /** Rings only once the engine took the offer, so a forged or broken one stays silent. */
    private fun ring(
        peerLabel: String,
        frame: NhCallSignal.Frame,
        wire: String,
        ice: NhCallIceConfig,
    ) {
        endedClearJob?.cancel()
        if (!media.prepareIncoming(peerLabel, frame.callId, wire, ice)) {
            // Null when the user already declined it.
            val call = NhCallSession.end(frame.callId) ?: return
            if (call.phase == NhCallSession.Phase.Active) cleanUp() else NhCallSession.clear()
            record(peerLabel, ChatText.CALL_MISSED_REASON, call.setupProblem())
            return
        }
        earlyCandidates.take(peerLabel, frame.callId).forEach(media::applySignal)
        synchronized(ringLock) {
            // The call screen is up since the offer came in, so the user may have answered or declined.
            if (NhCallSession.snapshot.value?.phase != NhCallSession.Phase.Incoming) return
            NhCallRinger.startRing(frame.video)
            presence.show(peerLabel, frame.video, ringing = true, incoming = true)
        }
        record(peerLabel, if (frame.video) ChatText.CALL_INCOMING_VIDEO else ChatText.CALL_INCOMING_AUDIO)
    }

    private fun answered(
        peerLabel: String,
        callId: String,
        wire: String,
    ) {
        val video = NhCallSession.snapshot.value?.video == true
        if (!media.applyAnswer(callId, wire, video)) {
            failed(callId)
            return
        }
        NhCallRinger.stopRing()
        presence.show(peerLabel, video, ringing = false, incoming = false)
        record(peerLabel, ChatText.CALL_ANSWERED)
    }

    private fun failed(callId: String) {
        val call = NhCallSession.end(callId) ?: return
        media.stop(callId, sayGoodbye = true)?.let { sendSignal(call.peerLabel, it) }
        cleanUp()
        record(call.peerLabel, call.setupProblem())
    }

    private fun NhCallSession.Snapshot.setupProblem(): ChatText =
        icePolicySummary.takeIf { it == NhCallIceConfig.RELAY_MISSING } ?: ChatText.CALL_SETUP_FAILED

    private fun endedByEngine(
        callId: String,
        reason: RtcCallEndReason,
    ) {
        val call = NhCallSession.end(callId) ?: return
        stopped(
            call.peerLabel,
            callId,
            when (reason) {
                RtcCallEndReason.LOCAL, RtcCallEndReason.PEER_HUNG_UP -> ChatText.CALL_ENDED
                RtcCallEndReason.PEER_REJECTED -> ChatText.CALL_DECLINED
                RtcCallEndReason.CONNECTION_LOST -> ChatText.CALL_CONNECTION_LOST
                RtcCallEndReason.VERIFICATION_FAILED -> ChatText.CALL_TAMPERED
            },
        )
    }

    private fun record(
        peerLabel: String,
        text: ChatText,
    ) = record(peerLabel, text, null)

    private fun stopped(
        peerLabel: String,
        callId: String,
        message: ChatText,
    ) {
        media.stop(callId, sayGoodbye = false)
        cleanUp()
        record(peerLabel, message)
    }

    private fun cleanUp() {
        synchronized(ringLock) {
            // The next call may ring already.
            if (NhCallSession.snapshot.value?.isLivePhase() == true) return
            NhCallRinger.stopRing()
            NhCallCameraLifecycle.pause()
            presence.hide()
            endedClearJob?.cancel()
            endedClearJob =
                scope.launch {
                    delay(ENDED_CALL_CLEAR_DELAY_MS)
                    clearEnded()
                }
        }
    }

    private fun randomCallId(): String {
        val bytes = ByteArray(CALL_ID_BYTES)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

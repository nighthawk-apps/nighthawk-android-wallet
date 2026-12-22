package com.nighthawkapps.lib.android.sdk.chat.call

import com.nighthawkapps.lib.android.sdk.chat.ChatText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The call the UI shows, driven by `NHCALL2:` frames and by what the call engine reports.
 *
 * Remembers the calls each peer ended, so a frame that DarkIRC replays or delivers late cannot make
 * the phone ring again.
 */
// Many small steps over one shared state, which belongs in one place.
@Suppress("TooManyFunctions")
object NhCallSession {
    internal const val MAX_TERMINATED_CALLS_PER_PEER = 64

    enum class Phase { Idle, Outgoing, Incoming, Active, Ended }

    enum class Transition {
        IncomingOffer,
        RemoteRinging,
        Answered,
        EndedByPeer,
        RejectedByPeer,
        Ignored,
    }

    /** What the engine reports about a running call. */
    data class LiveMedia(
        val linked: Boolean = false,
        val sasCode: String? = null,
        val peerMuted: Boolean = false,
        val peerCameraOn: Boolean = true,
        /** Width over height of the peer's upright picture, once one was decoded. */
        val peerVideoAspect: Float? = null,
        val audioTxFrames: Long = 0,
        /** Received 20 ms frames that were not plain silence. */
        val audioRxFrames: Long = 0,
        val videoTxFrames: Long = 0,
        val videoRxFrames: Long = 0,
    )

    data class Snapshot(
        val phase: Phase,
        val peerLabel: String,
        val callId: String,
        val video: Boolean,
        val peerRinging: Boolean = false,
        val muted: Boolean = false,
        val videoEnabled: Boolean = video,
        val icePolicySummary: ChatText = NhCallIceConfig.RELAY_MISSING,
        val media: LiveMedia = LiveMedia(),
    ) {
        val mediaLinked: Boolean get() = media.linked && isLivePhase()

        /** Six digits both people compare by voice. */
        val sasCode: String? get() = media.sasCode

        internal fun isLivePhase(): Boolean = phase != Phase.Ended && phase != Phase.Idle
    }

    private val lock = Any()

    /** Ended call ids by peer, oldest first. Keyed by peer so nobody can end or evict another peer's call. */
    private val terminatedCallIds = HashMap<String, LinkedHashSet<String>>()
    private val _snapshot = MutableStateFlow<Snapshot?>(null)
    val snapshot: StateFlow<Snapshot?> = _snapshot.asStateFlow()

    /** False while another call is live. */
    fun beginOutgoing(
        peerLabel: String,
        callId: String,
        video: Boolean,
        iceConfig: NhCallIceConfig = NhCallIceConfig(),
    ): Boolean = begin(Phase.Outgoing, peerLabel, callId, video, iceConfig)

    /** Applies a frame from [peerLabel]. Candidates change nothing here: see [ownsCandidate]. */
    fun applyIncoming(
        peerLabel: String,
        frame: NhCallSignal.Frame,
        iceConfig: NhCallIceConfig = NhCallIceConfig(),
    ): Transition =
        synchronized(lock) {
            when (frame.kind) {
                NhCallSignal.Kind.Offer -> {
                    val rings =
                        !isTerminatedLocked(peerLabel, frame.callId) &&
                            begin(Phase.Incoming, peerLabel, frame.callId, frame.video, iceConfig)
                    if (rings) Transition.IncomingOffer else Transition.Ignored
                }

                NhCallSignal.Kind.Ringing -> {
                    updateOutgoingLocked(peerLabel, frame.callId, Transition.RemoteRinging) {
                        it.copy(peerRinging = true)
                    }
                }

                NhCallSignal.Kind.Answer -> {
                    updateOutgoingLocked(peerLabel, frame.callId, Transition.Answered) {
                        val video = it.video && frame.video
                        it.copy(phase = Phase.Active, video = video, videoEnabled = it.videoEnabled && video)
                    }
                }

                NhCallSignal.Kind.Hangup -> {
                    applyTerminationLocked(peerLabel, frame.callId, Transition.EndedByPeer)
                }

                NhCallSignal.Kind.Reject -> {
                    applyTerminationLocked(peerLabel, frame.callId, Transition.RejectedByPeer)
                }

                NhCallSignal.Kind.Candidate -> {
                    Transition.Ignored
                }
            }
        }

    /** Whether the live call takes candidates for [callId] from [peerLabel]. */
    fun ownsCandidate(
        peerLabel: String,
        callId: String,
    ): Boolean = synchronized(lock) { liveCallLocked(peerLabel, callId) != null }

    /** Takes the ringing call, as audio only when [withVideo] is false. Null when nothing rings any more. */
    fun accept(withVideo: Boolean? = null): Snapshot? =
        synchronized(lock) {
            val current = _snapshot.value?.takeIf { it.phase == Phase.Incoming } ?: return null
            val video = current.video && withVideo != false
            current.copy(phase = Phase.Active, video = video, videoEnabled = video).also { _snapshot.value = it }
        }

    /** Ends the live call, if any, and returns it as it was. With [callId], only that call. */
    fun end(callId: String? = null): Snapshot? =
        synchronized(lock) {
            val current = _snapshot.value?.takeIf { it.isLivePhase() } ?: return null
            if (callId != null && current.callId != callId) return null
            rememberTerminatedLocked(current.peerLabel, current.callId)
            _snapshot.value = current.ended()
            current
        }

    fun toggleMute(): Boolean =
        synchronized(lock) {
            val current = _snapshot.value ?: return false
            if (current.phase == Phase.Active || current.phase == Phase.Outgoing) {
                _snapshot.value = current.copy(muted = !current.muted)
            }
            _snapshot.value?.muted == true
        }

    fun toggleVideo(): Boolean =
        synchronized(lock) {
            val current = _snapshot.value ?: return false
            if (current.phase == Phase.Active || current.phase == Phase.Outgoing) {
                _snapshot.value = current.copy(videoEnabled = !current.videoEnabled)
            }
            _snapshot.value?.videoEnabled == true
        }

    /** True when [peerLabel] hung up or rejected [callId], or this side ended it. */
    fun isTerminated(
        peerLabel: String,
        callId: String,
    ): Boolean = synchronized(lock) { isTerminatedLocked(peerLabel, callId) }

    /** Marks a call that cannot be taken. False when it was marked before. */
    fun refuse(
        peerLabel: String,
        callId: String,
    ): Boolean =
        synchronized(lock) {
            if (isTerminatedLocked(peerLabel, callId)) return false
            rememberTerminatedLocked(peerLabel, callId)
            true
        }

    fun updateLiveMedia(
        callId: String,
        media: LiveMedia,
    ) {
        synchronized(lock) {
            val current = _snapshot.value?.takeIf { it.callId == callId && it.isLivePhase() } ?: return
            _snapshot.value = current.copy(media = media)
        }
    }

    /** Forgets the call that ended. A live one stays. */
    fun clear() {
        synchronized(lock) {
            if (_snapshot.value?.isLivePhase() != true) _snapshot.value = null
        }
    }

    internal fun resetForTesting() {
        synchronized(lock) {
            _snapshot.value = null
            terminatedCallIds.clear()
        }
    }

    private fun begin(
        phase: Phase,
        peerLabel: String,
        callId: String,
        video: Boolean,
        iceConfig: NhCallIceConfig,
    ): Boolean =
        synchronized(lock) {
            if (_snapshot.value?.isLivePhase() == true) return false
            _snapshot.value = Snapshot(phase, peerLabel, callId, video, icePolicySummary = iceConfig.policySummary())
            true
        }

    private fun liveCallLocked(
        peerLabel: String,
        callId: String,
    ): Snapshot? = _snapshot.value?.takeIf { it.isLivePhase() && it.peerLabel == peerLabel && it.callId == callId }

    private fun updateOutgoingLocked(
        peerLabel: String,
        callId: String,
        transition: Transition,
        change: (Snapshot) -> Snapshot,
    ): Transition {
        val current = liveCallLocked(peerLabel, callId)?.takeIf { it.phase == Phase.Outgoing }
        val changed = current?.let(change)
        if (changed == null || changed == current) return Transition.Ignored
        _snapshot.value = changed
        return transition
    }

    /**
     * A peer's hangup or reject. DarkIRC delivers in DAG order, not send order, so it can arrive
     * before the offer it cancels. It is remembered even with no call in progress, or the late
     * offer would ring for a dead call.
     */
    private fun applyTerminationLocked(
        peerLabel: String,
        callId: String,
        ended: Transition,
    ): Transition {
        rememberTerminatedLocked(peerLabel, callId)
        val current = liveCallLocked(peerLabel, callId) ?: return Transition.Ignored
        _snapshot.value = current.ended()
        return ended
    }

    private fun Snapshot.ended() = copy(phase = Phase.Ended, peerRinging = false)

    private fun isTerminatedLocked(
        peerLabel: String,
        callId: String,
    ): Boolean = terminatedCallIds[peerLabel]?.contains(callId) == true

    private fun rememberTerminatedLocked(
        peerLabel: String,
        callId: String,
    ) {
        val ids = terminatedCallIds.getOrPut(peerLabel) { LinkedHashSet() }
        if (ids.add(callId) && ids.size > MAX_TERMINATED_CALLS_PER_PEER) {
            ids.remove(ids.first())
        }
    }
}

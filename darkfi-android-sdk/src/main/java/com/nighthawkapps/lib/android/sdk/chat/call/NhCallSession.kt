package com.nighthawkapps.lib.android.sdk.chat.call

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-app call state driven by `NHCALL1:` frames.
 *
 * Enforces EventGraph replay protection via a bounded set of terminated calls per peer,
 * tracks ICE/TURN relay preferences and trickled remote candidates, and derives
 * a symmetric SAS once real DTLS fingerprints are negotiated.
 * Audio/video RTP transport is not attached yet (`mediaLinked = false`).
 */
object NhCallSession {
    internal const val MAX_TERMINATED_CALLS_PER_PEER = 64
    internal const val MAX_REMOTE_CANDIDATES = 64

    enum class Phase { Idle, Outgoing, Incoming, Active, Ended }

    enum class Transition {
        IncomingOffer,
        RemoteRinging,
        Answered,
        EndedByPeer,
        RejectedByPeer,
        Ignored,
    }

    data class Snapshot(
        val phase: Phase,
        val peerLabel: String,
        val callId: String,
        val video: Boolean,
        val mediaLinked: Boolean = false,
        val peerRinging: Boolean = false,
        val muted: Boolean = false,
        val videoEnabled: Boolean = video,
        val localDtlsFpHex: String = "",
        val remoteUfrag: String = "",
        val remoteDtlsFpHex: String = "",
        val remoteCandidates: List<NhCallSignal.IceCandidate> = emptyList(),
        val sasCode: String? = null,
        val icePolicySummary: String = NhCallIceConfig.RELAY_MISSING,
        val turnPreferred: Boolean = true,
        val audioTxFrames: Long = 0,
        val audioRxFrames: Long = 0,
        val videoTxFrames: Long = 0,
        val videoRxFrames: Long = 0,
    ) {
        internal fun isLivePhase(): Boolean = phase != Phase.Ended && phase != Phase.Idle
    }

    private val lock = Any()

    /** Ended call ids by peer, oldest first. Keyed by peer so nobody can end or evict another peer's call. */
    private val terminatedCallIds = HashMap<String, LinkedHashSet<String>>()
    private val _snapshot = MutableStateFlow<Snapshot?>(null)
    val snapshot: StateFlow<Snapshot?> = _snapshot.asStateFlow()

    fun beginOutgoing(
        peerLabel: String,
        callId: String,
        video: Boolean,
        localDtlsFpHex: String = "",
        iceConfig: NhCallIceConfig = NhCallIceConfig(),
    ) {
        synchronized(lock) {
            _snapshot.value =
                Snapshot(
                    phase = Phase.Outgoing,
                    peerLabel = peerLabel,
                    callId = callId,
                    video = video,
                    mediaLinked = false,
                    peerRinging = false,
                    muted = false,
                    videoEnabled = video,
                    localDtlsFpHex = localDtlsFpHex,
                    icePolicySummary = iceConfig.policySummary(),
                    turnPreferred = iceConfig.prefersTurnRelay,
                )
        }
    }

    fun applyIncoming(
        peerLabel: String,
        frame: NhCallSignal.Frame,
        isOutgoing: Boolean,
        iceConfig: NhCallIceConfig = NhCallIceConfig(),
    ): Transition =
        synchronized(lock) {
            val current = _snapshot.value
            when (frame.kind) {
                NhCallSignal.Kind.Offer -> {
                    if (isOutgoing) return@synchronized Transition.Ignored
                    if (isTerminatedLocked(peerLabel, frame.callId)) return@synchronized Transition.Ignored
                    if (current != null && current.phase != Phase.Idle && current.phase != Phase.Ended) {
                        return@synchronized Transition.Ignored
                    }
                    _snapshot.value =
                        Snapshot(
                            phase = Phase.Incoming,
                            peerLabel = peerLabel,
                            callId = frame.callId,
                            video = frame.video,
                            mediaLinked = false,
                            peerRinging = false,
                            muted = false,
                            videoEnabled = frame.video,
                            remoteUfrag = frame.iceUfrag,
                            remoteDtlsFpHex = frame.dtlsFpHex,
                            icePolicySummary = iceConfig.policySummary(),
                            turnPreferred = iceConfig.prefersTurnRelay,
                        )
                    Transition.IncomingOffer
                }

                NhCallSignal.Kind.Ringing -> {
                    if (current.matchesIncomingPeer(peerLabel, frame.callId, isOutgoing) &&
                        current!!.phase == Phase.Outgoing &&
                        !current.peerRinging
                    ) {
                        _snapshot.value = current.copy(peerRinging = true)
                        Transition.RemoteRinging
                    } else {
                        Transition.Ignored
                    }
                }

                NhCallSignal.Kind.Answer -> {
                    if (current.matchesIncomingPeer(peerLabel, frame.callId, isOutgoing) &&
                        current!!.phase == Phase.Outgoing
                    ) {
                        val sas = NhCallSignal.deriveSas(frame.callId, current.localDtlsFpHex, frame.dtlsFpHex)
                        _snapshot.value =
                            current.copy(
                                phase = Phase.Active,
                                videoEnabled = current.video && frame.video,
                                remoteUfrag = frame.iceUfrag,
                                remoteDtlsFpHex = frame.dtlsFpHex,
                                sasCode = sas,
                            )
                        Transition.Answered
                    } else {
                        Transition.Ignored
                    }
                }

                NhCallSignal.Kind.Hangup -> {
                    applyTerminationLocked(peerLabel, frame.callId, isOutgoing, Transition.EndedByPeer)
                }

                NhCallSignal.Kind.Reject -> {
                    applyTerminationLocked(peerLabel, frame.callId, isOutgoing, Transition.RejectedByPeer)
                }
            }
        }

    fun applyCandidate(
        peerLabel: String,
        candidate: NhCallSignal.IceCandidate,
        isOutgoing: Boolean,
        iceConfig: NhCallIceConfig = NhCallIceConfig(),
    ): Boolean =
        synchronized(lock) {
            if (isOutgoing) return@synchronized false
            val current = _snapshot.value ?: return@synchronized false
            if (current.callId != candidate.callId || current.peerLabel != peerLabel) return@synchronized false
            if (current.phase == Phase.Idle || current.phase == Phase.Ended) return@synchronized false
            if (!iceConfig.allowsCandidate(candidate.candidateType)) return@synchronized false
            val duplicate = current.remoteCandidates.any { existing -> existing.sameEndpoint(candidate) }
            if (duplicate) return@synchronized false
            val preferRelay =
                iceConfig.prefersTurnRelay && candidate.candidateType == NhCallSignal.IceCandidateType.Relay
            val canReplaceTrailingNonRelay =
                preferRelay &&
                    current.remoteCandidates.lastOrNull()?.candidateType != NhCallSignal.IceCandidateType.Relay
            if (current.remoteCandidates.size >= MAX_REMOTE_CANDIDATES && !canReplaceTrailingNonRelay) {
                return@synchronized false
            }
            val updated =
                if (preferRelay) {
                    (listOf(candidate) + current.remoteCandidates).take(MAX_REMOTE_CANDIDATES)
                } else {
                    (current.remoteCandidates + candidate).take(MAX_REMOTE_CANDIDATES)
                }
            _snapshot.value = current.copy(remoteCandidates = updated)
            true
        }

    fun acceptsRemoteCandidate(
        peerLabel: String,
        candidate: NhCallSignal.IceCandidate,
        isOutgoing: Boolean,
        iceConfig: NhCallIceConfig = NhCallIceConfig(),
    ): Boolean =
        synchronized(lock) {
            if (isOutgoing) return@synchronized false
            val current = _snapshot.value ?: return@synchronized false
            if (current.callId != candidate.callId || current.peerLabel != peerLabel) return@synchronized false
            if (current.phase == Phase.Idle || current.phase == Phase.Ended) return@synchronized false
            if (!iceConfig.allowsCandidate(candidate.candidateType)) return@synchronized false
            current.remoteCandidates.size < MAX_REMOTE_CANDIDATES ||
                current.remoteCandidates.any { existing -> existing.sameEndpoint(candidate) }
        }

    fun accept(
        withVideo: Boolean? = null,
        localDtlsFpHex: String = "",
    ) {
        synchronized(lock) {
            val current = _snapshot.value ?: return
            if (current.phase != Phase.Incoming) return
            val negotiatedVideo = current.video && (withVideo ?: current.video)
            val effectiveLocalFp = localDtlsFpHex.ifEmpty { current.localDtlsFpHex }
            val sas = NhCallSignal.deriveSas(current.callId, effectiveLocalFp, current.remoteDtlsFpHex)
            _snapshot.value =
                current.copy(
                    phase = Phase.Active,
                    videoEnabled = negotiatedVideo,
                    localDtlsFpHex = effectiveLocalFp,
                    sasCode = sas,
                )
        }
    }

    fun end() {
        synchronized(lock) {
            val current = _snapshot.value ?: return
            rememberTerminatedLocked(current.peerLabel, current.callId)
            _snapshot.value = current.copy(phase = Phase.Ended, mediaLinked = false, peerRinging = false)
        }
    }

    fun toggleMute() {
        synchronized(lock) {
            val current = _snapshot.value ?: return
            if (current.phase == Phase.Active || current.phase == Phase.Outgoing) {
                _snapshot.value = current.copy(muted = !current.muted)
            }
        }
    }

    fun toggleVideo() {
        synchronized(lock) {
            val current = _snapshot.value ?: return
            if (current.phase == Phase.Active || current.phase == Phase.Outgoing) {
                _snapshot.value = current.copy(videoEnabled = !current.videoEnabled)
            }
        }
    }

    /** True when [peerLabel] hung up or rejected [callId], or this side ended it. */
    fun isTerminated(
        peerLabel: String,
        callId: String,
    ): Boolean = synchronized(lock) { isTerminatedLocked(peerLabel, callId) }

    fun updateLiveMedia(
        callId: String,
        mediaLinked: Boolean,
        localDtlsFpHex: String? = null,
        sasCode: String? = null,
        audioTxFrames: Long = 0,
        audioRxFrames: Long = 0,
        videoTxFrames: Long = 0,
        videoRxFrames: Long = 0,
    ) {
        synchronized(lock) {
            val current = _snapshot.value ?: return
            if (current.callId != callId) return
            val nextFp = localDtlsFpHex?.takeIf { it.isNotBlank() } ?: current.localDtlsFpHex
            val nextSas =
                sasCode ?: NhCallSignal.deriveSas(current.callId, nextFp, current.remoteDtlsFpHex) ?: current.sasCode
            _snapshot.value =
                current.copy(
                    mediaLinked = mediaLinked,
                    localDtlsFpHex = nextFp,
                    sasCode = nextSas,
                    audioTxFrames = audioTxFrames,
                    audioRxFrames = audioRxFrames,
                    videoTxFrames = videoTxFrames,
                    videoRxFrames = videoRxFrames,
                )
        }
    }

    fun clear() {
        synchronized(lock) {
            _snapshot.value = null
        }
    }

    internal fun resetForTesting() {
        synchronized(lock) {
            _snapshot.value = null
            terminatedCallIds.clear()
        }
    }

    /**
     * A peer's hangup or reject. DarkIRC delivers in DAG order, not send order, so it can arrive
     * before the offer it cancels. It is remembered even with no call in progress, or the late
     * offer would ring for a dead call.
     */
    private fun applyTerminationLocked(
        peerLabel: String,
        callId: String,
        isOutgoing: Boolean,
        ended: Transition,
    ): Transition {
        if (isOutgoing) return Transition.Ignored
        rememberTerminatedLocked(peerLabel, callId)
        val current = _snapshot.value
        if (!current.matchesIncomingPeer(peerLabel, callId, isOutgoing) || !current!!.isLivePhase()) {
            return Transition.Ignored
        }
        _snapshot.value = current.copy(phase = Phase.Ended, mediaLinked = false, peerRinging = false)
        return ended
    }

    private fun isTerminatedLocked(
        peerLabel: String,
        callId: String,
    ): Boolean = terminatedCallIds[peerLabel]?.contains(callId) == true

    private fun rememberTerminatedLocked(
        peerLabel: String,
        callId: String,
    ) {
        if (callId.isBlank()) return
        val ids = terminatedCallIds.getOrPut(peerLabel) { LinkedHashSet() }
        if (ids.add(callId) && ids.size > MAX_TERMINATED_CALLS_PER_PEER) {
            ids.remove(ids.first())
        }
    }
}

private fun NhCallSession.Snapshot?.matchesIncomingPeer(
    peerLabel: String,
    callId: String,
    isOutgoing: Boolean,
): Boolean {
    if (isOutgoing || this == null) return false
    return this.peerLabel == peerLabel && this.callId == callId
}

private fun NhCallSignal.IceCandidate.sameEndpoint(other: NhCallSignal.IceCandidate): Boolean {
    if (address != other.address || port != other.port) return false
    return transport == other.transport && candidateType == other.candidateType
}

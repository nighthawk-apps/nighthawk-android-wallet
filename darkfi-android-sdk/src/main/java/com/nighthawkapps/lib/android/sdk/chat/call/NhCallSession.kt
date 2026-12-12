package com.nighthawkapps.lib.android.sdk.chat.call

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-app call state driven by `NHCALL1:` frames.
 *
 * Enforces EventGraph replay protection via a bounded `terminatedCallIds` set,
 * tracks ICE/TURN relay preferences and trickled remote candidates, and derives
 * a symmetric SAS once real DTLS fingerprints are negotiated.
 * Audio/video RTP transport is not attached yet (`mediaLinked = false`).
 */
object NhCallSession {
    private const val MAX_TERMINATED_CALL_IDS = 256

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
    )

    private val lock = Any()
    private val terminatedCallIds = LinkedHashSet<String>()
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
                    if (frame.callId in terminatedCallIds) return@synchronized Transition.Ignored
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
                    if (!isOutgoing &&
                        current != null &&
                        current.callId == frame.callId &&
                        current.phase == Phase.Outgoing &&
                        !current.peerRinging
                    ) {
                        _snapshot.value = current.copy(peerRinging = true)
                        Transition.RemoteRinging
                    } else {
                        Transition.Ignored
                    }
                }

                NhCallSignal.Kind.Answer -> {
                    if (!isOutgoing &&
                        current != null &&
                        current.callId == frame.callId &&
                        current.phase == Phase.Outgoing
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
                    rememberTerminatedLocked(frame.callId)
                    if (!isOutgoing &&
                        current != null &&
                        current.callId == frame.callId &&
                        current.phase != Phase.Ended &&
                        current.phase != Phase.Idle
                    ) {
                        _snapshot.value = current.copy(phase = Phase.Ended, mediaLinked = false, peerRinging = false)
                        Transition.EndedByPeer
                    } else {
                        Transition.Ignored
                    }
                }

                NhCallSignal.Kind.Reject -> {
                    rememberTerminatedLocked(frame.callId)
                    if (!isOutgoing &&
                        current != null &&
                        current.callId == frame.callId &&
                        current.phase != Phase.Ended &&
                        current.phase != Phase.Idle
                    ) {
                        _snapshot.value = current.copy(phase = Phase.Ended, mediaLinked = false, peerRinging = false)
                        Transition.RejectedByPeer
                    } else {
                        Transition.Ignored
                    }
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
            val duplicate =
                current.remoteCandidates.any { existing ->
                    existing.address == candidate.address &&
                        existing.port == candidate.port &&
                        existing.transport == candidate.transport &&
                        existing.candidateType == candidate.candidateType
                }
            if (duplicate) return@synchronized false
            val updated =
                if (iceConfig.prefersTurnRelay && candidate.candidateType == NhCallSignal.IceCandidateType.Relay) {
                    listOf(candidate) + current.remoteCandidates
                } else {
                    current.remoteCandidates + candidate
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
            iceConfig.allowsCandidate(candidate.candidateType)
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
            rememberTerminatedLocked(current.callId)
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

    fun isTerminated(callId: String): Boolean = synchronized(lock) { callId in terminatedCallIds }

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

    private fun rememberTerminatedLocked(callId: String) {
        if (callId.isBlank()) return
        if (terminatedCallIds.add(callId) && terminatedCallIds.size > MAX_TERMINATED_CALL_IDS) {
            val it = terminatedCallIds.iterator()
            if (it.hasNext()) {
                it.next()
                it.remove()
            }
        }
    }
}

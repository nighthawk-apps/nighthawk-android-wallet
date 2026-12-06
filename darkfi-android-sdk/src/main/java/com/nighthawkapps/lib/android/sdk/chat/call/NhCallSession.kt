package com.nighthawkapps.lib.android.sdk.chat.call

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-app call state driven by `NHCALL1:` frames.
 * Audio/video RTP is not attached yet (`mediaLinked = false`).
 */
object NhCallSession {
    enum class Phase { Idle, Outgoing, Incoming, Active, Ended }

    data class Snapshot(
        val phase: Phase,
        val peerLabel: String,
        val callId: String,
        val video: Boolean,
        val mediaLinked: Boolean = false,
    )

    private val _snapshot = MutableStateFlow<Snapshot?>(null)
    val snapshot: StateFlow<Snapshot?> = _snapshot.asStateFlow()

    fun beginOutgoing(peerLabel: String, callId: String, video: Boolean) {
        _snapshot.value = Snapshot(Phase.Outgoing, peerLabel, callId, video)
    }

    fun applyIncoming(peerLabel: String, frame: NhCallSignal.Frame, isOutgoing: Boolean) {
        val current = _snapshot.value
        when (frame.kind) {
            NhCallSignal.Kind.Offer -> {
                if (!isOutgoing && (current == null || current.phase == Phase.Idle || current.phase == Phase.Ended)) {
                    _snapshot.value = Snapshot(Phase.Incoming, peerLabel, frame.callId, frame.video)
                }
            }
            NhCallSignal.Kind.Answer -> {
                if (current != null && current.callId == frame.callId && current.phase == Phase.Outgoing) {
                    _snapshot.value = current.copy(phase = Phase.Active)
                }
            }
            NhCallSignal.Kind.Ringing -> Unit
            NhCallSignal.Kind.Hangup, NhCallSignal.Kind.Reject -> {
                if (current != null && current.callId == frame.callId) {
                    _snapshot.value = current.copy(phase = Phase.Ended)
                }
            }
        }
    }

    fun accept() {
        val current = _snapshot.value ?: return
        if (current.phase == Phase.Incoming) {
            _snapshot.value = current.copy(phase = Phase.Active)
        }
    }

    fun end() {
        val current = _snapshot.value ?: return
        _snapshot.value = current.copy(phase = Phase.Ended)
    }

    fun clear() {
        _snapshot.value = null
    }
}

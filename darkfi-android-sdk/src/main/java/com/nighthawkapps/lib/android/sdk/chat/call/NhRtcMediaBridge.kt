package com.nighthawkapps.lib.android.sdk.chat.call

import android.content.Context
import android.view.Surface
import com.nighthawkapps.lib.android.sdk.net.SocksAuthCredentials
import com.nighthawkapps.lib.android.sdk.net.TransportNative
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.uniffi.blackhawk_rtc.CallEngine
import com.nighthawkapps.lib.uniffi.blackhawk_rtc.RtcCallEndReason
import com.nighthawkapps.lib.uniffi.blackhawk_rtc.RtcCallStatus
import com.nighthawkapps.lib.uniffi.blackhawk_rtc.RtcEngineCallState
import com.nighthawkapps.lib.uniffi.blackhawk_rtc.RtcEngineConfig
import com.nighthawkapps.lib.uniffi.blackhawk_rtc.RtcEngineIcePolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

private const val STATUS_INTERVAL_MS = 100L

/** Connects the native call engine to the microphone, the speaker, the camera and the screen. */
// Many small steps over one shared state, which belongs in one place.
@Suppress("TooManyFunctions")
internal class NhRtcMediaBridge(
    private val context: Context,
    private val scope: CoroutineScope,
) : CallMedia {
    /** Everything that belongs to one call and goes away with it. */
    private class ActiveCall(
        val engine: CallEngine,
        val peerLabel: String,
        val callId: String,
    ) {
        @Volatile var cameraOn = true
        var statusJob: Job? = null
        var audio: NhAndroidAudioEngine? = null

        @Volatile var video: NhAndroidVideoBridge? = null
        val audioTxFrames = AtomicLong()
        val audioRxFrames = AtomicLong()
        val videoTxFrames = AtomicLong()
        val videoRxFrames = AtomicLong()
    }

    @Volatile
    private var active: ActiveCall? = null

    /** Guards the two UI attachments, which may come before the call has video. */
    private val uiLock = Any()
    private var remoteSurface: Surface? = null
    private var uiCameraAttached = false

    @Volatile
    override var listener: CallMedia.Listener? = null

    override fun startOutgoing(
        peerLabel: String,
        callId: String,
        video: Boolean,
        iceConfig: NhCallIceConfig,
    ): Boolean = begin(peerLabel, callId, iceConfig) { it.startOutgoing(callId, video) }

    override fun prepareIncoming(
        peerLabel: String,
        callId: String,
        offerWire: String,
        iceConfig: NhCallIceConfig,
    ): Boolean = begin(peerLabel, callId, iceConfig) { it.applySignal(offerWire) }

    override fun acceptIncoming(
        callId: String,
        video: Boolean,
    ): Boolean = goLive(callId, video) { it.acceptIncoming(video) }

    override fun applyAnswer(
        callId: String,
        wire: String,
        video: Boolean,
    ): Boolean = goLive(callId, video) { it.applySignal(wire) }

    override fun applySignal(wire: String) {
        val engine = active?.engine ?: return
        attempt("signal") { engine.applySignal(wire) }
    }

    override fun setMuted(muted: Boolean) {
        active?.engine?.setMuted(muted)
    }

    override fun setCameraOn(on: Boolean) {
        val call = active ?: return
        call.cameraOn = on
        call.engine.setCameraOn(on)
        call.video?.setCameraOn(on)
    }

    override fun regatherIce() {
        active?.engine?.regatherIce()
    }

    override fun stop(
        callId: String,
        sayGoodbye: Boolean,
    ): String? =
        active
            ?.takeIf { it.callId == callId }
            ?.let(::finish)
            ?.takeIf { sayGoodbye }

    /** Returns the frame that tells the peer, unless the peer ended the call. */
    private fun finish(call: ActiveCall): String? {
        active = null
        call.statusJob?.cancel()
        call.audio?.stop()
        call.video?.stop()
        val goodbye = call.engine.end()
        call.engine.close()
        return goodbye
    }

    override fun attachRemoteSurface(surface: Surface?) {
        synchronized(uiLock) {
            remoteSurface = surface
            active?.video?.attachRemoteSurface(surface)
        }
    }

    override fun setUiCameraAttached(attached: Boolean) {
        synchronized(uiLock) {
            uiCameraAttached = attached
            active?.video?.setUiCameraAttached(attached)
        }
    }

    override fun pushCameraFrame(frame: CameraFrame) {
        active?.video?.pushCameraFrame(frame)
    }

    private fun begin(
        peerLabel: String,
        callId: String,
        iceConfig: NhCallIceConfig,
        start: (CallEngine) -> Unit,
    ): Boolean {
        // The end of the call before this one may still be waiting for its turn.
        active?.let { old -> finish(old)?.let { listener?.onOutgoingSignal(old.peerLabel, it) } }
        val engine = attempt("setup") { CallEngine(iceConfig.toEngineConfig()) } ?: return false
        if (attempt("start") { start(engine) } == null) {
            engine.close()
            return false
        }
        val call = ActiveCall(engine, peerLabel, callId)
        active = call
        call.statusJob = scope.launch(Dispatchers.IO) { watch(call) }
        return true
    }

    private fun goLive(
        callId: String,
        video: Boolean,
        connect: (CallEngine) -> Unit,
    ): Boolean {
        val call = active?.takeIf { it.callId == callId } ?: return false
        if (attempt("answer") { connect(call.engine) } == null) return false
        call.audio = audioFor(call).apply { start() }
        if (video) {
            synchronized(uiLock) {
                call.video =
                    videoFor(call).apply {
                        setCameraOn(call.cameraOn)
                        attachRemoteSurface(remoteSurface)
                        setUiCameraAttached(uiCameraAttached)
                        start()
                    }
            }
        }
        return true
    }

    private fun audioFor(call: ActiveCall) =
        NhAndroidAudioEngine(
            context = context,
            scope = scope,
            push20ms = { pcm ->
                attempt("microphone") { call.engine.pushAudio(pcm) }?.let { call.audioTxFrames.incrementAndGet() }
            },
            pull20ms = {
                call.engine.pullAudio()?.also { pcm ->
                    if (pcm.any { it != 0.toByte() }) call.audioRxFrames.incrementAndGet()
                }
            },
        )

    private fun videoFor(call: ActiveCall) =
        NhAndroidVideoBridge(
            context = context,
            scope = scope,
            push = { frame ->
                attempt("camera") { call.engine.pushVideo(frame) }?.let { call.videoTxFrames.incrementAndGet() }
            },
            pop = { call.engine.popVideo()?.also { call.videoRxFrames.incrementAndGet() } },
        )

    /** Passes on what the engine reports until the call is over. */
    private suspend fun watch(call: ActiveCall) {
        while (scope.isActive) {
            val status = attempt("status") { call.engine.poll() } ?: return
            status.outgoingSignals.forEach { listener?.onOutgoingSignal(call.peerLabel, it) }
            if (status.state == RtcEngineCallState.ENDED) {
                listener?.onEnded(call.callId, status.endReason ?: RtcCallEndReason.CONNECTION_LOST)
                return
            }
            call.video?.tuneEncoder(status.videoBitrateBps.toInt(), status.keyframeWanted)
            NhCallSession.updateLiveMedia(call.callId, call.liveMedia(status))
            delay(STATUS_INTERVAL_MS)
        }
    }

    private fun ActiveCall.liveMedia(status: RtcCallStatus) =
        NhCallSession.LiveMedia(
            linked = status.mediaLinked,
            sasCode = status.sasCode,
            peerMuted = status.peerMuted,
            peerCameraOn = status.peerCameraOn,
            peerVideoAspect = video?.remoteAspect,
            audioTxFrames = audioTxFrames.get(),
            audioRxFrames = audioRxFrames.get(),
            videoTxFrames = videoTxFrames.get(),
            videoRxFrames = videoRxFrames.get(),
        )

    /** Null when the engine refused, was already released, or its library is missing (JVM tests). */
    @Suppress("TooGenericExceptionCaught")
    private fun <T> attempt(
        step: String,
        action: () -> T,
    ): T? =
        try {
            action()
        } catch (t: Throwable) {
            Twig.warn(t) { "Call engine: $step failed" }
            null
        }

    private fun NhCallIceConfig.toEngineConfig(): RtcEngineConfig {
        val proxyAuth =
            relayProxyAuth(
                relaySocksPort = relaySocksPort,
                useInProcessAuth = relaySocksUseInProcessAuth,
                socksAuth = TransportNative::socksAuth,
            )
        return RtcEngineConfig(
            icePolicy =
                if (requiresTurnRelay) {
                    RtcEngineIcePolicy.TURN_RELAY_ONLY
                } else {
                    RtcEngineIcePolicy.ALLOW_DIRECT_WITH_WARNING
                },
            iceServers = preferredIceServers(),
            disableDirectConnection = disableDirectConnection,
            turnCredentials = null,
            relaySocksPort = relaySocksPort?.toUShort(),
            relaySocksUsername = proxyAuth?.username,
            relaySocksPassword = proxyAuth?.password,
        )
    }
}

/**
 * RFC 1929 credentials for the relay SOCKS proxy, read only when TURN goes through one.
 *
 * Blackhawk's in-process Tor and Nym proxies refuse unauthenticated SOCKS, so a relayed call
 * that omits these cannot reach TURN. With no credentials the call still fails closed: the proxy
 * rejects it and nothing falls back to plain UDP.
 */
internal fun relayProxyAuth(
    relaySocksPort: Int?,
    useInProcessAuth: Boolean = true,
    socksAuth: () -> SocksAuthCredentials?,
): SocksAuthCredentials? =
    if (relaySocksPort != null && useInProcessAuth) {
        socksAuth()
    } else {
        null
    }

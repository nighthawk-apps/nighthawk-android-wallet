package com.nighthawkapps.lib.android.sdk.chat.call

import android.content.Context
import android.view.Surface
import com.nighthawkapps.lib.android.sdk.net.SocksAuthCredentials
import com.nighthawkapps.lib.android.sdk.net.TransportNative
import com.nighthawkapps.lib.android.sdk.time.nowUnixSeconds
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.uniffi.blackhawk_rtc.CallEngine
import com.nighthawkapps.lib.uniffi.blackhawk_rtc.RtcEngineConfig
import com.nighthawkapps.lib.uniffi.blackhawk_rtc.RtcEngineIcePolicy
import com.nighthawkapps.lib.uniffi.blackhawk_rtc.RtcVideoCodec
import com.nighthawkapps.lib.uniffi.blackhawk_rtc.RtcVideoFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

private const val STATS_POLL_MS = 20L

/**
 * Coordinates the isolated `blackhawk_rtc::CallEngine` UniFFI instance alongside
 * [NhAndroidAudioEngine] and [NhAndroidVideoBridge].
 *
 * Safely falls back to signaling-only when the native `libblackhawk_rtc.so` is not
 * loaded (e.g., Robolectric / desktop JVM unit tests).
 */
class NhRtcMediaBridge(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onOutgoingSignal: (peerLabel: String, wire: String) -> Unit,
) {
    data class StartResult(
        val offerWire: String?,
        val localUfrag: String,
        val localDtlsFpHex: String,
    )

    data class AnswerResult(
        val answerWire: String?,
        val localUfrag: String,
        val localDtlsFpHex: String,
    )

    private val lock = Any()
    private var engine: CallEngine? = null
    private var activePeerLabel: String = ""
    private var activeCallId: String = ""
    private var activeVideo: Boolean = false
    private var mediaPumpingStarted = AtomicBoolean(false)
    private var pollJob: Job? = null
    private var audioEngine: NhAndroidAudioEngine? = null
    private var videoBridge: NhAndroidVideoBridge? = null
    private var attachedSurface: Surface? = null
    private var uiCameraAttached: Boolean = false

    fun startOutgoing(
        peerLabel: String,
        callId: String,
        video: Boolean,
        iceConfig: NhCallIceConfig,
    ): StartResult? {
        val nowUnixS = nowUnixSeconds().toULong()
        val eng = createEngine(video, iceConfig) ?: return null
        return try {
            val offerWire = eng.startOutgoing(callId, nowUnixS, video)
            val fp = eng.localDtlsFingerprintHex()
            val ufrag = eng.localIceUfrag()
            synchronized(lock) {
                stopLocked()
                engine = eng
                activePeerLabel = peerLabel
                activeCallId = callId
                activeVideo = video
            }
            startPollLoop(peerLabel)
            StartResult(offerWire = offerWire, localUfrag = ufrag, localDtlsFpHex = fp)
        } catch (t: Throwable) {
            Twig.warn(t) { "CallEngine startOutgoing failed" }
            runCatching { eng.close() }
            null
        }
    }

    fun prepareIncomingOffer(
        peerLabel: String,
        callId: String,
        offerWire: String,
        video: Boolean,
        iceConfig: NhCallIceConfig,
    ): List<String> {
        val nowUnixS = nowUnixSeconds().toULong()
        val eng = createEngine(video, iceConfig) ?: return emptyList()
        return try {
            val signals = eng.applySignal(offerWire, nowUnixS)
            synchronized(lock) {
                stopLocked()
                engine = eng
                activePeerLabel = peerLabel
                activeCallId = callId
                activeVideo = video
            }
            startPollLoop(peerLabel)
            signals
        } catch (t: Throwable) {
            Twig.warn(t) { "CallEngine prepareIncomingOffer failed" }
            runCatching { eng.close() }
            emptyList()
        }
    }

    fun acceptIncoming(acceptVideo: Boolean): AnswerResult? {
        val eng = synchronized(lock) { engine } ?: return null
        val nowUnixS = nowUnixSeconds().toULong()
        return try {
            val answerWire = eng.acceptIncoming(nowUnixS, acceptVideo) ?: return null
            val fp = eng.localDtlsFingerprintHex()
            val ufrag = eng.localIceUfrag()
            synchronized(lock) {
                activeVideo = activeVideo && acceptVideo
            }
            startMediaPumps(withVideo = activeVideo)
            AnswerResult(answerWire = answerWire, localUfrag = ufrag, localDtlsFpHex = fp)
        } catch (t: Throwable) {
            Twig.warn(t) { "CallEngine acceptIncoming failed" }
            null
        }
    }

    fun applyRemoteSignal(
        wire: String,
        isAnswer: Boolean = false,
        answerHasVideo: Boolean = false,
    ): List<String> {
        val eng = synchronized(lock) { engine } ?: return emptyList()
        val nowUnixS = nowUnixSeconds().toULong()
        return try {
            val out = eng.applySignal(wire, nowUnixS)
            if (isAnswer) {
                val useVideo =
                    synchronized(lock) {
                        activeVideo = activeVideo && answerHasVideo
                        activeVideo
                    }
                startMediaPumps(withVideo = useVideo)
            }
            out
        } catch (t: Throwable) {
            Twig.warn(t) { "CallEngine applyRemoteSignal failed" }
            emptyList()
        }
    }

    fun setMuted(muted: Boolean) {
        val eng = synchronized(lock) { engine } ?: return
        runCatching { eng.setMuted(muted) }
    }

    fun setVideoEnabled(enabled: Boolean) {
        val (eng, bridge) = synchronized(lock) { engine to videoBridge }
        runCatching { eng?.setVideoEnabled(enabled) }
        bridge?.setVideoEnabled(enabled)
    }

    fun setUiCameraAttached(attached: Boolean) {
        val bridge =
            synchronized(lock) {
                uiCameraAttached = attached
                videoBridge
            }
        bridge?.setUiCameraAttached(attached)
    }

    fun regatherIce(): List<String> {
        val eng = synchronized(lock) { engine } ?: return emptyList()
        val nowUnixS = nowUnixSeconds().toULong()
        return runCatching { eng.regatherIce(nowUnixS) }.getOrDefault(emptyList())
    }

    fun attachRemoteSurface(surface: Surface?) {
        synchronized(lock) {
            attachedSurface = surface
            videoBridge?.attachRemoteSurface(surface)
        }
    }

    fun pushCameraI420Frame(
        i420: ByteArray,
        width: Int,
        height: Int,
        timestampUs: Long
    ) {
        val bridge = synchronized(lock) { videoBridge } ?: return
        bridge.pushI420Frame(i420, width, height, timestampUs)
    }

    fun stop(emitEndSignal: Boolean = false): String? {
        val nowUnixS = nowUnixSeconds().toULong()
        val endWire =
            synchronized(lock) {
                val wire =
                    if (emitEndSignal) {
                        runCatching { engine?.end(nowUnixS) }.getOrNull()
                    } else {
                        null
                    }
                stopLocked()
                wire
            }
        return endWire
    }

    private fun createEngine(
        video: Boolean,
        iceConfig: NhCallIceConfig
    ): CallEngine? =
        try {
            val policy =
                if (iceConfig.requiresTurnRelay) {
                    RtcEngineIcePolicy.TURN_RELAY_ONLY
                } else {
                    RtcEngineIcePolicy.ALLOW_DIRECT_WITH_WARNING
                }
            val proxyAuth =
                relayProxyAuth(
                    relaySocksPort = iceConfig.relaySocksPort,
                    useInProcessAuth = iceConfig.relaySocksUseInProcessAuth,
                    socksAuth = TransportNative::socksAuth,
                )
            CallEngine(
                RtcEngineConfig(
                    video = video,
                    icePolicy = policy,
                    iceServers = iceConfig.preferredIceServers(),
                    disableDirectConnection = iceConfig.disableDirectConnection,
                    turnCredentials = null,
                    relaySocksPort = iceConfig.relaySocksPort?.toUShort(),
                    relaySocksUsername = proxyAuth?.username,
                    relaySocksPassword = proxyAuth?.password,
                ),
            )
        } catch (err: UnsatisfiedLinkError) {
            Twig.warn(err) { "libblackhawk_rtc.so unavailable; running signaling-only fallback" }
            null
        } catch (t: Throwable) {
            Twig.warn(t) { "CallEngine init failed" }
            null
        }

    private fun startPollLoop(peerLabel: String) {
        pollJob?.cancel()
        pollJob =
            scope.launch(Dispatchers.IO) {
                while (isActive) {
                    val (eng, callId, localFp) =
                        synchronized(lock) {
                            Triple(
                                engine,
                                activeCallId,
                                runCatching { engine?.localDtlsFingerprintHex() }.getOrNull().orEmpty(),
                            )
                        }
                    if (eng == null) break
                    val nowUnixS = nowUnixSeconds().toULong()
                    val res = runCatching { eng.poll(nowUnixS) }.getOrNull() ?: break
                    for (wire in res.outgoingSignals) {
                        onOutgoingSignal(peerLabel, wire)
                    }
                    if (callId.isNotBlank()) {
                        NhCallSession.updateLiveMedia(
                            callId = callId,
                            mediaLinked = res.mediaLinked,
                            localDtlsFpHex = localFp,
                            sasCode = res.sasCode,
                            audioTxFrames = res.audioTxFrames.toLong(),
                            audioRxFrames = res.audioRxFrames.toLong(),
                            videoTxFrames = res.videoTxFrames.toLong(),
                            videoRxFrames = res.videoRxFrames.toLong(),
                        )
                    }
                    delay(STATS_POLL_MS)
                }
            }
    }

    private fun startMediaPumps(withVideo: Boolean) {
        if (!mediaPumpingStarted.compareAndSet(false, true)) return
        val eng = synchronized(lock) { engine } ?: return

        val audio =
            NhAndroidAudioEngine(
                context = context,
                scope = scope,
                pushPcm20ms = { samples, tsMs ->
                    eng.pushPcm20ms(samples, tsMs.toULong())
                },
                popPcm20ms = { eng.popPcm20ms() },
            )
        audio.start()

        val video =
            if (withVideo) {
                NhAndroidVideoBridge(
                    context = context,
                    scope = scope,
                    pushEncodedH264 = { payload, keyframe, ts90k ->
                        eng.pushEncodedVideo(
                            RtcVideoFrame(
                                codec = RtcVideoCodec.H264,
                                keyframe = keyframe,
                                timestamp90khz = ts90k,
                                payload = payload,
                            ),
                        )
                    },
                    popEncodedH264 = {
                        eng.popEncodedVideo()?.let { f ->
                            NhAndroidVideoBridge.DecodedVideoInput(
                                keyframe = f.keyframe,
                                timestamp90kHz = f.timestamp90khz,
                                payload = f.payload,
                            )
                        }
                    },
                ).apply {
                    synchronized(lock) {
                        attachedSurface?.let { attachRemoteSurface(it) }
                        setUiCameraAttached(uiCameraAttached)
                    }
                    start()
                }
            } else {
                null
            }

        synchronized(lock) {
            audioEngine = audio
            videoBridge = video
        }
    }

    private fun stopLocked() {
        mediaPumpingStarted.set(false)
        pollJob?.cancel()
        pollJob = null
        audioEngine?.stop()
        audioEngine = null
        videoBridge?.stop()
        videoBridge = null
        runCatching { engine?.close() }
        engine = null
        activePeerLabel = ""
        activeCallId = ""
        activeVideo = false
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

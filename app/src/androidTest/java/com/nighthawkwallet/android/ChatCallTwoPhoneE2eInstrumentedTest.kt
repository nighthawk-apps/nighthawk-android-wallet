package com.nighthawkwallet.android

import android.content.Intent
import android.os.Build
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nighthawkapps.lib.android.sdk.chat.ChatText
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatConnectionState
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatController
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatIdentity
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatPreferences
import com.nighthawkapps.lib.android.sdk.chat.DarkircReconnectPolicy
import com.nighthawkapps.lib.android.sdk.chat.DmChannelMatcher
import com.nighthawkapps.lib.android.sdk.chat.NhidBridge
import com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircCryptoManager
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircDaemonService
import com.nighthawkapps.lib.android.sdk.chat.hud.OutboundPeerState
import com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork
import com.nighthawkapps.lib.uniffi.blackhawk.darkircConnectionPhase
import com.nighthawkapps.lib.uniffi.blackhawk.darkircNudgePeers
import com.nighthawkapps.lib.uniffi.blackhawk.darkircStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Lab-only two-phone coordinator via `adb shell am instrument -e e2e_mode …`.
 * Mac Studio script pulls/pushes card files between serials.
 */
@RunWith(AndroidJUnit4::class)
class ChatCallTwoPhoneE2eInstrumentedTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val args get() = InstrumentationRegistry.getArguments()
    private val app get() = instr.targetContext.applicationContext

    @Test
    fun e2eMode() =
        runBlocking {
            assumeTrue("physical device", !isProbablyEmulator())
            prepareLabDirectDarkirc()
            when (args.getString(MODE)?.trim().orEmpty()) {
                MODE_EXPORT_CARD -> {
                    exportCard()
                }

                MODE_IMPORT_CARD -> {
                    importCard()
                }

                MODE_CHAT_CONNECT -> {
                    chatConnectAndMaybePing()
                }

                MODE_CALL_OUTGOING -> {
                    callOutgoing(verifyMedia = args.getString("verify_media") == "1")
                }

                MODE_CALL_WAIT_INCOMING -> {
                    waitIncomingAndAnswer(verifyMedia = args.getString("verify_media") == "1")
                }

                MODE_VERIFY_MEDIA_LINKED -> {
                    when (args.getString("e2e_role")?.trim()) {
                        "callee" -> waitIncomingAndAnswer(verifyMedia = true)
                        else -> callOutgoing(verifyMedia = true)
                    }
                }

                else -> {
                    throw IllegalArgumentException("missing -e $MODE=…")
                }
            }
        }

    private fun isProbablyEmulator(): Boolean {
        val fingerprint = Build.FINGERPRINT.lowercase()
        val model = Build.MODEL.lowercase()
        return fingerprint.contains("generic") ||
            fingerprint.contains("emulator") ||
            model.contains("emulator") ||
            model.contains("sdk_gphone")
    }

    private suspend fun exportCard() {
        val outPath = args.getString(OUT_PATH) ?: defaultCardPath(OUT_FILE_MY)
        val identity = DarkfiChatIdentity(app)
        identity.ensureLocalUnbackedIdentity()
        val kp =
            DarkircCryptoManager.ensureShareKeypair(app)
                ?: error("could not ensure DM share keypair")
        val card =
            identity.exportContactCard(
                nick = deviceNick(),
                dmPublicKeyFallback = kp.myDmChachaPublicBase58,
            ) ?: NhidBridge.formatContactCard(
                dmPublicKeyBase58 = kp.myDmChachaPublicBase58,
                nick = deviceNick(),
            )
        require(!card.isNullOrBlank()) { "empty contact card" }
        val parsed = requireNotNull(NhidBridge.parseContactCard(card)) { "parse contact card" }
        assertTrue(parsed.dmPublicKeyBase58.isNotBlank())
        assertEquals(
            "exported card DM public key must match local share keypair",
            kp.myDmChachaPublicBase58,
            parsed.dmPublicKeyBase58,
        )
        val file = File(outPath)
        file.parentFile?.mkdirs()
        file.writeText(card.trim())
        android.util.Log.i(TAG, "EXPORT_OK ${file.absolutePath} len=${card.length}")
    }

    private suspend fun importCard() {
        val label =
            args.getString(PEER_LABEL)?.trim().takeUnless { it.isNullOrEmpty() }
                ?: error("missing -e $PEER_LABEL")
        val card =
            args.getString(CARD_B64)?.trim()?.takeIf { it.isNotEmpty() }?.let { b64 ->
                String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
            } ?: File(args.getString(CARD_PATH) ?: defaultCardPath(OUT_FILE_PEER)).readText().trim()
        val parsed =
            requireNotNull(NhidBridge.parseContactCard(card)) {
                "card must parse (${NhidBridge.diagnoseCardError(card)})"
            }
        assertTrue(
            "card must parse (${NhidBridge.diagnoseCardError(card)})",
            parsed.dmPublicKeyBase58.isNotBlank(),
        )
        if (card.contains("sig=") && !parsed.signatureVerified) {
            error("signed card failed verification")
        }
        val controller = DarkfiChatController.getOrCreate(app)
        val result =
            controller.addDmContact(
                contactLabel = label,
                theirPublicBase58 = parsed.dmPublicKeyBase58,
                generateMySecret = true,
                pqPublicB64 = parsed.pqPublicB64,
                nhId = parsed.nhId,
                dmEpoch = parsed.dmEpoch,
                capabilities = parsed.capabilities,
            )
        assertTrue("addDmContact: ${result.exceptionOrNull()?.message}", result.isSuccess)
        android.util.Log.i(TAG, "IMPORT_OK label=$label dm=${parsed.dmPublicKeyBase58.take(8)}…")
    }

    private fun prepareLabDirectDarkirc() {
        val prefs = DarkfiChatPreferences(app)
        prefs.disableDirectConnection = false
        prefs.privacyNetwork = PrivacyNetwork.Direct
        prefs.darkircDagsCount = 1
        prefs.darkircFastMode = true
        prefs.runEmbeddedDarkirc = true
        if (args.getString("allow_direct_p2p") == "1" ||
            args.getString("verify_media") == "1" ||
            args.getString(MODE)?.trim() == MODE_VERIFY_MEDIA_LINKED
        ) {
            prefs.rtcAllowDirectP2p = true
        }
        val nick =
            args.getString("e2e_irc_nick")?.trim().takeUnless { it.isNullOrEmpty() }
                ?: "nh_${Build.SERIAL.takeLast(6)}"
        prefs.ircNickname = nick
        prepareE2eLabForeground()
    }

    /** Instrumentation has no visible activity unless we launch one; FGS keeps P2P sockets alive. */
    private fun prepareE2eLabForeground() {
        if (args.getString("e2e_fgs") == "0") return
        val launch =
            app.packageManager.getLaunchIntentForPackage(app.packageName) ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        app.startActivity(launch)
        DarkircDaemonService.start(app)
        Thread.sleep(2_000)
        android.util.Log.i(TAG, "E2E_LAB_FOREGROUND fgs=1")
    }

    private suspend fun warmDmPath(
        controller: DarkfiChatController,
        peer: String
    ) {
        val startedAt = System.currentTimeMillis()
        val deadline = startedAt + 45_000L
        var lastSendAt = 0L
        while (System.currentTimeMillis() < deadline) {
            if (System.currentTimeMillis() - lastSendAt >= 4_000L) {
                val token = "e2e-warm-${System.nanoTime()}"
                controller.sendToChannel(peer, token)
                lastSendAt = System.currentTimeMillis()
                android.util.Log.i(TAG, "E2E_WARM_SEND peer=$peer token=${token.takeLast(12)}")
            }
            val matchedChannel =
                DmChannelMatcher.findIncomingTokenChannel(
                    messagesByChannel = controller.messagesByChannel.value,
                    preferredPeer = peer,
                    tokenSubstring = "e2e-warm",
                )
            if (matchedChannel != null) {
                android.util.Log.i(TAG, "DM_WARM_OK peer=$peer matchedChannel=$matchedChannel")
                return
            }
            delay(500)
        }
        val summary = DmChannelMatcher.formatChannelSummary(controller.messagesByChannel.value)
        android.util.Log.w(TAG, "DM_WARM_MISS peer=$peer keys=$summary")
    }

    private suspend fun ensureConnected(controller: DarkfiChatController) {
        if (controller.connectionState.value.isConnected) return
        // Prefs are Direct before the activity starts the daemon. Stopping a
        // live daemon and opening the datastore again fails while the first
        // thread still holds the lock, which leaves phase=failed.
        val status = runCatching { darkircStatus() }.getOrDefault("not_running")
        val phase = runCatching { darkircConnectionPhase() }.getOrDefault("stopped")
        android.util.Log.i(TAG, "E2E_CONNECT_BEGIN status=$status phase=$phase")
        if (status == "failed") {
            controller.stopAndAwait(3_000)
        }
        controller.connectOrRetry()
        try {
            withTimeout(300_000) {
                var retries = 0
                var stallTicks = 0
                while (!controller.connectionState.value.isConnected) {
                    val detail = controller.diagnosticDetail.value
                    val phase = runCatching { darkircConnectionPhase() }.getOrDefault("starting")
                    if (DarkircReconnectPolicy.phaseStalled(phase)) {
                        stallTicks += 1
                        if (DarkircReconnectPolicy.shouldNudgePeers(stallTicks, every = 10)) {
                            android.util.Log.i(TAG, "E2E_NUDGE_PEERS stallTicks=$stallTicks phase=$phase")
                            runCatching { darkircNudgePeers() }
                            controller.connectOrRetry()
                            DarkircDaemonService.start(app)
                        }
                        if (stallTicks > 0 && stallTicks % 20 == 0) {
                            android.util.Log.i(
                                TAG,
                                "E2E_PHASE stallTicks=$stallTicks phase=$phase " +
                                    "status=${runCatching { darkircStatus() }.getOrDefault("?")}"
                            )
                            runCatching { darkircNudgePeers() }
                        }
                    } else {
                        stallTicks = 0
                    }
                    if (controller.connectionState.value == DarkfiChatConnectionState.Error) {
                        if (detail in STILL_CONNECTING) {
                            if (retries++ % 10 == 0) controller.connectOrRetry()
                            delay(1_000)
                            continue
                        }
                        error("chat connect error: $detail")
                    }
                    if (controller.connectionState.value == DarkfiChatConnectionState.Connecting &&
                        stallTicks % 5 == 0
                    ) {
                        controller.refreshOutboundSlots()
                    }
                    delay(500)
                }
            }
        } catch (t: Throwable) {
            throw IllegalStateException(
                "ensureConnected timed out/failed: state=${controller.connectionState.value} " +
                    "node=${controller.embeddedNodeStatus.value} detail=${controller.diagnosticDetail.value}",
                t,
            )
        }
        val peerDeadline = System.currentTimeMillis() + 20_000L
        while (System.currentTimeMillis() < peerDeadline) {
            controller.refreshOutboundSlots()
            val connectedCount =
                controller.outboundSlots.value.count { it.state == OutboundPeerState.CONNECTED }
            if (connectedCount >= 2) break
            delay(500)
        }
        val connectedCount =
            controller.outboundSlots.value.count { it.state == OutboundPeerState.CONNECTED }
        android.util.Log.i(TAG, "E2E_CONNECTED slots=$connectedCount")
    }

    private suspend fun chatConnectAndMaybePing() {
        val controller = DarkfiChatController.getOrCreate(app)
        ensureConnected(controller)
        val peer = args.getString(PEER_LABEL)?.trim().orEmpty()
        if (peer.isNotEmpty() && args.getString("ping") == "1") {
            controller.sendToChannel(peer, "e2e-ping-${System.currentTimeMillis()}")
        }
        android.util.Log.i(TAG, "CHAT_CONNECTED nick=${controller.ircNickname}")
    }

    private fun answerDelayMs(): Long =
        args.getString("answer_delay_ms")?.toLongOrNull()
            ?: (args.getString("answer_delay_sec")?.toLongOrNull()?.times(1_000) ?: 0L)

    private fun activeHoldMs(): Long =
        args.getString("active_hold_ms")?.toLongOrNull()
            ?: (args.getString("active_hold_sec")?.toLongOrNull()?.times(1_000) ?: 0L)

    private fun callerShouldHangUp(): Boolean = hangupRole() != "callee"

    private fun calleeShouldHangUp(): Boolean = hangupRole() != "caller"

    private fun hangupRole(): String =
        args
            .getString("hangup_role")
            ?.trim()
            ?.lowercase()
            .orEmpty()
            .ifEmpty { "caller" }

    private fun outgoingWaitMs(verifyMedia: Boolean): Long {
        val hold = activeHoldMs()
        val ring = answerDelayMs()
        val base = if (verifyMedia) 180_000L else 120_000L
        return base + ring + hold + 30_000L
    }

    private suspend fun callOutgoing(verifyMedia: Boolean = false) {
        val peer =
            args.getString(PEER_LABEL)?.trim().takeUnless { it.isNullOrEmpty() }
                ?: error("missing -e $PEER_LABEL")
        val video = args.getString("video") == "1"
        val controller = DarkfiChatController.getOrCreate(app)
        ensureConnected(controller)
        warmDmPath(controller, peer)
        delay(2_000)
        controller.placeCall(peer, video = video)
        android.util.Log.i(
            TAG,
            "CALL_OUT_PLACED peer=$peer video=$video callId=${NhCallSession.snapshot.value?.callId} " +
                "diag=${controller.diagnosticDetail.value}",
        )
        delay(2_000)
        val wantRinging = args.getString("expect_ringing") != "0"
        var sawRinging = false
        try {
            withTimeout(outgoingWaitMs(verifyMedia)) {
                var idleTicks = 0
                while (true) {
                    val snap = NhCallSession.snapshot.value
                    if (snap == null || !snap.peerLabel.equals(peer, ignoreCase = true)) {
                        idleTicks += 1
                        if (idleTicks % 40 == 0) {
                            android.util.Log.i(
                                TAG,
                                "CALL_OUT_WAIT snap=$snap peer=$peer phase=${snap?.phase} " +
                                    "diag=${controller.diagnosticDetail.value}",
                            )
                        }
                    } else {
                        idleTicks = 0
                    }
                    if (snap != null && snap.peerLabel.equals(peer, ignoreCase = true)) {
                        if (wantRinging && snap.peerRinging && !sawRinging) {
                            sawRinging = true
                            android.util.Log.i(TAG, "CALL_RING_CONFIRMED callId=${snap.callId} video=${snap.video}")
                        }
                        if (verifyMedia) {
                            if (snap.phase == NhCallSession.Phase.Active &&
                                snap.mediaLinked &&
                                !snap.sasCode.isNullOrBlank()
                            ) {
                                break
                            }
                        } else {
                            if (snap.phase == NhCallSession.Phase.Active) break
                            if (wantRinging && snap.peerRinging && activeHoldMs() == 0L) break
                        }
                    }
                    delay(250)
                }
            }
        } catch (t: Throwable) {
            val diag =
                "callOutgoing timeout (verifyMedia=$verifyMedia) snap=${NhCallSession.snapshot.value} " +
                    "state=${controller.connectionState.value} detail=${controller.diagnosticDetail.value} " +
                    "slots=${controller.outboundSlots.value.map { it.state }}"
            android.util.Log.e(TAG, diag, t)
            throw IllegalStateException(diag, t)
        }
        if (verifyMedia) {
            if (wantRinging) {
                assertTrue("expected remote ring (NHCALL2:R)", sawRinging)
            }
            logMediaLinkedOutgoing()
            if (callerShouldHangUp()) {
                holdActiveCallIfRequested()
            }
            if (callerShouldHangUp()) {
                controller.hangupActiveCall()
                delay(1_000)
            } else {
                waitForCallEnded()
            }
            return
        }
        val snap = NhCallSession.snapshot.value!!
        android.util.Log.i(
            TAG,
            "CALL_OUT_OK phase=${snap.phase} ringing=${snap.peerRinging} video=${snap.video}",
        )
        if (callerShouldHangUp()) {
            controller.hangupActiveCall()
        }
        delay(1_500)
    }

    private suspend fun logMediaLinkedOutgoing() {
        delay(1_500)
        val linkedSnap = awaitAudioFrames()
        assertTrue("expected mediaLinked=true", linkedSnap.mediaLinked)
        assertTrue("expected audio sent, tx=${linkedSnap.media.audioTxFrames}", linkedSnap.media.audioTxFrames > 0L)
        assertTrue("expected audio received, rx=${linkedSnap.media.audioRxFrames}", linkedSnap.media.audioRxFrames > 0L)
        assertNotNull("expected live SAS code", linkedSnap.sasCode)
        android.util.Log.i(
            TAG,
            "MEDIA_LINKED_OUT_OK sas=${linkedSnap.sasCode} " +
                "tx=${linkedSnap.media.audioTxFrames} rx=${linkedSnap.media.audioRxFrames} " +
                "videoTx=${linkedSnap.media.videoTxFrames} videoRx=${linkedSnap.media.videoRxFrames}",
        )
    }

    private suspend fun logMediaLinkedIncoming() {
        delay(2_500)
        val linkedSnap = awaitAudioFrames()
        assertTrue("expected mediaLinked=true", linkedSnap.mediaLinked)
        assertTrue("expected audio sent, tx=${linkedSnap.media.audioTxFrames}", linkedSnap.media.audioTxFrames > 0L)
        assertTrue("expected audio received, rx=${linkedSnap.media.audioRxFrames}", linkedSnap.media.audioRxFrames > 0L)
        assertNotNull("expected live SAS code", linkedSnap.sasCode)
        android.util.Log.i(
            TAG,
            "MEDIA_LINKED_IN_OK sas=${linkedSnap.sasCode} " +
                "tx=${linkedSnap.media.audioTxFrames} rx=${linkedSnap.media.audioRxFrames} " +
                "videoTx=${linkedSnap.media.videoTxFrames} videoRx=${linkedSnap.media.videoRxFrames}",
        )
    }

    /** Linked media should carry audio both ways within a few seconds. */
    private suspend fun awaitAudioFrames(timeoutMs: Long = 8_000L): NhCallSession.Snapshot {
        val deadline = System.currentTimeMillis() + timeoutMs
        var snap = NhCallSession.snapshot.value!!
        while (System.currentTimeMillis() < deadline) {
            snap = NhCallSession.snapshot.value ?: snap
            if (snap.media.audioTxFrames > 0L && snap.media.audioRxFrames > 0L) break
            delay(250)
        }
        return snap
    }

    private suspend fun holdActiveCallIfRequested() {
        val hold = activeHoldMs()
        if (hold <= 0L) return
        android.util.Log.i(TAG, "CALL_ACTIVE_HOLD role=caller hold_ms=$hold")
        assertMediaKeepsFlowing(hold, role = "caller")
    }

    private suspend fun assertMediaKeepsFlowing(
        hold: Long,
        role: String
    ) {
        val start = NhCallSession.snapshot.value
        val midAt = hold / 2
        delay(midAt)
        val mid = NhCallSession.snapshot.value
        delay(hold - midAt)
        val snap = NhCallSession.snapshot.value
        android.util.Log.i(
            TAG,
            "CALL_HOLD_DONE role=$role tx=${snap?.media?.audioTxFrames} rx=${snap?.media?.audioRxFrames} " +
                "videoTx=${snap?.media?.videoTxFrames} videoRx=${snap?.media?.videoRxFrames} " +
                "midTx=${mid?.media?.audioTxFrames} midRx=${mid?.media?.audioRxFrames} " +
                "midVideoTx=${mid?.media?.videoTxFrames} midVideoRx=${mid?.media?.videoRxFrames}",
        )
        if (hold < 20_000L) return
        val midTx = mid?.media?.audioTxFrames ?: 0L
        val midRx = mid?.media?.audioRxFrames ?: 0L
        val endTx = snap?.media?.audioTxFrames ?: 0L
        val endRx = snap?.media?.audioRxFrames ?: 0L
        assertTrue("audio kept flowing after ${midAt}ms ($role) tx $midTx -> $endTx", endTx > midTx)
        assertTrue("audio kept flowing after ${midAt}ms ($role) rx $midRx -> $endRx", endRx > midRx)
        if (start?.video == true) {
            val midVtx = mid?.media?.videoTxFrames ?: 0L
            val midVrx = mid?.media?.videoRxFrames ?: 0L
            val endVtx = snap?.media?.videoTxFrames ?: 0L
            val endVrx = snap?.media?.videoRxFrames ?: 0L
            assertTrue("video kept flowing after ${midAt}ms ($role) tx $midVtx -> $endVtx", endVtx > midVtx)
            assertTrue("video kept flowing after ${midAt}ms ($role) rx $midVrx -> $endVrx", endVrx > midVrx)
        }
        assertTrue("media stayed linked ($role)", snap?.mediaLinked == true)
    }

    private suspend fun waitForCallEnded() {
        val waitMs = activeHoldMs() + 60_000L
        try {
            withTimeout(waitMs) {
                while (true) {
                    val phase = NhCallSession.snapshot.value?.phase
                    if (phase == null || phase == NhCallSession.Phase.Ended || phase == NhCallSession.Phase.Idle) {
                        break
                    }
                    delay(250)
                }
            }
            android.util.Log.i(TAG, "CALL_ENDED_REMOTE")
        } catch (t: Throwable) {
            throw IllegalStateException("timed out waiting for remote hangup snap=${NhCallSession.snapshot.value}", t)
        }
    }

    private suspend fun waitIncomingAndAnswer(verifyMedia: Boolean = false) {
        val peer =
            args.getString(PEER_LABEL)?.trim().takeUnless { it.isNullOrEmpty() }
                ?: error("missing -e $PEER_LABEL")
        val video = args.getString("video") == "1"
        val controller = DarkfiChatController.getOrCreate(app)
        ensureConnected(controller)
        android.util.Log.i(TAG, "E2E_CALLEE_READY peer=$peer")
        warmDmPath(controller, peer)
        try {
            withTimeout(90_000) {
                while (true) {
                    val snap = NhCallSession.snapshot.value
                    if (snap != null &&
                        snap.peerLabel.equals(peer, ignoreCase = true) &&
                        snap.phase == NhCallSession.Phase.Incoming
                    ) {
                        break
                    }
                    delay(250)
                }
            }
        } catch (t: Throwable) {
            val diag =
                "waitIncomingOffer timeout (verifyMedia=$verifyMedia) snap=${NhCallSession.snapshot.value} " +
                    "state=${controller.connectionState.value} detail=${controller.diagnosticDetail.value} " +
                    "slots=${controller.outboundSlots.value.map { it.state }}"
            android.util.Log.e(TAG, diag, t)
            throw IllegalStateException(diag, t)
        }
        val incomingSnap = NhCallSession.snapshot.value
        android.util.Log.i(TAG, "CALL_IN_OFFER callId=${incomingSnap?.callId} video=${incomingSnap?.video}")
        val answerDelay = answerDelayMs()
        if (answerDelay > 0L) {
            android.util.Log.i(TAG, "CALL_IN_RINGING delay_ms=$answerDelay")
            delay(answerDelay)
        }
        controller.answerActiveCall(withVideo = video)
        android.util.Log.i(TAG, "CALL_IN_ANSWERED callId=${incomingSnap?.callId} video=$video")
        val activeWait = 60_000L + answerDelay + activeHoldMs() + 30_000L
        try {
            withTimeout(activeWait) {
                while (true) {
                    val snap = NhCallSession.snapshot.value
                    if (snap?.phase == NhCallSession.Phase.Active) {
                        if (!verifyMedia || (snap.mediaLinked && !snap.sasCode.isNullOrBlank())) {
                            break
                        }
                    }
                    delay(250)
                }
            }
        } catch (t: Throwable) {
            val diag =
                "waitIncomingActiveMedia timeout (verifyMedia=$verifyMedia) snap=${NhCallSession.snapshot.value} " +
                    "state=${controller.connectionState.value} detail=${controller.diagnosticDetail.value} " +
                    "slots=${controller.outboundSlots.value.map { it.state }}"
            android.util.Log.e(TAG, diag, t)
            throw IllegalStateException(diag, t)
        }
        if (verifyMedia) {
            logMediaLinkedIncoming()
            holdActiveCallIfRequestedCallee()
            if (calleeShouldHangUp()) {
                controller.hangupActiveCall()
                delay(1_000)
            } else {
                waitForCallEnded()
            }
        } else {
            android.util.Log.i(TAG, "CALL_ANSWER_OK phase=${NhCallSession.snapshot.value?.phase}")
            // Keep DarkIRC alive long enough to flush NHCALL2:R / NHCALL2:A back to caller.
            delay(6_000)
        }
    }

    private suspend fun holdActiveCallIfRequestedCallee() {
        val hold = activeHoldMs()
        if (hold <= 0L) return
        android.util.Log.i(TAG, "CALL_ACTIVE_HOLD role=callee hold_ms=$hold")
        assertMediaKeepsFlowing(hold, role = "callee")
    }

    private fun deviceNick(): String = Build.SERIAL.takeIf { it.isNotBlank() && it != "unknown" } ?: Build.MODEL

    private fun defaultCardPath(leaf: String): String = File(app.filesDir, leaf).absolutePath

    private companion object {
        const val TAG = "ChatCallTwoPhoneE2e"
        val STILL_CONNECTING =
            setOf(
                ChatText.STATUS_STARTING,
                ChatText.STATUS_WAITING_FOR_NYM,
                ChatText.STATUS_WAITING_FOR_TOR,
                ChatText.STATUS_LOOKING_FOR_PEERS,
            )
        const val OUT_FILE_MY = "nh_e2e_my_card.txt"
        const val OUT_FILE_PEER = "nh_e2e_peer_card.txt"
        const val MODE = "e2e_mode"
        const val MODE_EXPORT_CARD = "export_card"
        const val MODE_IMPORT_CARD = "import_card"
        const val MODE_CHAT_CONNECT = "chat_connect"
        const val MODE_CALL_OUTGOING = "call_outgoing"
        const val MODE_CALL_WAIT_INCOMING = "call_wait_incoming"
        const val MODE_VERIFY_MEDIA_LINKED = "verify_media_linked"
        const val PEER_LABEL = "e2e_peer_label"
        const val CARD_PATH = "e2e_card_path"
        const val CARD_B64 = "e2e_card_b64"
        const val OUT_PATH = "e2e_out_path"
    }
}

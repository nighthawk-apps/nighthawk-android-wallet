package com.nighthawkwallet.android

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatConnectionState
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatController
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatIdentity
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatPreferences
import com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork
import com.nighthawkapps.lib.android.sdk.chat.NhidBridge
import com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircCryptoManager
import android.util.Base64
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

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
    fun e2eMode() = runBlocking {
        assumeTrue("physical device", !isProbablyEmulator())
        prepareLabDirectDarkirc()
        when (args.getString(MODE)?.trim().orEmpty()) {
            MODE_EXPORT_CARD -> exportCard()
            MODE_IMPORT_CARD -> importCard()
            MODE_CHAT_CONNECT -> chatConnectAndMaybePing()
            MODE_CALL_OUTGOING -> callOutgoing()
            MODE_CALL_WAIT_INCOMING -> waitIncomingAndAnswer()
            else -> throw IllegalArgumentException("missing -e $MODE=…")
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
        if (!identity.hasIdentity()) {
            identity.ensureLocalUnbackedIdentity()
        }
        val kp =
            DarkircCryptoManager.ensureShareKeypair(app)
                ?: error("could not ensure DM share keypair")
        val card =
            identity.exportContactCard(nick = deviceNick()) ?: NhidBridge.formatContactCard(
                nhId = identity.nhid(),
                dmPublicKeyBase58 = kp.myDmChachaPublicBase58,
                nick = deviceNick(),
            )
        require(!card.isNullOrBlank()) { "empty contact card" }
        val parsed = requireNotNull(NhidBridge.parseContactCard(card)) { "parse contact card" }
        assertTrue(parsed.dmPublicKeyBase58.isNotBlank())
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
                ratchetCapable = parsed.ratchetCapable,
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
        val nick =
            args.getString("e2e_irc_nick")?.trim().takeUnless { it.isNullOrEmpty() }
                ?: "nh_${Build.SERIAL.takeLast(6)}"
        prefs.ircNickname = nick
    }

    private suspend fun chatConnectAndMaybePing() {
        val controller = DarkfiChatController.getOrCreate(app)
        controller.connectOrRetry()
        withTimeout(180_000) {
            var retries = 0
            while (!controller.connectionState.value.isConnected) {
                val detail = controller.diagnosticDetail.value.orEmpty()
                if (controller.connectionState.value == DarkfiChatConnectionState.Error) {
                    if (detail.contains("Starting DarkIRC", ignoreCase = true) ||
                        detail.contains("Waiting for", ignoreCase = true) ||
                        detail.contains("peers", ignoreCase = true)
                    ) {
                        if (retries++ % 10 == 0) controller.connectOrRetry()
                        delay(1_000)
                        continue
                    }
                    error("chat connect error: $detail")
                }
                delay(500)
            }
        }
        val peer = args.getString(PEER_LABEL)?.trim().orEmpty()
        if (peer.isNotEmpty() && args.getString("ping") == "1") {
            controller.sendToChannel(peer, "e2e-ping-${System.currentTimeMillis()}")
        }
        android.util.Log.i(TAG, "CHAT_CONNECTED nick=${controller.ircNickname}")
    }

    private suspend fun callOutgoing() {
        val peer =
            args.getString(PEER_LABEL)?.trim().takeUnless { it.isNullOrEmpty() }
                ?: error("missing -e $PEER_LABEL")
        val video = args.getString("video") == "1"
        val controller = DarkfiChatController.getOrCreate(app)
        if (!controller.connectionState.value.isConnected) {
            controller.connectOrRetry()
            withTimeout(90_000) {
                while (!controller.connectionState.value.isConnected) {
                    delay(500)
                }
            }
        }
        controller.placeCall(peer, video = video)
        delay(2_000)
        val wantRinging = args.getString("expect_ringing") != "0"
        withTimeout(120_000) {
            while (true) {
                val snap = NhCallSession.snapshot.value
                if (snap != null && snap.peerLabel == peer) {
                    if (snap.phase == NhCallSession.Phase.Active) break
                    if (wantRinging && snap.peerRinging) break
                }
                delay(250)
            }
        }
        val snap = NhCallSession.snapshot.value!!
        android.util.Log.i(
            TAG,
            "CALL_OUT_OK phase=${snap.phase} ringing=${snap.peerRinging} video=${snap.video}",
        )
    }

    private suspend fun waitIncomingAndAnswer() {
        val peer =
            args.getString(PEER_LABEL)?.trim().takeUnless { it.isNullOrEmpty() }
                ?: error("missing -e $PEER_LABEL")
        val video = args.getString("video") == "1"
        val controller = DarkfiChatController.getOrCreate(app)
        if (!controller.connectionState.value.isConnected) {
            controller.connectOrRetry()
            withTimeout(90_000) {
                while (!controller.connectionState.value.isConnected) {
                    delay(500)
                }
            }
        }
        withTimeout(90_000) {
            while (true) {
                val snap = NhCallSession.snapshot.value
                if (snap != null && snap.peerLabel == peer && snap.phase == NhCallSession.Phase.Incoming) {
                    break
                }
                delay(250)
            }
        }
        controller.answerActiveCall(withVideo = video)
        withTimeout(60_000) {
            while (NhCallSession.snapshot.value?.phase != NhCallSession.Phase.Active) {
                delay(250)
            }
        }
        android.util.Log.i(TAG, "CALL_ANSWER_OK phase=${NhCallSession.snapshot.value?.phase}")
    }

    private fun deviceNick(): String = Build.SERIAL.takeIf { it.isNotBlank() && it != "unknown" } ?: Build.MODEL

    private fun defaultCardPath(leaf: String): String = File(app.filesDir, leaf).absolutePath

    private companion object {
        const val TAG = "ChatCallTwoPhoneE2e"
        const val OUT_FILE_MY = "nh_e2e_my_card.txt"
        const val OUT_FILE_PEER = "nh_e2e_peer_card.txt"
        const val MODE = "e2e_mode"
        const val MODE_EXPORT_CARD = "export_card"
        const val MODE_IMPORT_CARD = "import_card"
        const val MODE_CHAT_CONNECT = "chat_connect"
        const val MODE_CALL_OUTGOING = "call_outgoing"
        const val MODE_CALL_WAIT_INCOMING = "call_wait_incoming"
        const val PEER_LABEL = "e2e_peer_label"
        const val CARD_PATH = "e2e_card_path"
        const val CARD_B64 = "e2e_card_b64"
        const val OUT_PATH = "e2e_out_path"
    }
}
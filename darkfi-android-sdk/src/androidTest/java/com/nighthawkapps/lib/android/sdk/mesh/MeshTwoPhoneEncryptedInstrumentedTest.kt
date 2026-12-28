package com.nighthawkapps.lib.android.sdk.mesh

import android.bluetooth.BluetoothManager
import android.os.Bundle
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Two phones, the production radio and the native engine: handshake, sealed events, fragments and
 * recovery. Start it on both phones at once with `-e mesh.lab a` and `-e mesh.lab b`.
 *
 * Every phone publishes small and fragmented events for `mesh.seconds`. It passes when both kinds
 * from the other phone still arrive in the last [TAIL_MS] of the window. So a link that is broken
 * from outside meanwhile (`svc bluetooth disable`, then `enable`) has to come back by itself.
 */
@RunWith(AndroidJUnit4::class)
class MeshTwoPhoneEncryptedInstrumentedTest {
    private val args: Bundle = InstrumentationRegistry.getArguments()

    @Test
    fun sealedEventsKeepArrivingFromTheOtherPhone() {
        val name = args.getString("mesh.lab")
        assumeTrue("needs a second phone and -e mesh.lab", name != null)
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        assumeTrue("Bluetooth required", ctx.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true)
        for (perm in MeshPermissionGate.blePermissions()) {
            inst.uiAutomation.grantRuntimePermission(ctx.packageName, perm)
        }
        MeshNative.start()
        assumeTrue("native mesh library required", MeshNative.neighborsReady())

        val windowMs = (args.getString("mesh.seconds")?.toLong() ?: DEFAULT_SECONDS) * 1_000L
        val inbox = MeshFrameInbox()
        val startedAt = System.currentTimeMillis()
        val lastSmall = longArrayOf(0L)
        val lastLarge = longArrayOf(0L)
        lateinit var link: NighthawkBleLink
        link =
            NighthawkBleLink(ctx) { frame ->
                if (inbox.shouldIngest(frame)) {
                    // MeshNative.ingest hides this. Frames over the engine's rate limit are refused.
                    val refused = MeshNative.lib()?.nh_mesh_ingest_link_bytes(frame, frame.size) != 0
                    if (refused) Log.i(TAG, "$name refused size=${frame.size}")
                    MeshNative.flushOutbound { link.send(it) }
                }
            }
        link.onEngineFlush = { MeshNative.flushOutbound { link.send(it) } }
        link.onPeerCountChanged = { Log.i(TAG, "$name peers=$it") }
        link.setPower(foreground = true, charging = false, gatewayArmed = false, alwaysOn = true)
        link.start()
        try {
            var tick = 0
            while (System.currentTimeMillis() - startedAt < windowMs) {
                if (tick % SMALL_EVERY == 0) publish(name, tick, SMALL_BYTES)
                if (tick % LARGE_EVERY == LARGE_AT) publish(name, tick, LARGE_BYTES)
                if (tick % SYNC_EVERY == SYNC_AT && link.peerCount > 0) MeshNative.requestDagSync()
                MeshNative.flushOutbound { link.send(it) }
                val now = System.currentTimeMillis()
                val sizes = receivedSizes()
                sizes.forEach { Log.i(TAG, "$name got=$it at=${now - startedAt}") }
                if (sizes.any { it >= LARGE_BYTES }) lastLarge[0] = now
                if (sizes.any { it < LARGE_BYTES }) lastSmall[0] = now
                Thread.sleep(TICK_MS)
                tick++
            }
        } finally {
            link.stop()
            MeshNative.stop()
        }
        val tail = System.currentTimeMillis() - TAIL_MS
        assertTrue("no small event in the last ${TAIL_MS / 1_000} s", lastSmall[0] >= tail)
        assertTrue("no fragmented event in the last ${TAIL_MS / 1_000} s", lastLarge[0] >= tail)
    }

    private fun publish(
        name: String?,
        tick: Int,
        size: Int,
    ) {
        val mark = "$name:$tick:${System.nanoTime()}:".toByteArray()
        val body = ByteArray(size) { i -> if (i < mark.size) mark[i] else (i * tick).toByte() }
        MeshNative.publishDag(body)
    }

    private fun receivedSizes(): List<Int> {
        val events = JSONArray(MeshNative.popEventsJson() ?: return emptyList())
        return (0 until events.length())
            .map { events.getJSONObject(it) }
            .filter { it.optString("t") == "event" }
            .map { it.optInt("n") }
    }

    private companion object {
        const val TAG = "MESHLAB"
        const val DEFAULT_SECONDS = 90L
        const val TAIL_MS = 60_000L
        const val TICK_MS = 1_000L
        const val SMALL_BYTES = 120
        const val LARGE_BYTES = 3_000

        // The engine takes 32 frames a minute from one peer, fragments included. This is about 19, so
        // that there is room for the events a phone missed while its Bluetooth was off.
        const val SMALL_EVERY = 12
        const val LARGE_EVERY = 40
        const val LARGE_AT = 12
        const val SYNC_EVERY = 20
        const val SYNC_AT = 7
    }
}

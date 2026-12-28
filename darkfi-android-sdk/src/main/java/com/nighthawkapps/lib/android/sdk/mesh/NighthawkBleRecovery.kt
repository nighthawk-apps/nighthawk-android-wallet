@file:Suppress("TooManyFunctions")

package com.nighthawkapps.lib.android.sdk.mesh

import android.annotation.SuppressLint
import android.bluetooth.BluetoothGatt
import android.os.Build
import androidx.annotation.RequiresApi
import com.nighthawkapps.lib.android.spackle.Twig

/*
 * How a link gets ready, and how it comes back. Adapted from BitChat's fixes for a returning
 * Bluetooth adapter or peer. Everything here runs on the radio thread.
 */

/** A phone that is not usable by then is given up, so it cannot block its slot. */
internal const val LINK_SETUP_TIMEOUT_MS: Long = 20_000L

/** Longer than the engine's handshake timeout, so each round can start a new handshake. */
internal const val SESSION_CHECK_MS: Long = 10_000L
private const val SUBSCRIBE_ATTEMPTS: Int = 20
private const val SUBSCRIBE_RETRY_MS: Long = 50L

/** Any input makes the engine drop handshakes that timed out, also input that it rejects. */
private val ENGINE_NUDGE = ByteArray(1)

/** False for a callback of a connection that we already closed or replaced. */
@RequiresApi(Build.VERSION_CODES.S)
internal fun NighthawkBleLink.isCurrentLocked(gatt: BluetoothGatt): Boolean = clientGatts[gatt.device.address] === gatt

@RequiresApi(Build.VERSION_CODES.S)
internal fun NighthawkBleLink.limitSetupTimeLocked(gatt: BluetoothGatt) {
    val id = gatt.device.address
    radio?.postDelayed({
        if (isCurrentLocked(gatt) && !readyClients.contains(id)) {
            Twig.warn { "mesh: link not ready in time" }
            clientFailedLocked(id)
        }
    }, LINK_SETUP_TIMEOUT_MS)
}

/** The link failed before it was usable: also wait before dialling this phone again. */
@RequiresApi(Build.VERSION_CODES.S)
@SuppressLint("MissingPermission")
internal fun NighthawkBleLink.clientFailedLocked(id: String) {
    dialBackoff.failed(id, monotonicMs())
    if (!serverDevices.containsKey(id)) {
        dropPeerLocked(id)
        return
    }
    discoveryStarted.remove(id)
    readyClients.remove(id)
    inboxAssemblers.remove(id)
    clientWrites.forget(id)
    clientGatts.remove(id)?.let { gatt ->
        try {
            gatt.disconnect()
            gatt.close()
        } catch (_: Exception) {
        }
    }
    linksChangedLocked()
}

/** Asks for notifications, waiting for our turn: the stack takes one operation at a time. */
@RequiresApi(Build.VERSION_CODES.S)
@SuppressLint("MissingPermission")
internal fun NighthawkBleLink.subscribeLocked(
    gatt: BluetoothGatt,
    attempt: Int = 1,
) {
    if (!isCurrentLocked(gatt)) return
    val ch = gatt.getService(MeshGattConstants.SERVICE_UUID)?.getCharacteristic(MeshGattConstants.CHARACTERISTIC_UUID)
    val cccd = ch?.getDescriptor(MeshGattConstants.CCCD_UUID)
    val accepted =
        try {
            cccd != null && gatt.setCharacteristicNotification(ch, true) && BleConnect.writeCccd(gatt, cccd)
        } catch (e: SecurityException) {
            Twig.warn(e) { "mesh: subscribe failed" }
            false
        }
    if (accepted) return
    if (cccd == null || attempt >= SUBSCRIBE_ATTEMPTS) {
        Twig.warn { "mesh: could not subscribe" }
        clientFailedLocked(gatt.device.address)
    } else {
        radio?.postDelayed({ subscribeLocked(gatt, attempt + 1) }, SUBSCRIBE_RETRY_MS)
    }
}

/** We are subscribed, so the phone can answer: start the handshake. */
@RequiresApi(Build.VERSION_CODES.S)
internal fun NighthawkBleLink.clientReadyLocked(id: String) {
    readyClients.add(id)
    dialBackoff.succeeded(id)
    attToMesh[id]?.let {
        routeLocked(id, it)
        BleConnect.handshake(this, it)
    }
    linksChangedLocked()
}

/**
 * The phone restarted its mesh while the radio link stayed up. Its new server has no subscription
 * from us and may have lost its sessions, so what we knew and queued no longer holds.
 */
@RequiresApi(Build.VERSION_CODES.S)
internal fun NighthawkBleLink.renewClientLocked(gatt: BluetoothGatt) {
    val id = gatt.device.address
    if (!readyClients.remove(id)) return
    Twig.info { "mesh: peer services changed" }
    serverSubscribers.remove(id)
    forgetStreamsLocked(id)
    attToMesh[id]?.let { endSessionLocked(it) }
    discoveryStarted.remove(id)
    BleConnect.discoverOnce(this, gatt)
    limitSetupTimeLocked(gatt)
}

/** [id] asked our server for notifications. Asking again on the same link means it restarted. */
@RequiresApi(Build.VERSION_CODES.S)
internal fun NighthawkBleLink.serverSubscribedLocked(id: String) {
    if (serverSubscribers.add(id)) return
    Twig.info { "mesh: peer subscribed again" }
    forgetStreamsLocked(id)
    attToMesh[id]?.let { endSessionLocked(it) }
}

@RequiresApi(Build.VERSION_CODES.S)
internal fun NighthawkBleLink.forgetStreamsLocked(id: String) {
    inboxAssemblers.remove(id)
    serverAssemblers.remove(id)
    clientWrites.forget(id)
    serverWrites.forget(id)
    notifying.remove(id)
    sessionWatch.forgetAtt(id)
}

@RequiresApi(Build.VERSION_CODES.S)
internal fun NighthawkBleLink.endSessionLocked(mesh: ByteArray) {
    sessionWatch.forgetPeer(meshHex(mesh))
    MeshNative.neighborDown(mesh)
}

/** A link that can carry frames now, unlike one that we are still dialling. */
@RequiresApi(Build.VERSION_CODES.S)
internal fun NighthawkBleLink.isUsableLocked(id: String): Boolean =
    readyClients.contains(id) || (serverDevices.containsKey(id) && !clientGatts.containsKey(id))

/** Sends frames for [mesh] over [id], unless another link already carries them. */
@RequiresApi(Build.VERSION_CODES.S)
internal fun NighthawkBleLink.routeLocked(
    id: String,
    mesh: ByteArray,
) {
    val hex = meshHex(mesh)
    val current = meshToAtt[hex]
    if (current == null || !isUsableLocked(current)) meshToAtt[hex] = id
}

/** [id] no longer leads to its identity. The session ends only with the last usable link. */
@RequiresApi(Build.VERSION_CODES.S)
internal fun NighthawkBleLink.unbindLocked(id: String) {
    val mesh = attToMesh.remove(id) ?: return
    val hex = meshHex(mesh)
    if (meshToAtt[hex] != id) return
    val others = attToMesh.filterValues { it.contentEquals(mesh) }.keys
    val usable = others.firstOrNull { isUsableLocked(it) }
    val next = usable ?: others.firstOrNull()
    if (next == null) meshToAtt.remove(hex) else meshToAtt[hex] = next
    if (usable == null) endSessionLocked(mesh)
}

/** True when a link to [mesh] is up or on its way. A second dial would double every frame. */
@RequiresApi(Build.VERSION_CODES.S)
internal fun NighthawkBleLink.isLinkedLocked(mesh: ByteArray): Boolean = attToMesh.values.any { it.contentEquals(mesh) }

/** A first or last link changes how often to scan. */
@RequiresApi(Build.VERSION_CODES.S)
internal fun NighthawkBleLink.linksChangedLocked() {
    if (started && adapter != null && dutyHadLinks != hasLinks) applyDutyLocked()
}

/**
 * Starts a handshake with every linked neighbor that has no session. The engine ignores this for
 * the others. A handshake frame can get lost, and nothing else would try again while the link is up.
 * The engine also takes a new identity every few hours, which ends its sessions but not the links.
 */
@RequiresApi(Build.VERSION_CODES.S)
internal fun NighthawkBleLink.checkSessionsLocked() {
    val current = MeshNative.peerId()
    if (current != null && advertising && !current.contentEquals(sessionHint)) {
        adapter?.let { restartAdvertisingLocked(it) }
    }
    val linked = meshToAtt.filterValues { isUsableLocked(it) }.keys.mapNotNull { hex -> attToMesh[meshToAtt[hex]] }
    if (linked.isEmpty()) return
    MeshNative.ingest(ENGINE_NUDGE)
    linked.forEach { MeshNative.neighborUp(it) }
    onEngineFlush?.invoke()
}

/** Right after Bluetooth comes on, the stack can still lack its server, scanner or advertiser. */
@RequiresApi(Build.VERSION_CODES.S)
internal fun NighthawkBleLink.retryBootLocked() {
    bootRetries += 1
    val retry =
        Runnable {
            if (!started) return@Runnable
            if (gattServer != null && scanner != null) {
                // Only advertising was missing: do not churn the scanner.
                adapter?.let { if (!advertising && !advertiseStartPending) restartAdvertisingLocked(it) }
            } else {
                startRadioLocked()
            }
        }
    bootRetry = retry
    Twig.warn { "mesh: radio not ready, trying again" }
    radio?.postDelayed(retry, MeshScanRecovery.delayMs(MeshScanRecovery.INTERNAL_ERROR, bootRetries))
}

@RequiresApi(Build.VERSION_CODES.S)
internal fun NighthawkBleLink.retryAdvertisingLocked(errorCode: Int) {
    if (!MeshScanRecovery.shouldRetryAdvertising(errorCode)) return
    advertiseRetries += 1
    advertiseRetry?.let { radio?.removeCallbacks(it) }
    val retry =
        Runnable {
            advertiseRetry = null
            val idle = started && !advertising && !advertiseStartPending
            if (idle) adapter?.let { restartAdvertisingLocked(it) }
        }
    advertiseRetry = retry
    radio?.postDelayed(retry, MeshScanRecovery.delayMs(MeshScanRecovery.INTERNAL_ERROR, advertiseRetries))
}

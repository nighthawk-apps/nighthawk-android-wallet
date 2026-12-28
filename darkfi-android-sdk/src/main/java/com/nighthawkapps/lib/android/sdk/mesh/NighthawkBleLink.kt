@file:Suppress("TooManyFunctions")

package com.nighthawkapps.lib.android.sdk.mesh

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelUuid
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.nighthawkapps.lib.android.spackle.Twig
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val UNSIGNED_BYTE_MASK: Int = 0xFF

internal interface MeshRadioHandle {
    val peerCount: Int
    var onEngineFlush: (() -> Unit)?

    /** Peer table size changed (admit/forget/teardown). Radio thread. */
    var onPeerCountChanged: ((Int) -> Unit)?

    fun start()

    fun stop()

    fun setPower(
        foreground: Boolean,
        charging: Boolean,
        gatewayArmed: Boolean,
        alwaysOn: Boolean = true,
    )

    fun send(frame: ByteArray)
}

/**
 * Dual-role BLE radio. Packet semantics stay in Rust / [MeshWireCodec].
 * Does not log Bluetooth addresses.
 */
@RequiresApi(Build.VERSION_CODES.S)
class NighthawkBleLink(
    internal val context: Context,
    internal val sink: MeshLinkSink,
) : MeshRadioHandle {
    internal val peers =
        MeshPeerTable().also { table ->
            table.onSizeChanged = { n -> onPeerCountChanged?.invoke(n) }
        }

    /** Notifications of a phone we dialled, and writes to our server. One address can carry both. */
    internal val inboxAssemblers = ConcurrentHashMap<String, AttFrameAssembler>()
    internal val serverAssemblers = ConcurrentHashMap<String, AttFrameAssembler>()
    internal val clientGatts = ConcurrentHashMap<String, BluetoothGatt>()
    internal val serverDevices = ConcurrentHashMap<String, BluetoothDevice>()
    internal val sessionHint = ByteArray(MeshWireCodec.SENDER_LEN)
    internal val meshToAtt = ConcurrentHashMap<String, String>()
    internal val attToMesh = ConcurrentHashMap<String, ByteArray>()
    internal val discoveryStarted = ConcurrentHashMap.newKeySet<String>()

    /** Client-route chunk writes, per link, with busy backoff. Radio thread only. */
    internal val clientWrites = MeshChunkWriteQueue { delayMs, task -> radio?.postDelayed(task, delayMs) }

    /** Notifications to a phone that dialled us, one in flight per link. Radio thread only. */
    internal val serverWrites = MeshChunkWriteQueue { delayMs, task -> radio?.postDelayed(task, delayMs) }
    internal val notifying = HashSet<String>()

    /** Links we dialled that are subscribed, and phones that subscribed to us. */
    internal val readyClients: MutableSet<String> = ConcurrentHashMap.newKeySet()
    internal val serverSubscribers = HashSet<String>()
    internal val linkMtu = ConcurrentHashMap<String, Int>()
    internal val dialBackoff = MeshDialBackoff()
    internal val sessionWatch = MeshSessionWatch()
    internal val hasLinks: Boolean get() = readyClients.isNotEmpty() || serverDevices.isNotEmpty()

    /** [hasLinks] when the scan duty was last applied. */
    internal var dutyHadLinks: Boolean? = null
    internal var bootRetry: Runnable? = null
    internal var bootRetries = 0
    internal var advertiseRetries = 0

    override var onEngineFlush: (() -> Unit)? = null

    override var onPeerCountChanged: ((Int) -> Unit)? = null

    @Volatile internal var thread: HandlerThread? = null

    @Volatile internal var radio: Handler? = null
    internal var adapter: BluetoothAdapter? = null
    internal var scanner: BluetoothLeScanner? = null
    internal var advertiser: BluetoothLeAdvertiser? = null
    internal var gattServer: BluetoothGattServer? = null

    @Volatile internal var scanning = false

    /** Transient scan failures. Reset after a startScan the stack accepts. */
    internal var scanRetries = 0

    private var scanRestart: Runnable? = null
    internal var advertiseRetry: Runnable? = null
    private var lastScanDuty: MeshScanDuty? = null
    private var lastScanForeground: Boolean? = null

    @Volatile internal var advertising = false

    /** True from startAdvertising until the stack accepts or rejects the set. */
    @Volatile internal var advertiseStartPending = false

    /** Advertise mode last requested. Scan duty must not tear this down. */
    @Volatile internal var advertisedForeground: Boolean? = null

    @Volatile internal var started = false

    @Volatile internal var foreground = true

    @Volatile internal var charging = false

    @Volatile internal var gatewayArmed = false

    @Volatile internal var alwaysOn = true

    private val sessionCheck =
        object : Runnable {
            override fun run() {
                if (!started) return
                checkSessionsLocked()
                radio?.postDelayed(this, SESSION_CHECK_MS)
            }
        }

    internal val adapterReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                ctx: Context?,
                intent: Intent?,
            ) {
                if (intent?.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                radio?.post {
                    when (state) {
                        BluetoothAdapter.STATE_OFF, BluetoothAdapter.STATE_TURNING_OFF -> tearDownRadio()

                        // Whatever is left from before the radio came on is dead, even if the
                        // "off" in between was never delivered.
                        BluetoothAdapter.STATE_ON -> if (started) restartRadioLocked()
                    }
                }
            }
        }

    override fun start() {
        if (!MeshPermissionGate.isMeshSdkSupported() || !MeshPermissionGate.hasBlePermissions(context)) {
            Twig.warn { "mesh: radio start refused (sdk or permission)" }
            return
        }
        if (started) return
        started = true
        val t = HandlerThread("nh-mesh-radio").also { it.start() }
        thread = t
        radio = Handler(t.looper)
        try {
            ContextCompat.registerReceiver(
                context,
                adapterReceiver,
                IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        } catch (e: SecurityException) {
            Twig.warn(e) { "mesh: adapter receiver not registered" }
        } catch (e: IllegalStateException) {
            Twig.warn(e) { "mesh: adapter receiver not registered" }
        } catch (e: IllegalArgumentException) {
            Twig.warn(e) { "mesh: adapter receiver not registered" }
        }
        radio?.post { startRadioLocked() }
        radio?.postDelayed(sessionCheck, SESSION_CHECK_MS)
    }

    private fun restartRadioLocked() {
        tearDownRadio()
        startRadioLocked()
    }

    override fun stop() {
        started = false
        radio?.post { tearDownRadio() }
        try {
            context.unregisterReceiver(adapterReceiver)
        } catch (_: Exception) {
        }
        radio?.post {
            thread?.quitSafely()
            thread = null
            radio = null
        }
    }

    override fun setPower(
        foreground: Boolean,
        charging: Boolean,
        gatewayArmed: Boolean,
        alwaysOn: Boolean,
    ) {
        this.foreground = foreground
        this.charging = charging
        this.gatewayArmed = gatewayArmed
        this.alwaysOn = alwaysOn
        radio?.post { applyDutyLocked() }
    }

    override fun send(frame: ByteArray) {
        radio?.post { BleChunks.send(this, frame) }
    }

    override val peerCount: Int get() = peers.size

    @SuppressLint("MissingPermission")
    internal fun startRadioLocked() {
        val mgr = context.getSystemService(BluetoothManager::class.java) ?: return
        bootRetry?.let { radio?.removeCallbacks(it) }
        bootRetry = null
        if (BleRadioBoot.start(this, mgr)) bootRetries = 0 else retryBootLocked()
    }

    @SuppressLint("MissingPermission")
    internal fun tearDownRadio() {
        cancelDutyTimersLocked()
        bootRetry?.let { radio?.removeCallbacks(it) }
        bootRetry = null
        advertiseRetry?.let { radio?.removeCallbacks(it) }
        advertiseRetry = null
        advertiseRetries = 0
        dutyHadLinks = null
        stopScanLocked()
        try {
            advertiser?.stopAdvertising(advertiseCallback)
        } catch (_: Exception) {
        }
        advertising = false
        advertiseStartPending = false
        advertisedForeground = null
        advertiser = null
        clientGatts.values.forEach { gatt ->
            try {
                gatt.disconnect()
                gatt.close()
            } catch (_: Exception) {
            }
        }
        clientGatts.clear()
        discoveryStarted.clear()
        try {
            gattServer?.close()
        } catch (_: Exception) {
        }
        gattServer = null
        serverDevices.clear()
        // Otherwise the engine refuses the handshake of a neighbor that saw the link end.
        attToMesh.values.forEach { MeshNative.neighborDown(it) }
        meshToAtt.clear()
        attToMesh.clear()
        peers.clear()
        inboxAssemblers.clear()
        serverAssemblers.clear()
        clientWrites.clear()
        serverWrites.clear()
        notifying.clear()
        readyClients.clear()
        serverSubscribers.clear()
        linkMtu.clear()
        dialBackoff.clear()
        sessionWatch.clear()
        scanner = null
        adapter = null
    }

    @SuppressLint("MissingPermission")
    internal fun startAdvertisingLocked(ad: BluetoothAdapter) {
        val adv = ad.bluetoothLeAdvertiser ?: return
        advertiser = adv
        val pid = MeshNative.peerId()
        if (pid != null && pid.size == MeshWireCodec.SENDER_LEN) {
            System.arraycopy(pid, 0, sessionHint, 0, MeshWireCodec.SENDER_LEN)
        } else {
            SecureRandom().nextBytes(sessionHint)
        }
        val settings =
            AdvertiseSettings
                .Builder()
                .setAdvertiseMode(
                    if (foreground) {
                        AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY
                    } else {
                        AdvertiseSettings.ADVERTISE_MODE_LOW_POWER
                    },
                ).setConnectable(true)
                .setTimeout(0)
                .build()
        val data =
            AdvertiseData
                .Builder()
                .addServiceUuid(ParcelUuid(MeshGattConstants.SERVICE_UUID))
                .setIncludeDeviceName(false)
                .build()
        val scan =
            AdvertiseData
                .Builder()
                .addServiceData(ParcelUuid(MeshGattConstants.SERVICE_UUID), sessionHint)
                .build()
        advertiseStartPending = true
        advertisedForeground = foreground
        try {
            adv.startAdvertising(settings, data, scan, advertiseCallback)
        } catch (e: SecurityException) {
            advertiseStartPending = false
            advertising = false
            Twig.warn(e) { "mesh: advertise failed" }
        } catch (e: IllegalStateException) {
            advertiseStartPending = false
            advertising = false
            Twig.warn(e) { "mesh: advertise failed" }
        } catch (e: IllegalArgumentException) {
            advertiseStartPending = false
            advertising = false
            Twig.warn(e) { "mesh: advertise failed" }
        }
    }

    internal val advertiseCallback =
        object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                radio?.post {
                    advertising = true
                    advertiseStartPending = false
                    advertiseRetries = 0
                } ?: run {
                    advertising = true
                    advertiseStartPending = false
                }
            }

            override fun onStartFailure(errorCode: Int) {
                radio?.post {
                    advertising = false
                    advertiseStartPending = false
                    Twig.warn { "mesh: advertise error $errorCode" }
                    retryAdvertisingLocked(errorCode)
                } ?: run {
                    advertising = false
                    advertiseStartPending = false
                    Twig.warn { "mesh: advertise error $errorCode" }
                }
            }
        }

    private val dutyRunnables = mutableListOf<Runnable>()

    private fun cancelDutyTimersLocked() {
        val handler = radio ?: return
        scanRestart?.let { handler.removeCallbacks(it) }
        scanRestart = null
        for (r in dutyRunnables) {
            handler.removeCallbacks(r)
        }
        dutyRunnables.clear()
    }

    internal fun handleScanFailedLocked(errorCode: Int) {
        cancelDutyTimersLocked()
        stopScanLocked()
        Twig.warn { "mesh: scan failed $errorCode" }
        if (!started || !MeshScanRecovery.shouldRetry(errorCode)) {
            scanRetries = 0
            return
        }
        scanRetries += 1
        val delay = MeshScanRecovery.delayMs(errorCode, scanRetries)
        // Re-enter through the duty cycle: the failure cancelled its timers.
        val restart =
            Runnable {
                scanRestart = null
                if (started && !scanning) applyDutyLocked()
            }
        scanRestart = restart
        dutyRunnables += restart
        radio?.postDelayed(restart, delay)
    }

    internal fun applyDutyLocked() {
        dutyHadLinks = hasLinks
        val duty =
            MeshPowerPolicy.scanDuty(
                foreground = foreground,
                hasPeers = hasLinks,
                charging = charging,
                gatewayArmed = gatewayArmed,
                alwaysOn = alwaysOn,
            )
        adapter?.let { ad ->
            // onStartSuccess is async. Stopping the set before that callback
            // makes the stack unregister and start again in a tight loop.
            val keepAdvertising = (advertiseStartPending || advertising) && advertisedForeground == foreground
            if (!keepAdvertising) {
                restartAdvertisingLocked(ad)
            }
        }
        val keep =
            MeshPowerPolicy.keepsCurrentScan(
                duty = duty,
                lastDuty = lastScanDuty,
                foregroundChanged = foreground != lastScanForeground,
                scanning = scanning,
                restartPending = scanRestart != null,
            )
        if (keep) return
        lastScanDuty = duty
        lastScanForeground = foreground
        cancelDutyTimersLocked()
        stopScanLocked()
        if (duty.scanOnMs == 0L) {
            return
        }
        startScanLocked()
        if (!duty.isContinuous) {
            val stopScan = Runnable { stopScanLocked() }
            val restartDuty = Runnable { if (started) applyDutyLocked() }
            dutyRunnables += stopScan
            dutyRunnables += restartDuty
            radio?.postDelayed(stopScan, duty.scanOnMs)
            radio?.postDelayed(restartDuty, duty.scanOnMs + duty.scanOffMs)
        }
    }

    internal val scanCallback =
        object : ScanCallback() {
            @SuppressLint("MissingPermission")
            override fun onScanResult(
                callbackType: Int,
                result: ScanResult?,
            ) {
                val device = result?.device ?: return
                val rssi = result.rssi
                radio?.post {
                    // Reset retry counter only once the stack actually delivers results.
                    scanRetries = 0
                    considerConnectLocked(
                        device,
                        result.scanRecord?.getServiceData(ParcelUuid(MeshGattConstants.SERVICE_UUID)),
                        rssi,
                    )
                }
            }

            override fun onScanFailed(errorCode: Int) {
                radio?.post { handleScanFailedLocked(errorCode) } ?: handleScanFailedLocked(errorCode)
            }
        }

    internal val clientCallback =
        object : BluetoothGattCallback() {
            @SuppressLint("MissingPermission")
            override fun onConnectionStateChange(
                gatt: BluetoothGatt,
                status: Int,
                newState: Int,
            ) {
                val id = gatt.device.address
                radio?.post {
                    if (!isCurrentLocked(gatt)) return@post
                    if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                        peers.markConnected(id)
                        val requested =
                            try {
                                gatt.requestMtu(MeshGattConstants.REQUEST_MTU)
                            } catch (_: Exception) {
                                false
                            }
                        if (!requested) BleConnect.discoverOnce(this@NighthawkBleLink, gatt)
                    } else if (readyClients.contains(id)) {
                        dropPeerLocked(id)
                    } else {
                        clientFailedLocked(id)
                    }
                }
            }

            override fun onMtuChanged(
                gatt: BluetoothGatt,
                mtu: Int,
                status: Int,
            ) {
                radio?.post {
                    if (!isCurrentLocked(gatt)) return@post
                    if (status == BluetoothGatt.GATT_SUCCESS) linkMtu[gatt.device.address] = mtu
                    BleConnect.discoverOnce(this@NighthawkBleLink, gatt)
                }
            }

            override fun onServicesDiscovered(
                gatt: BluetoothGatt,
                status: Int,
            ) {
                radio?.post {
                    if (!isCurrentLocked(gatt)) return@post
                    if (status == BluetoothGatt.GATT_SUCCESS) {
                        subscribeLocked(gatt)
                    } else {
                        Twig.warn { "mesh: discovery status $status" }
                        clientFailedLocked(gatt.device.address)
                    }
                }
            }

            override fun onServiceChanged(gatt: BluetoothGatt) {
                radio?.post { if (isCurrentLocked(gatt)) renewClientLocked(gatt) }
            }

            override fun onDescriptorWrite(
                gatt: BluetoothGatt,
                descriptor: BluetoothGattDescriptor,
                status: Int,
            ) {
                if (descriptor.uuid != MeshGattConstants.CCCD_UUID) return
                radio?.post {
                    if (!isCurrentLocked(gatt)) return@post
                    if (status == BluetoothGatt.GATT_SUCCESS) {
                        clientReadyLocked(gatt.device.address)
                    } else {
                        Twig.warn { "mesh: cccd status $status" }
                        clientFailedLocked(gatt.device.address)
                    }
                }
            }

            override fun onCharacteristicWrite(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int,
            ) {
                radio?.post {
                    if (!isCurrentLocked(gatt)) return@post
                    chunkDoneLocked(gatt.device.address, status, clientWrites)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
            ) {
                val value = characteristic.value ?: return
                radio?.post { if (isCurrentLocked(gatt)) ingestAttLocked(gatt.device.address, value, inboxAssemblers) }
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
            ) {
                radio?.post { if (isCurrentLocked(gatt)) ingestAttLocked(gatt.device.address, value, inboxAssemblers) }
            }
        }

    internal val serverCallback =
        object : BluetoothGattServerCallback() {
            override fun onConnectionStateChange(
                device: BluetoothDevice,
                status: Int,
                newState: Int,
            ) {
                val id = device.address
                radio?.post {
                    if (newState == BluetoothProfile.STATE_CONNECTED) {
                        if (status != BluetoothGatt.GATT_SUCCESS) return@post
                        serverDevices[id] = device
                        serverAssemblers.remove(id)
                        serverSubscribers.remove(id)
                        val evicted = peers.admit(id, monotonicMs())
                        if (evicted != null) dropPeerLocked(evicted)
                        linksChangedLocked()
                    } else {
                        serverPeerGoneLocked(id)
                    }
                }
            }

            override fun onMtuChanged(
                device: BluetoothDevice,
                mtu: Int,
            ) {
                radio?.post { if (serverDevices.containsKey(device.address)) linkMtu[device.address] = mtu }
            }

            override fun onNotificationSent(
                device: BluetoothDevice,
                status: Int,
            ) {
                radio?.post {
                    if (notifying.remove(device.address)) chunkDoneLocked(device.address, status, serverWrites)
                }
            }

            override fun onCharacteristicReadRequest(
                device: BluetoothDevice,
                requestId: Int,
                offset: Int,
                characteristic: BluetoothGattCharacteristic,
            ) {
                try {
                    gattServer?.sendResponse(
                        device,
                        requestId,
                        BluetoothGatt.GATT_READ_NOT_PERMITTED,
                        offset,
                        null,
                    )
                } catch (_: Exception) {
                }
            }

            @SuppressLint("MissingPermission")
            override fun onCharacteristicWriteRequest(
                device: BluetoothDevice,
                requestId: Int,
                characteristic: BluetoothGattCharacteristic,
                preparedWrite: Boolean,
                responseNeeded: Boolean,
                offset: Int,
                value: ByteArray?,
            ) {
                if (characteristic.uuid != MeshGattConstants.CHARACTERISTIC_UUID || preparedWrite || offset != 0) {
                    rejectWrite(device, requestId, responseNeeded, offset)
                    return
                }
                val bytes = value ?: ByteArray(0)
                radio?.post {
                    // Late data of a phone that we already gave up has no link to belong to.
                    if (serverDevices.containsKey(device.address)) {
                        ingestAttLocked(device.address, bytes, serverAssemblers)
                    }
                }
                if (responseNeeded) {
                    try {
                        gattServer?.sendResponse(
                            device,
                            requestId,
                            BluetoothGatt.GATT_SUCCESS,
                            offset,
                            value,
                        )
                    } catch (_: Exception) {
                    }
                }
            }

            @SuppressLint("MissingPermission")
            override fun onDescriptorWriteRequest(
                device: BluetoothDevice,
                requestId: Int,
                descriptor: BluetoothGattDescriptor,
                preparedWrite: Boolean,
                responseNeeded: Boolean,
                offset: Int,
                value: ByteArray?,
            ) {
                if (descriptor.uuid != MeshGattConstants.CCCD_UUID || preparedWrite || offset != 0) {
                    rejectWrite(device, requestId, responseNeeded, offset)
                    return
                }
                val subscribes = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE.contentEquals(value)
                radio?.post {
                    if (!serverDevices.containsKey(device.address)) return@post
                    if (subscribes) serverSubscribedLocked(device.address) else serverSubscribers.remove(device.address)
                }
                if (responseNeeded) {
                    try {
                        gattServer?.sendResponse(
                            device,
                            requestId,
                            BluetoothGatt.GATT_SUCCESS,
                            offset,
                            value,
                        )
                    } catch (_: Exception) {
                    }
                }
            }

            private fun rejectWrite(
                device: BluetoothDevice,
                requestId: Int,
                responseNeeded: Boolean,
                offset: Int,
            ) {
                if (!responseNeeded) return
                try {
                    gattServer?.sendResponse(
                        device,
                        requestId,
                        BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED,
                        offset,
                        null,
                    )
                } catch (_: Exception) {
                }
            }
        }
}

@RequiresApi(Build.VERSION_CODES.S)
@SuppressLint("MissingPermission")
internal fun NighthawkBleLink.restartAdvertisingLocked(ad: BluetoothAdapter) {
    if (advertiseStartPending && advertisedForeground == foreground) return
    try {
        advertiser?.stopAdvertising(advertiseCallback)
    } catch (_: Exception) {
    }
    advertising = false
    advertiseStartPending = false
    startAdvertisingLocked(ad)
}

@RequiresApi(Build.VERSION_CODES.S)
@SuppressLint("MissingPermission")
private fun NighthawkBleLink.startScanLocked() {
    val sc = scanner ?: return
    if (scanning) return
    val filter =
        ScanFilter
            .Builder()
            .setServiceUuid(ParcelUuid(MeshGattConstants.SERVICE_UUID))
            .build()
    val settings =
        ScanSettings
            .Builder()
            .setScanMode(
                if (foreground) {
                    // Low latency asks the controller for the scan response,
                    // which is where the mesh id is advertised.
                    ScanSettings.SCAN_MODE_LOW_LATENCY
                } else {
                    ScanSettings.SCAN_MODE_LOW_POWER
                },
            ).setReportDelay(0)
            .build()
    try {
        sc.startScan(listOf(filter), settings, scanCallback)
        scanning = true
    } catch (e: SecurityException) {
        Twig.warn(e) { "mesh: scan start failed" }
    } catch (e: IllegalStateException) {
        Twig.warn(e) { "mesh: scan start failed; scheduling recovery" }
        handleScanFailedLocked(ScanCallback.SCAN_FAILED_INTERNAL_ERROR)
    } catch (e: IllegalArgumentException) {
        Twig.warn(e) { "mesh: scan start failed" }
    }
}

/** Stop the stack registration even when [scanning] was already cleared. */
@RequiresApi(Build.VERSION_CODES.S)
@SuppressLint("MissingPermission")
private fun NighthawkBleLink.stopScanLocked() {
    try {
        scanner?.stopScan(scanCallback)
    } catch (_: Exception) {
    }
    scanning = false
}

@RequiresApi(Build.VERSION_CODES.S)
@SuppressLint("MissingPermission")
private fun NighthawkBleLink.considerConnectLocked(
    device: BluetoothDevice,
    advertisedMeshId: ByteArray?,
    rssi: Int,
) {
    val meshId = MeshScanGate.meshIdFromAdvertisement(advertisedMeshId)
    if (device.address == adapter?.address || meshId == null) return
    val id = BleConnect.connectableId(this, device)
    if (id != null) {
        val mayDial = !isLinkedLocked(meshId) && dialBackoff.allows(id, monotonicMs())
        if (mayDial) BleConnect.open(this, device, id, meshId, rssi)
    } else {
        val existing = device.address
        if (existing != null) {
            peers.updateRssi(existing, rssi)
            if (MeshScanGate.shouldAttach(alreadyLinked = true, meshId = meshId)) {
                BleConnect.attachAdvertisedMesh(this, existing, meshId)
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.S)
@SuppressLint("MissingPermission")
internal fun NighthawkBleLink.dropPeerLocked(id: String) {
    unbindLocked(id)
    closeRadioLocked(id)
    linksChangedLocked()
}

/** Ends what we hold of [id] on the radio, in both directions. */
@RequiresApi(Build.VERSION_CODES.S)
@SuppressLint("MissingPermission")
private fun NighthawkBleLink.closeRadioLocked(id: String) {
    discoveryStarted.remove(id)
    readyClients.remove(id)
    serverSubscribers.remove(id)
    linkMtu.remove(id)
    clientGatts.remove(id)?.let { gatt ->
        try {
            gatt.disconnect()
            gatt.close()
        } catch (_: Exception) {
        }
    }
    serverDevices.remove(id)?.let { device ->
        try {
            gattServer?.cancelConnection(device)
        } catch (_: Exception) {
        }
    }
    peers.forget(id)
    forgetStreamsLocked(id)
}

/** [id] disconnected from our GATT server. Unless we also dialled it, nothing is left of the link. */
@RequiresApi(Build.VERSION_CODES.S)
internal fun NighthawkBleLink.serverPeerGoneLocked(id: String) {
    serverDevices.remove(id)
    serverSubscribers.remove(id)
    if (!clientGatts.containsKey(id)) dropPeerLocked(id)
}

@RequiresApi(Build.VERSION_CODES.S)
private fun NighthawkBleLink.ingestAttLocked(
    peerId: String,
    chunk: ByteArray,
    assemblers: ConcurrentHashMap<String, AttFrameAssembler>,
) {
    val asm = assemblers.getOrPut(peerId) { AttFrameAssembler() }
    for (frame in asm.ingest(chunk)) {
        val nowMs = monotonicMs()
        MeshWireCodec.decode(frame)?.let { packet ->
            val hex = meshHex(packet.sender)
            val fromAnnounce = packet.type == MeshWireCodec.NH_ANNOUNCE
            rememberMeshLocked(peerId, packet.sender, fromAnnounce = fromAnnounce, nowMs = nowMs)
            if (sessionWatch.lostByPeer(peerId, hex, packet, nowMs)) {
                Twig.info { "mesh: neighbor lost its session" }
                MeshNative.neighborDown(packet.sender)
            }
        }
        sink.onLinkFrame(frame)
    }
}

/** The stack is done with one chunk. One that it lost leaves a hole in the stream: start over. */
@RequiresApi(Build.VERSION_CODES.S)
private fun NighthawkBleLink.chunkDoneLocked(
    id: String,
    status: Int,
    writes: MeshChunkWriteQueue,
) {
    if (status == BluetoothGatt.GATT_SUCCESS) {
        writes.resume(id)
    } else {
        Twig.warn { "mesh: write status $status, dropping link" }
        dropPeerLocked(id)
    }
}

@RequiresApi(Build.VERSION_CODES.S)
internal fun NighthawkBleLink.rememberMeshLocked(
    attKey: String,
    meshId: ByteArray,
    fromAnnounce: Boolean = true,
    nowMs: Long = monotonicMs(),
) {
    if (meshId.size != MeshWireCodec.SENDER_LEN) return
    val known = attToMesh[attKey]
    if (known != null && known.contentEquals(meshId)) return
    val hex = meshHex(meshId)
    val bound = meshToAtt[hex]?.takeIf { isUsableLocked(it) }
    val sameDirection = bound != null && clientGatts.containsKey(bound) == clientGatts.containsKey(attKey)
    val stale = MeshRedundantLink.radioToRetire(bound, attKey, sameDirection)
    // Anyone nearby can send a frame in another phone's name. It must not end a link in use.
    if (stale != null && sessionWatch.recentlyActive(stale, hex, nowMs)) return
    // The phone at this address has a new identity.
    if (known != null) unbindLocked(attKey)
    attToMesh[attKey] = meshId
    if (stale != null) {
        attToMesh.remove(stale)
        closeRadioLocked(stale)
        meshToAtt[hex] = attKey
        endSessionLocked(meshId)
        if (fromAnnounce) MeshNative.neighborUp(meshId)
    } else {
        routeLocked(attKey, meshId)
    }
}

private val HEX_DIGITS = "0123456789abcdef".toCharArray()
private const val NIBBLE_SHIFT: Int = 4
private const val NIBBLE_MASK: Int = 0x0F

/** Lowercase hex without a `String.format` per byte; runs on every unicast send. */
internal fun meshHex(id: ByteArray): String {
    val out = CharArray(id.size * 2)
    for (i in id.indices) {
        val v = id[i].toInt() and UNSIGNED_BYTE_MASK
        out[i * 2] = HEX_DIGITS[v ushr NIBBLE_SHIFT]
        out[i * 2 + 1] = HEX_DIGITS[v and NIBBLE_MASK]
    }
    return String(out)
}

@RequiresApi(Build.VERSION_CODES.S)
private object BleRadioBoot {
    @SuppressLint("MissingPermission")
    fun start(
        link: NighthawkBleLink,
        mgr: BluetoothManager,
    ): Boolean {
        val ad = mgr.adapter ?: return true
        if (!ad.isEnabled) {
            // The adapter broadcast starts the radio later.
            Twig.warn { "mesh: bluetooth adapter off" }
            return true
        }
        link.adapter = ad
        if (link.gattServer == null) {
            link.gattServer = openServer(link, mgr)
        }
        link.scanner = ad.bluetoothLeScanner
        link.applyDutyLocked()
        val advertises = link.advertiser != null || !ad.isMultipleAdvertisementSupported
        return link.gattServer != null && link.scanner != null && advertises
    }

    @SuppressLint("MissingPermission")
    fun openServer(
        link: NighthawkBleLink,
        mgr: BluetoothManager,
    ): BluetoothGattServer? {
        val server = mgr.openGattServer(link.context, link.serverCallback) ?: return null
        return installMeshService(server)
    }

    private fun installMeshService(server: BluetoothGattServer): BluetoothGattServer? {
        if (!addMeshService(server)) {
            server.close()
            return null
        }
        return server
    }

    private fun addMeshService(server: BluetoothGattServer): Boolean {
        val service =
            BluetoothGattService(
                MeshGattConstants.SERVICE_UUID,
                BluetoothGattService.SERVICE_TYPE_PRIMARY,
            )
        val ch =
            BluetoothGattCharacteristic(
                MeshGattConstants.CHARACTERISTIC_UUID,
                BluetoothGattCharacteristic.PROPERTY_WRITE or
                    BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE or
                    BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_WRITE,
            )
        ch.addDescriptor(
            BluetoothGattDescriptor(
                MeshGattConstants.CCCD_UUID,
                BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE,
            ),
        )
        service.addCharacteristic(ch)
        return server.addService(service)
    }
}

@RequiresApi(Build.VERSION_CODES.S)
internal object BleConnect {
    fun connectableId(
        link: NighthawkBleLink,
        device: BluetoothDevice,
    ): String? {
        val id = device.address ?: return null
        return if (alreadyLinked(link, id)) null else id
    }

    @SuppressLint("MissingPermission")
    fun open(
        link: NighthawkBleLink,
        device: BluetoothDevice,
        id: String,
        advertisedMeshId: ByteArray?,
        rssi: Int,
    ) {
        // Every discovery dials at once, in the foreground and the background
        // alike; nothing waits in a coalescing timer. So the newcomer can always
        // connect immediately, which is what lets it preempt a stalled connect.
        val result =
            link.peers.admitWithRssi(
                id = id,
                rssi = rssi,
                nowMs = System.currentTimeMillis(),
                canConnectImmediately = true,
                pending = true,
            )
        when (result) {
            MeshPeerTable.AdmitResult.Rejected -> {
                return
            }

            is MeshPeerTable.AdmitResult.Admitted -> {
                if (result.evicted != null) link.dropPeerLocked(result.evicted)
            }
        }
        if (advertisedMeshId != null && advertisedMeshId.size == MeshWireCodec.SENDER_LEN) {
            link.rememberMeshLocked(id, advertisedMeshId)
        }
        try {
            // Null when the stack has no room, although the platform type does not say so.
            val gatt: BluetoothGatt? =
                device.connectGatt(
                    link.context,
                    false,
                    link.clientCallback,
                    BluetoothDevice.TRANSPORT_LE,
                )
            if (gatt == null) {
                Twig.warn { "mesh: no connection available" }
                link.clientFailedLocked(id)
            } else {
                link.clientGatts[id] = gatt
                link.limitSetupTimeLocked(gatt)
            }
        } catch (e: SecurityException) {
            fail(link, id, e)
        } catch (e: IllegalArgumentException) {
            fail(link, id, e)
        } catch (e: IllegalStateException) {
            fail(link, id, e)
        }
    }

    private fun alreadyLinked(
        link: NighthawkBleLink,
        id: String,
    ): Boolean = id == link.adapter?.address || link.clientGatts.containsKey(id)

    private fun fail(
        link: NighthawkBleLink,
        id: String,
        error: Exception,
    ) {
        Twig.warn(error) { "mesh: connect failed" }
        link.clientFailedLocked(id)
    }

    @SuppressLint("MissingPermission")
    fun discoverOnce(
        link: NighthawkBleLink,
        gatt: BluetoothGatt,
    ) {
        val id = gatt.device.address ?: return
        if (!link.discoveryStarted.add(id)) return
        try {
            if (!gatt.discoverServices()) link.discoveryStarted.remove(id)
        } catch (_: Exception) {
            link.discoveryStarted.remove(id)
        }
    }

    @SuppressLint("MissingPermission")
    fun writeCccd(
        gatt: BluetoothGatt,
        descriptor: BluetoothGattDescriptor,
    ): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val code =
                gatt.writeDescriptor(
                    descriptor,
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE,
                )
            code == BluetoothStatusCodes.SUCCESS
        } else {
            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            gatt.writeDescriptor(descriptor)
        }

    fun handshake(
        link: NighthawkBleLink,
        meshId: ByteArray,
    ) {
        MeshNative.neighborUp(meshId)
        link.onEngineFlush?.invoke()
        Twig.info { "mesh: neighbor handshake" }
    }

    @SuppressLint("MissingPermission")
    fun attachAdvertisedMesh(
        link: NighthawkBleLink,
        att: String,
        meshId: ByteArray,
    ) {
        val known = link.attToMesh[att]
        link.rememberMeshLocked(att, meshId)
        if (known != null && known.contentEquals(meshId)) return
        if (link.readyClients.contains(att)) handshake(link, meshId)
    }
}

private class ClientCh(
    val gatt: BluetoothGatt,
    val ch: BluetoothGattCharacteristic,
)

private class ServerCh(
    val server: BluetoothGattServer,
    val device: BluetoothDevice,
    val ch: BluetoothGattCharacteristic,
)

@RequiresApi(Build.VERSION_CODES.S)
private object BleChunks {
    class OutFrame(
        val chunks: List<ByteArray>,
        val streamId: ByteArray?,
        val urgent: Boolean,
    )

    @SuppressLint("MissingPermission")
    fun send(
        link: NighthawkBleLink,
        frame: ByteArray,
    ) {
        val pkt = MeshWireCodec.decode(frame) ?: return
        val dest = pkt.recipient
        if (dest == null || dest.size != MeshWireCodec.SENDER_LEN) return
        val att = link.meshToAtt[meshHex(dest)] ?: return
        // Each link has its own MTU. A chunk that is too long for its link arrives cut off.
        val mtu = link.linkMtu[att] ?: MeshAttPolicy.DEFAULT_ATT_MTU
        val out =
            OutFrame(
                chunks = AttFrameSplitter.split(frame, MeshAttPolicy.writePayloadCap(mtu)),
                streamId = MeshWireCodec.fragmentStreamId(pkt),
                // A handshake that waits behind a long sync reply times out.
                urgent = pkt.type == MeshWireCodec.NH_NOISE_HS,
            )
        writeClient(link, att, MeshGattConstants.CHARACTERISTIC_UUID, out)
    }

    /**
     * Queue [out] on the client route for [att]. A rejected write is retried
     * on the same route with backoff ([MeshChunkWriteQueue]). Only a frame
     * that never started goes out whole over the server route; one that
     * stalled mid-frame drops the link, since the peer's length-prefixed stream
     * can no longer be resynced and reconnect resets both assemblers.
     */
    @SuppressLint("MissingPermission")
    fun writeClient(
        link: NighthawkBleLink,
        att: String,
        chUuid: UUID,
        out: OutFrame,
    ) {
        link.clientWrites.enqueue(
            att,
            out.chunks,
            write = { chunk ->
                val target = clientChar(link, att, chUuid)
                if (target == null) ChunkWrite.NO_TARGET else writeChunk(target, chunk)
            },
            streamId = out.streamId,
            urgent = out.urgent,
        ) { sentAny ->
            if (sentAny) {
                Twig.warn { "mesh: client write stalled mid-frame, dropping link" }
                link.dropPeerLocked(att)
            } else {
                writeServer(link, att, chUuid, out)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun writeChunk(
        target: ClientCh,
        chunk: ByteArray,
    ): ChunkWrite {
        val accepted =
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    target.gatt.writeCharacteristic(
                        target.ch,
                        chunk,
                        BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE,
                    ) == BluetoothStatusCodes.SUCCESS
                } else {
                    target.ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                    target.ch.value = chunk
                    target.gatt.writeCharacteristic(target.ch)
                }
            } catch (_: Exception) {
                false
            }
        return if (accepted) ChunkWrite.OK else ChunkWrite.BUSY
    }

    /**
     * Queue [out] as notifications. The stack drops what does not fit its buffer without a word,
     * so the next chunk waits until `onNotificationSent` reports the one before.
     */
    private fun writeServer(
        link: NighthawkBleLink,
        att: String,
        chUuid: UUID,
        out: OutFrame,
    ) {
        link.serverWrites.enqueue(
            att,
            out.chunks,
            write = { chunk -> notifyChunk(link, att, chUuid, chunk) },
            streamId = out.streamId,
            urgent = out.urgent,
        ) { sentAny ->
            if (sentAny || link.notifying.contains(att)) {
                Twig.warn { "mesh: notification stalled or missing ack, dropping link" }
                link.dropPeerLocked(att)
            }
        }
    }

    private fun notifyChunk(
        link: NighthawkBleLink,
        att: String,
        chUuid: UUID,
        chunk: ByteArray,
    ): ChunkWrite {
        val target = serverTarget(link, att, chUuid) ?: return ChunkWrite.NO_TARGET
        if (!link.notifying.add(att)) return ChunkWrite.BUSY
        if (startNotification(target, chunk)) return ChunkWrite.OK
        link.notifying.remove(att)
        return ChunkWrite.BUSY
    }

    @SuppressLint("MissingPermission")
    private fun startNotification(
        target: ServerCh,
        chunk: ByteArray,
    ): Boolean =
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                target.server.notifyCharacteristicChanged(target.device, target.ch, false, chunk) ==
                    BluetoothStatusCodes.SUCCESS
            } else {
                target.ch.value = chunk
                target.server.notifyCharacteristicChanged(target.device, target.ch, false)
            }
        } catch (_: Exception) {
            false
        }

    private fun clientChar(
        link: NighthawkBleLink,
        att: String,
        chUuid: UUID,
    ): ClientCh? {
        val gatt = link.clientGatts[att] ?: return null
        return clientCharacteristic(gatt, chUuid)
    }

    private fun clientCharacteristic(
        gatt: BluetoothGatt,
        chUuid: UUID,
    ): ClientCh? {
        val ch = gatt.getService(MeshGattConstants.SERVICE_UUID)?.getCharacteristic(chUuid) ?: return null
        return ClientCh(gatt, ch)
    }

    private fun serverTarget(
        link: NighthawkBleLink,
        att: String,
        chUuid: UUID,
    ): ServerCh? {
        val server = link.gattServer ?: return null
        return serverDevice(link, server, att, chUuid)
    }

    private fun serverDevice(
        link: NighthawkBleLink,
        server: BluetoothGattServer,
        att: String,
        chUuid: UUID,
    ): ServerCh? {
        val device = link.serverDevices[att] ?: return null
        return serverCharacteristic(server, device, chUuid)
    }

    private fun serverCharacteristic(
        server: BluetoothGattServer,
        device: BluetoothDevice,
        chUuid: UUID,
    ): ServerCh? {
        val ch = server.getService(MeshGattConstants.SERVICE_UUID)?.getCharacteristic(chUuid) ?: return null
        return ServerCh(server, device, ch)
    }
}

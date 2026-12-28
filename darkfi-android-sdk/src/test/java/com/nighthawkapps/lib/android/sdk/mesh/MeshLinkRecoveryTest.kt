package com.nighthawkapps.lib.android.sdk.mesh

import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Handler
import android.os.Looper
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Drives the real GATT callbacks of [NighthawkBleLink]; only the Bluetooth stack is replaced. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class MeshLinkRecoveryTest {
    private val app: Application get() = RuntimeEnvironment.getApplication() as Application
    private val received = mutableListOf<ByteArray>()
    private val link = NighthawkBleLink(app) { received += it }
    private val main = shadowOf(Looper.getMainLooper())

    @Before
    fun useTheTestLooper() {
        link.radio = Handler(Looper.getMainLooper())
    }

    private fun device(address: String): BluetoothDevice =
        (app.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter.getRemoteDevice(address)

    private fun characteristic(): BluetoothGattCharacteristic {
        val ch =
            BluetoothGattCharacteristic(
                MeshGattConstants.CHARACTERISTIC_UUID,
                BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_WRITE,
            )
        ch.addDescriptor(BluetoothGattDescriptor(MeshGattConstants.CCCD_UUID, BluetoothGattDescriptor.PERMISSION_WRITE))
        return ch
    }

    private fun service() =
        BluetoothGattService(MeshGattConstants.SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY).also {
            it.addCharacteristic(characteristic())
        }

    /** A dialled link, as [BleConnect.open] leaves it. */
    private fun dial(
        address: String,
        mesh: ByteArray = MESH_A,
        withService: Boolean = true,
    ): BluetoothGatt {
        val gatt = mock(BluetoothGatt::class.java)
        `when`(gatt.device).thenReturn(device(address))
        `when`(gatt.discoverServices()).thenReturn(true)
        `when`(gatt.setCharacteristicNotification(any(), anyBoolean())).thenReturn(true)
        `when`(gatt.writeDescriptor(any(), any())).thenReturn(BluetoothStatusCodes.SUCCESS)
        if (withService) `when`(gatt.getService(MeshGattConstants.SERVICE_UUID)).thenReturn(service())
        link.peers.admit(address, 0L)
        link.clientGatts[address] = gatt
        link.rememberMeshLocked(address, mesh)
        link.limitSetupTimeLocked(gatt)
        return gatt
    }

    private fun discovered(
        gatt: BluetoothGatt,
        status: Int = BluetoothGatt.GATT_SUCCESS,
    ) {
        link.clientCallback.onServicesDiscovered(gatt, status)
        main.idle()
    }

    private fun subscribed(gatt: BluetoothGatt) {
        val cccd = BluetoothGattDescriptor(MeshGattConstants.CCCD_UUID, BluetoothGattDescriptor.PERMISSION_WRITE)
        link.clientCallback.onDescriptorWrite(gatt, cccd, BluetoothGatt.GATT_SUCCESS)
        main.idle()
    }

    private fun ready(
        address: String,
        mesh: ByteArray = MESH_A,
    ): BluetoothGatt =
        dial(address, mesh).also {
            discovered(it)
            subscribed(it)
        }

    private fun openServer(): BluetoothGattServer {
        val server = mock(BluetoothGattServer::class.java)
        `when`(server.getService(MeshGattConstants.SERVICE_UUID)).thenReturn(service())
        `when`(server.notifyCharacteristicChanged(any(), any(), anyBoolean(), any()))
            .thenReturn(BluetoothStatusCodes.SUCCESS)
        link.gattServer = server
        return server
    }

    private fun connectToUs(address: String) {
        link.serverCallback.onConnectionStateChange(device(address), 0, BluetoothProfile.STATE_CONNECTED)
        main.idle()
    }

    private fun writeToUs(
        address: String,
        frame: ByteArray,
    ) {
        val from = device(address)
        for (chunk in AttFrameSplitter.split(frame, 20)) {
            link.serverCallback.onCharacteristicWriteRequest(from, 0, characteristic(), false, false, 0, chunk)
        }
        main.idle()
    }

    private fun frame(
        sender: ByteArray,
        recipient: ByteArray? = null,
        payload: ByteArray = ByteArray(4),
    ): ByteArray =
        MeshWireCodec.encode(
            MeshWirePacket(MeshWireCodec.NH_NOISE_ENC, 7, 0, 0L, sender, recipient, payload),
        )!!

    @Test
    fun aLinkIsReadyOnlyAfterTheSubscription() {
        val gatt = dial(ONE)
        discovered(gatt)
        assertFalse(link.readyClients.contains(ONE))
        subscribed(gatt)
        assertTrue(link.readyClients.contains(ONE))
    }

    @Test
    fun aPhoneWithoutTheMeshServiceGivesItsSlotBackAndIsNotDialledAtOnce() {
        discovered(dial(ONE, withService = false))
        assertNull(link.clientGatts[ONE])
        assertFalse(link.peers.contains(ONE))
        assertFalse(link.dialBackoff.allows(ONE))
    }

    @Test
    fun failedDiscoveryEndsTheLink() {
        discovered(dial(ONE), status = 129)
        assertNull(link.clientGatts[ONE])
    }

    @Test
    fun aLinkThatNeverGetsReadyIsGivenUp() {
        val gatt = dial(ONE)
        main.idleFor(Duration.ofMillis(LINK_SETUP_TIMEOUT_MS - 1))
        assertTrue(link.clientGatts[ONE] === gatt)
        main.idleFor(Duration.ofMillis(1))
        assertNull(link.clientGatts[ONE])
    }

    @Test
    fun aReadyLinkOutlivesTheSetupLimit() {
        val gatt = ready(ONE)
        main.idleFor(Duration.ofMillis(LINK_SETUP_TIMEOUT_MS * 2))
        assertTrue(link.clientGatts[ONE] === gatt)
    }

    @Test
    fun aRefusedSubscriptionIsTriedAgain() {
        val gatt = dial(ONE)
        `when`(gatt.writeDescriptor(any(), any()))
            .thenReturn(BluetoothStatusCodes.ERROR_GATT_WRITE_REQUEST_BUSY, BluetoothStatusCodes.SUCCESS)
        discovered(gatt)
        main.idleFor(Duration.ofMillis(100))
        verify(gatt, times(2)).writeDescriptor(any(), any())
    }

    @Test
    fun aLateCallbackOfAnOldConnectionLeavesTheNewOneAlone() {
        val old = dial(ONE)
        link.dropPeerLocked(ONE)
        val new = ready(ONE)
        link.clientCallback.onConnectionStateChange(old, 0, BluetoothProfile.STATE_DISCONNECTED)
        main.idle()
        assertTrue(link.clientGatts[ONE] === new)
        assertTrue(link.readyClients.contains(ONE))
    }

    @Test
    fun aPeerThatRestartsItsServerIsDiscoveredAgain() {
        val gatt = ready(ONE)
        link.clientCallback.onServiceChanged(gatt)
        main.idle()
        assertFalse(link.readyClients.contains(ONE))
        verify(gatt).discoverServices()
        discovered(gatt)
        subscribed(gatt)
        assertTrue(link.readyClients.contains(ONE))
    }

    @Test
    fun linksInBothDirectionsAreKeptAndTheSecondTakesOver() {
        openServer()
        ready(ONE)
        connectToUs(TWO)
        writeToUs(TWO, frame(MESH_A))
        assertTrue(link.clientGatts.containsKey(ONE))
        assertTrue(link.serverDevices.containsKey(TWO))
        assertEquals(ONE, link.meshToAtt[meshHex(MESH_A)])

        link.dropPeerLocked(ONE)
        assertEquals(TWO, link.meshToAtt[meshHex(MESH_A)])
    }

    @Test
    fun aNewAddressInTheSameDirectionReplacesAQuietOldOneAndDisconnectsIt() {
        val server = openServer()
        connectToUs(ONE)
        writeToUs(ONE, frame(MESH_A))
        main.idleFor(Duration.ofMillis(MeshSessionWatch.HANDSHAKE_TIMEOUT_MS))
        connectToUs(TWO)
        writeToUs(TWO, frame(MESH_A))
        assertFalse(link.serverDevices.containsKey(ONE))
        verify(server).cancelConnection(device(ONE))
        assertEquals(TWO, link.meshToAtt[meshHex(MESH_A)])
    }

    @Test
    fun aFrameInTheNameOfALinkedPhoneDoesNotEndItsLink() {
        val server = openServer()
        connectToUs(ONE)
        writeToUs(ONE, frame(MESH_A))
        connectToUs(TWO)
        writeToUs(TWO, frame(MESH_A))
        assertTrue(link.serverDevices.containsKey(ONE))
        verify(server, never()).cancelConnection(device(ONE))
        assertEquals(ONE, link.meshToAtt[meshHex(MESH_A)])
    }

    @Test
    fun aSubscriptionCountsOnlyForOurDescriptorAndAConnectedPhone() {
        openServer()
        connectToUs(ONE)
        val bogusDesc =
            BluetoothGattDescriptor(MeshGattConstants.SERVICE_UUID, BluetoothGattDescriptor.PERMISSION_WRITE)
        link.serverCallback.onDescriptorWriteRequest(
            device(ONE),
            1,
            bogusDesc,
            false,
            false,
            0,
            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE,
        )
        link.serverCallback.onDescriptorWriteRequest(
            device(TWO),
            2,
            BluetoothGattDescriptor(MeshGattConstants.CCCD_UUID, BluetoothGattDescriptor.PERMISSION_WRITE),
            false,
            false,
            0,
            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE,
        )
        main.idle()
        assertFalse(link.serverSubscribers.contains(ONE))
        assertFalse(link.serverSubscribers.contains(TWO))
    }

    @Test
    fun aFailedDialLeavesTheLinkInTheOtherDirection() {
        val server = openServer()
        connectToUs(ONE)
        val gatt = dial(ONE, MESH_A)
        assertTrue(link.clientGatts.containsKey(ONE))
        assertTrue(link.serverDevices.containsKey(ONE))
        link.clientFailedLocked(ONE)
        assertNull(link.clientGatts[ONE])
        assertTrue(link.serverDevices.containsKey(ONE))
        verify(server, never()).cancelConnection(device(ONE))
        verify(gatt).close()
    }

    @Test
    fun aNotificationThatIsNeverReportedAsSentEndsTheLink() {
        val server = openServer()
        connectToUs(ONE)
        writeToUs(ONE, frame(MESH_A))
        // Single-chunk frame leaves `ONE` in `notifying` if onNotificationSent never arrives.
        link.send(frame(MESH_B, recipient = MESH_A, payload = ByteArray(2)))
        main.idle()
        assertTrue(link.notifying.contains(ONE))
        // Second frame hits BUSY until giveUp fires and must drop the wedged link.
        link.send(frame(MESH_B, recipient = MESH_A, payload = ByteArray(2)))
        main.idleFor(Duration.ofSeconds(10))
        assertFalse(link.serverDevices.containsKey(ONE))
        verify(server).cancelConnection(device(ONE))
    }

    @Test
    fun notificationsWaitForTheOneBefore() {
        val server = openServer()
        connectToUs(ONE)
        writeToUs(ONE, frame(MESH_A))
        link.send(frame(MESH_B, recipient = MESH_A, payload = ByteArray(40)))
        main.idle()
        // 74 bytes and the 4 byte length prefix make four chunks at the smallest MTU.
        verify(server, times(1)).notifyCharacteristicChanged(any(), any(), anyBoolean(), any())
        repeat(4) {
            link.serverCallback.onNotificationSent(device(ONE), BluetoothGatt.GATT_SUCCESS)
            main.idle()
        }
        verify(server, times(4)).notifyCharacteristicChanged(any(), any(), anyBoolean(), any())
    }

    @Test
    fun everyLinkUsesItsOwnMtu() {
        val big = ready(ONE, MESH_A)
        val small = ready(TWO, MESH_B)
        for (gatt in listOf(big, small)) {
            `when`(gatt.writeCharacteristic(any(), any(), anyInt())).thenReturn(BluetoothStatusCodes.SUCCESS)
        }
        link.clientCallback.onMtuChanged(small, 23, BluetoothGatt.GATT_SUCCESS)
        link.clientCallback.onMtuChanged(big, 517, BluetoothGatt.GATT_SUCCESS)
        link.send(frame(MESH_A, recipient = MESH_B, payload = ByteArray(40)))
        main.idle()
        // One 78 byte chunk for the big MTU would arrive cut off on the small one.
        verify(small, times(4)).writeCharacteristic(any(), any(), anyInt())
        verify(big, never()).writeCharacteristic(any(), any(), anyInt())
    }

    @Test
    fun bluetoothOffForgetsEveryLink() {
        openServer()
        ready(ONE)
        connectToUs(TWO)
        link.tearDownRadio()
        assertFalse(link.hasLinks)
        assertTrue(link.attToMesh.isEmpty())
        assertEquals(0, link.peerCount)
    }

    private companion object {
        const val ONE = "00:11:22:33:44:01"
        const val TWO = "00:11:22:33:44:02"
        val MESH_A = ByteArray(MeshWireCodec.SENDER_LEN) { 1 }
        val MESH_B = ByteArray(MeshWireCodec.SENDER_LEN) { 2 }
    }
}

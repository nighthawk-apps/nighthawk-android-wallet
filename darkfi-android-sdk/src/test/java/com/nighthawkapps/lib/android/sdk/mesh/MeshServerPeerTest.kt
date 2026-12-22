package com.nighthawkapps.lib.android.sdk.mesh

import android.app.Application
import android.bluetooth.BluetoothManager
import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBluetoothGatt

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class MeshServerPeerTest {
    private val app: Application
        get() = RuntimeEnvironment.getApplication() as Application

    private val link = NighthawkBleLink(app) { }

    /** Otherwise dead slots fill the table, and a full table refuses distant peers. */
    @Test
    fun aPeerThatLeavesOurServerFreesItsSlot() {
        link.peers.admit(PEER, 0L)

        link.serverPeerGoneLocked(PEER)

        assertFalse(link.peers.contains(PEER))
    }

    @Test
    fun aPeerWeAreStillConnectedToKeepsItsSlot() {
        val bluetooth = app.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val device = bluetooth.adapter.getRemoteDevice(PEER)
        link.peers.admit(PEER, 0L)
        link.clientGatts[PEER] = ShadowBluetoothGatt.newInstance(device)

        link.serverPeerGoneLocked(PEER)

        assertTrue(link.peers.contains(PEER))
    }

    private companion object {
        const val PEER = "00:11:22:33:44:55"
    }
}

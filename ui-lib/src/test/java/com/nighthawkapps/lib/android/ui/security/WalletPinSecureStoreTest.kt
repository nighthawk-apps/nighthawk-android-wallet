package com.nighthawkapps.lib.android.ui.security

import androidx.datastore.core.DataStoreFactory
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.AeadConfig
import com.nighthawkapps.lib.android.ui.security.WalletPinSecureStore.PinVerifyResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class WalletPinSecureStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app get() = RuntimeEnvironment.getApplication()
    private val file get() = File(folder.root, "pin.preferences_pb")

    @After
    fun tearDown() = WalletPinSecureStore.setDataStoreForTesting(null)

    @Test
    fun aPinIsAskedForAndChecked() {
        useStore()
        assertFalse(WalletPinSecureStore.isConfigured(app))
        WalletPinSecureStore.setPin(app, "123456")
        assertTrue(WalletPinSecureStore.isConfigured(app))
        assertEquals(PinVerifyResult.WrongPin, WalletPinSecureStore.verify(app, "654321"))
        assertEquals(PinVerifyResult.Success, WalletPinSecureStore.verify(app, "123456"))
    }

    /** It used to count as "no PIN", which opened the wallet to whoever holds the phone. */
    @Test
    fun aPinFileThatCannotBeReadKeepsTheWalletLocked() {
        val damaged = byteArrayOf(1, 2, 3, 4)
        file.writeBytes(damaged)
        useStore()
        assertTrue(WalletPinSecureStore.isConfigured(app))
        assertTrue(runBlocking { WalletPinSecureStore.isConfiguredFlow(app).first() })
        assertEquals(PinVerifyResult.WrongPin, WalletPinSecureStore.verify(app, "123456"))
        assertEquals(0L, WalletPinSecureStore.lockoutRemainingSeconds(app))
        assertArrayEquals(damaged, file.readBytes())
    }

    private fun useStore() {
        AeadConfig.register()
        val aead = KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM")).getPrimitive(Aead::class.java)
        WalletPinSecureStore.setDataStoreForTesting(
            DataStoreFactory.create(serializer = SecureDataStoreSerializer(aead), produceFile = { file }),
        )
    }
}

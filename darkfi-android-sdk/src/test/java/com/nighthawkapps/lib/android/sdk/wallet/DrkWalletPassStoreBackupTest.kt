package com.nighthawkapps.lib.android.sdk.wallet

import android.app.Application
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

/** The store [DrkWalletPassStore] builds itself, on real files: the only wallet key is never reset without a copy. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DrkWalletPassStoreBackupTest {
    private val context: Application
        get() = RuntimeEnvironment.getApplication() as Application

    private val damaged = byteArrayOf(1, 2, 3, 4)
    private val store get() = File(context.filesDir, "datastore/darkfi_wallet_secure.preferences_pb")
    private val copy get() = File(store.path + ".unreadable")

    @Before
    fun setUp() {
        forgetStore()
        store.parentFile?.mkdirs()
        store.writeBytes(damaged)
    }

    @After
    fun tearDown() = forgetStore()

    @Test
    fun theKeyIsNotResetWhenItsCopyFails() {
        assertTrue(File(copy, "occupied").mkdirs())

        repeat(2) {
            val result = runCatching { DrkWalletPassStore.getOrCreate(context) }
            assertArrayEquals("The key file was replaced", damaged, store.readBytes())
            assertTrue("The failure was hidden: $result", result.exceptionOrNull() is IOException)
        }
        assertEquals(setOf(store.name, copy.name), store.parentFile?.list()?.toSet())

        assertTrue(copy.deleteRecursively())
        val pass = DrkWalletPassStore.getOrCreate(context)
        assertTrue(pass.isNotEmpty())
        assertEquals(pass, DrkWalletPassStore.getOrCreate(context))
        assertArrayEquals(damaged, copy.readBytes())
    }

    @Test
    fun anOlderCopyDoesNotStandInForTheCurrentKey() {
        copy.writeText("an older key")

        assertTrue(DrkWalletPassStore.getOrCreate(context).isNotEmpty())

        assertEquals("an older key", copy.readText())
        assertArrayEquals(damaged, File(copy.path + ".2").readBytes())
    }

    @Test
    fun aCopyOfTheCurrentKeyIsNotRepeated() {
        copy.writeBytes(damaged)

        assertTrue(DrkWalletPassStore.getOrCreate(context).isNotEmpty())

        assertArrayEquals(damaged, copy.readBytes())
        assertFalse(File(copy.path + ".2").exists())
    }

    @Test
    fun anInterruptedCopyIsMadeAgainInFull() {
        val partial = File(copy.path + ".tmp").apply { writeBytes(damaged.copyOf(2)) }

        assertTrue(DrkWalletPassStore.getOrCreate(context).isNotEmpty())

        assertArrayEquals(damaged, copy.readBytes())
        assertFalse(partial.exists())
    }

    /** The key was copied and the store reset, but a new key never opens the old wallet. */
    @Test
    fun anExistingWalletStillGetsNoNewKey() {
        DrkWalletPaths.ensureDirectories(context)
        DrkWalletPaths.walletDb(context).writeText("encrypted with the old pass")

        assertThrows(IllegalStateException::class.java) { DrkWalletPassStore.getOrCreate(context) }

        assertArrayEquals(damaged, copy.readBytes())
    }

    private fun forgetStore() {
        val field = DrkWalletPassStore::class.java.getDeclaredField("dataStoreInstance")
        field.isAccessible = true
        field.set(null, null)
    }
}

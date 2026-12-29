package com.nighthawkapps.lib.android.sdk.wallet

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.AeadConfig
import com.nighthawkapps.lib.android.sdk.uniffi.DarkfiMobileFfiApi
import com.nighthawkapps.lib.android.sdk.util.SecureDataStoreSerializer
import com.nighthawkapps.lib.android.sdk.util.startOverKeeping
import com.nighthawkapps.lib.uniffi.blackhawk.DarkfiWalletHandle
import com.nighthawkapps.lib.uniffi.blackhawk.NoHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

/**
 * The files and the encrypted stores are real. Most tests bring their own key, so that they can close
 * the store and open it again. [aDamagedKeyFileIsRecoveredThroughTheProductionStore] does not.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DrkWalletRecoveryTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val root get() = DrkWalletPaths.root(context)
    private val db get() = DrkWalletPaths.walletDb(context)
    private val archives get() = File(root, "archive")
    private val passFile get() = File(context.filesDir, "datastore/darkfi_wallet_secure.preferences_pb")
    private val unreadable get() = File(passFile.path + ".unreadable")
    private val scanPosition get() = File(DrkWalletPaths.cacheDir(context), "scanned_blocks")

    private val dbBytes = ByteArray(300_000) { (it * 31).toByte() }
    private val walBytes = ByteArray(5_000) { (it * 7).toByte() }
    private val damagedPass = byteArrayOf(1, 2, 3, 4)
    private val aead: Aead by lazy {
        AeadConfig.register()
        KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM")).getPrimitive(Aead::class.java)
    }
    private var storeJob: Job? = null

    @Before
    fun setUp() {
        DrkWalletPaths.ensureDirectories(context)
        openStore()
    }

    @After
    fun tearDown() {
        db.setReadable(true)
        setLiveHandle(null)
        closeStore()
    }

    @Test
    fun withoutConfirmationNothingChanges() {
        loseThePass()
        val before = snapshot()

        assertThrows(IllegalArgumentException::class.java) {
            DrkWalletRecovery.archiveAndReset(context, confirmedByUser = false)
        }

        assertUnchanged(before)
        assertStillLocked()
    }

    @Test
    fun openingAndAskingNeverStartTheRecovery() {
        loseThePass()
        val before = snapshot()

        assertTrue(DrkWalletRecovery.isNeeded(context))
        assertStillLocked()

        assertUnchanged(before)
    }

    @Test
    fun confirmedRecoveryArchivesEveryFileAndAllowsANewPass() {
        loseThePass()
        File(root, "wallet.db-shm").writeText("shm")

        val archive = DrkWalletRecovery.archiveAndReset(context, confirmedByUser = true)

        assertTrue(archive.canonicalPath.startsWith(context.filesDir.canonicalPath + File.separator))
        assertEquals(
            setOf("wallet.db", "wallet.db-wal", "wallet.db-shm", unreadable.name),
            archive.list().orEmpty().toSet(),
        )
        assertArrayEquals(dbBytes, File(archive, "wallet.db").readBytes())
        assertArrayEquals(walBytes, File(archive, "wallet.db-wal").readBytes())
        assertArrayEquals(damagedPass, File(archive, unreadable.name).readBytes())

        assertEquals(setOf("archive", "cache"), root.list().orEmpty().toSet())
        assertFalse(unreadable.exists())
        assertFalse("a new database must scan again", scanPosition.exists())
        assertFalse(DrkWalletRecovery.isNeeded(context))

        val pass = DrkWalletPassStore.getOrCreate(context)
        closeStore()
        openStore()
        assertEquals(pass, DrkWalletPassStore.getOrCreate(context))
    }

    @Test
    fun anEmptyStoreWithoutAnUnreadableCopyCanBeRecovered() {
        db.writeBytes(dbBytes)

        val archive = DrkWalletRecovery.archiveAndReset(context, confirmedByUser = true)

        assertEquals(listOf("wallet.db"), archive.list().orEmpty().toList())
        assertArrayEquals(dbBytes, File(archive, "wallet.db").readBytes())
        assertTrue(DrkWalletPassStore.getOrCreate(context).isNotEmpty())
    }

    @Test
    fun aReadablePassIsNeverDiscarded() {
        val pass = DrkWalletPassStore.getOrCreate(context)
        db.writeBytes(dbBytes)
        val before = snapshot()

        assertFalse(DrkWalletRecovery.isNeeded(context))
        assertThrows(IllegalStateException::class.java) {
            DrkWalletRecovery.archiveAndReset(context, confirmedByUser = true)
        }

        assertUnchanged(before)
        assertEquals(pass, DrkWalletPassStore.getOrCreate(context))
    }

    @Test
    fun anOpenWalletIsNotTouched() {
        loseThePass()
        val before = snapshot()
        val handle = DarkfiWalletHandle(NoHandle)
        setLiveHandle(handle)

        assertThrows(IllegalStateException::class.java) {
            DrkWalletRecovery.archiveAndReset(context, confirmedByUser = true)
        }
        assertUnchanged(before)

        DarkfiMobileFfiApi.releaseWallet(handle)
        DrkWalletRecovery.archiveAndReset(context, confirmedByUser = true)
        assertFalse(db.exists())
    }

    @Test
    fun withoutAPlaceForTheArchiveNothingIsRemoved() {
        loseThePass()
        archives.writeText("not a folder")
        val before = snapshot()

        assertThrows(IOException::class.java) {
            DrkWalletRecovery.archiveAndReset(context, confirmedByUser = true)
        }

        assertUnchanged(before)
        assertStillLocked()
    }

    /** The other files are copied by then, so the archive is half done when the copy fails. */
    @Test
    fun aCopyThatFailsHalfwayRemovesNothing() {
        loseThePass()
        val before = snapshot()
        db.setReadable(false)
        assumeFalse("file permissions do not apply to this user", db.canRead())

        assertThrows(IOException::class.java) {
            DrkWalletRecovery.archiveAndReset(context, confirmedByUser = true)
        }

        db.setReadable(true)
        assertUnchanged(before)
        assertStillLocked()
        assertEquals("no half archive is left", emptyList<String>(), archives.list().orEmpty().toList())
    }

    /** Nothing here replaces the store: [DrkWalletPassStore] builds it, with its own key and handler. */
    @Test
    fun aDamagedKeyFileIsRecoveredThroughTheProductionStore() {
        closeStore()
        passFile.parentFile?.mkdirs()
        passFile.writeBytes(damagedPass)
        db.writeBytes(dbBytes)
        assertStillLocked()
        val keysets = context.getSharedPreferences("secure_datastore_keyset", Context.MODE_PRIVATE)
        val keyset = keysets.getString("darkfi_wallet", null)
        assertNotNull(keyset)

        val archive = DrkWalletRecovery.archiveAndReset(context, confirmedByUser = true)

        assertArrayEquals(dbBytes, File(archive, "wallet.db").readBytes())
        assertArrayEquals(damagedPass, File(archive, unreadable.name).readBytes())
        val pass = DrkWalletPassStore.getOrCreate(context)
        assertTrue(pass.isNotEmpty())
        assertEquals(pass, DrkWalletPassStore.getOrCreate(context))
        assertEquals(keyset, keysets.getString("darkfi_wallet", null))
    }

    @Test
    fun aSecondLossGetsItsOwnArchive() {
        loseThePass()
        val first = DrkWalletRecovery.archiveAndReset(context, confirmedByUser = true)
        val firstFiles = first.listFiles().orEmpty().associate { it.name to it.readBytes().toList() }

        loseThePass()
        db.writeText("the second database")
        val second = DrkWalletRecovery.archiveAndReset(context, confirmedByUser = true)

        assertNotEquals(first, second)
        assertEquals("the second database", File(second, "wallet.db").readText())
        assertArrayEquals(damagedPass, File(second, unreadable.name).readBytes())
        assertEquals(firstFiles, first.listFiles().orEmpty().associate { it.name to it.readBytes().toList() })
        assertEquals(setOf(first, second), archives.listFiles().orEmpty().toSet())
    }

    /** The database goes last, so an app that dies before that has the archive and only the database. */
    @Test
    fun anInterruptedResetCanBeRepeated() {
        loseThePass()
        val first = DrkWalletRecovery.archiveAndReset(context, confirmedByUser = true)
        val firstFiles = first.listFiles().orEmpty().associate { it.name to it.readBytes().toList() }
        db.writeBytes(dbBytes)
        assertFalse(unreadable.exists())
        File(archives, "partial").mkdirs()
        File(archives, "partial/wallet.db").writeText("the seco")
        assertStillLocked()

        val second = DrkWalletRecovery.archiveAndReset(context, confirmedByUser = true)

        assertArrayEquals(dbBytes, File(second, "wallet.db").readBytes())
        assertEquals(firstFiles, first.listFiles().orEmpty().associate { it.name to it.readBytes().toList() })
        assertEquals(setOf(first, second), archives.listFiles().orEmpty().toSet())
        assertTrue(DrkWalletPassStore.getOrCreate(context).isNotEmpty())
    }

    @Test
    fun opensDuringTheResetNeverGetAnotherPass() =
        runBlocking {
            loseThePass()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val recovery = scope.async { DrkWalletRecovery.archiveAndReset(context, confirmedByUser = true) }
            val opens =
                List(8) { scope.async { runCatching { DrkWalletPassStore.getOrCreate(context) } } }.awaitAll()
            val archive = recovery.await()

            // An open is refused before the reset, and gets the one new pass after it.
            val pass = DrkWalletPassStore.getOrCreate(context)
            assertEquals(emptySet<String>(), opens.mapNotNull { it.getOrNull() }.toSet() - pass)
            assertTrue(opens.mapNotNull { it.exceptionOrNull() }.all { it is IllegalStateException })
            assertArrayEquals(dbBytes, File(archive, "wallet.db").readBytes())
        }

    /** A wallet whose encrypted pass store was damaged, as the next app start finds it. */
    private fun loseThePass() {
        DrkWalletPassStore.getOrCreate(context)
        closeStore()
        passFile.writeBytes(damagedPass)
        openStore()
        db.writeBytes(dbBytes)
        File(root, "wallet.db-wal").writeBytes(walBytes)
        scanPosition.writeText("100000")
        assertStillLocked()
        assertArrayEquals(damagedPass, unreadable.readBytes())
    }

    private fun assertStillLocked() {
        val error = assertThrows(IllegalStateException::class.java) { DrkWalletPassStore.getOrCreate(context) }
        assertEquals("The key of the wallet database cannot be read", error.message)
    }

    private fun snapshot(): Map<String, List<Byte>> =
        context.filesDir
            .walkTopDown()
            .filter { it.isFile }
            .associate { it.path to it.readBytes().toList() }

    private fun assertUnchanged(before: Map<String, List<Byte>>) {
        val after = snapshot()
        assertEquals(before.keys, after.keys)
        assertEquals(emptyList<String>(), before.keys.filter { before[it] != after[it] })
    }

    private fun openStore() {
        val job = SupervisorJob()
        storeJob = job
        val file = passFile
        setStore(
            DataStoreFactory.create(
                serializer = SecureDataStoreSerializer(aead),
                corruptionHandler = startOverKeeping(file),
                scope = CoroutineScope(Dispatchers.IO + job),
                produceFile = { file },
            ),
        )
    }

    private fun closeStore() {
        runBlocking { storeJob?.cancelAndJoin() }
        setStore(null)
    }

    private fun setStore(store: DataStore<Preferences>?) {
        setField(DrkWalletPassStore::class.java, "dataStoreInstance", store)
    }

    private fun setLiveHandle(handle: DarkfiWalletHandle?) {
        setField(DarkfiMobileFfiApi::class.java, "liveHandle", handle)
    }

    private fun setField(
        owner: Class<*>,
        name: String,
        value: Any?,
    ) {
        owner.getDeclaredField(name).apply { isAccessible = true }.set(null, value)
    }
}

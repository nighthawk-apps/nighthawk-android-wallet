package com.nighthawkapps.lib.android.ui.screen.home.viewmodel

import android.os.Looper
import androidx.lifecycle.ViewModelStore
import com.nighthawkapps.lib.android.global.AppWalletCoordinator
import com.nighthawkapps.lib.android.preference.SecurePreferencesSerializer
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiEndpoint
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiNetwork
import com.nighthawkapps.lib.android.sdk.wallet.DrkWalletPaths
import com.nighthawkapps.lib.android.sdk.wallet.DrkWalletRecovery
import com.nighthawkapps.lib.android.sdk.wallet.PersistableDarkfiWallet
import com.nighthawkapps.lib.android.ui.preference.EncryptedPreferenceKeys
import com.nighthawkapps.lib.android.ui.preference.EncryptedPreferenceSingleton
import com.nighthawkapps.lib.android.ui.preference.StandardPreferenceSingleton
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.WalletRecovery.State
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.io.File

/**
 * With birthday 0 and an empty database the engine starts at the chain tip and misses every earlier
 * payment. Everything is real here: the view model, the recovery, its files and the encrypted stores.
 * The stored wallet is decrypted from its file, so that no copy in memory can pass for it.
 */
@RunWith(RobolectricTestRunner::class)
class WalletRecoveryBirthdayTest {
    private val application = RuntimeEnvironment.getApplication()
    private val dataStores = File(application.filesDir, "datastore")
    private val db = DrkWalletPaths.walletDb(application)
    private val archives = File(DrkWalletPaths.root(application), "archive")
    private val dbBytes = ByteArray(50_000) { (it * 31).toByte() }
    private val models = ViewModelStore()

    @Before
    fun setUp() {
        forgetSingletons()
        DrkWalletPaths.ensureDirectories(application)
        // A database without a password: the state that the recovery is for.
        db.writeBytes(dbBytes)
    }

    @After
    fun tearDown() {
        dataStores.setWritable(true)
        models.clear()
        shadowOf(Looper.getMainLooper()).idle()
        (field(AppWalletCoordinator.get(application), "scope") as CoroutineScope).cancel()
        forgetSingletons()
    }

    @Test
    fun aBirthdayOfZeroIsClearedAndTheRestIsKept() {
        val model = modelFor(wallet(birthday = 0))

        recover(model)

        assertFalse(db.exists())
        assertArrayEquals(dbBytes, File(archives, "1/wallet.db").readBytes())
        assertEquals(wallet(birthday = null), storedWallet())
        assertEquals("kept", storedValue(EncryptedPreferenceKeys.ADDRESS_BOOK_JSON.key.key))
    }

    @Test
    fun aPositiveBirthdayStays() {
        val model = modelFor(wallet(birthday = 15_000))

        recover(model)

        assertFalse(db.exists())
        assertEquals(wallet(birthday = 15_000), storedWallet())
    }

    @Test
    fun aMissingBirthdayStaysMissing() {
        val model = modelFor(wallet(birthday = null))

        recover(model)

        assertFalse(db.exists())
        assertEquals(wallet(birthday = null), storedWallet())
    }

    @Test
    fun withoutConfirmationTheBirthdayStays() {
        modelFor(wallet(birthday = 0))

        assertThrows(IllegalArgumentException::class.java) {
            DrkWalletRecovery.archiveAndReset(application, confirmedByUser = false)
        }

        assertArrayEquals(dbBytes, db.readBytes())
        assertFalse(archives.exists())
        assertEquals(wallet(birthday = 0), storedWallet())
    }

    @Test
    fun aFailedArchiveLeavesTheBirthday() {
        val model = modelFor(wallet(birthday = 0))
        archives.writeText("not a folder")

        recover(model, State.Failed)

        assertArrayEquals(dbBytes, db.readBytes())
        assertEquals(wallet(birthday = 0), storedWallet())
    }

    @Test
    fun nothingIsRemovedWhenTheBirthdayCannotBeStored() {
        val model = modelFor(wallet(birthday = 0))
        assertTrue(DrkWalletRecovery.isNeeded(application))
        dataStores.setWritable(false)
        assumeFalse("file permissions do not apply to this user", dataStores.canWrite())

        recover(model, State.Failed)

        assertArrayEquals(dbBytes, db.readBytes())
        assertArrayEquals(dbBytes, File(archives, "1/wallet.db").readBytes())
        assertEquals(wallet(birthday = 0), storedWallet())

        dataStores.setWritable(true)
        recover(model)

        assertFalse(db.exists())
        assertArrayEquals(dbBytes, File(archives, "2/wallet.db").readBytes())
        assertEquals(wallet(birthday = null), storedWallet())
    }

    /** The main looper stands still during the recovery, so the copy in memory still has birthday 0. */
    @Test
    fun aServerChangeAfterTheRecoveryDoesNotBringTheBirthdayBack() {
        val model = modelFor(wallet(birthday = 0))
        val inMemory = AppWalletCoordinator.get(application).persistableWallet
        await("the wallet in memory") {
            shadowOf(Looper.getMainLooper()).idle()
            inMemory.value != null
        }
        recover(model)
        assertEquals(wallet(birthday = 0), inMemory.value)
        val endpoint = DarkfiEndpoint("127.0.0.1", 9067, false)

        model.updateDarkfiEndpoint(endpoint)

        await("the new server") { storedWallet().endpoint == endpoint }
        assertEquals(wallet(birthday = null).copy(endpoint = endpoint), storedWallet())
    }

    private fun wallet(birthday: Long?) =
        PersistableDarkfiWallet(
            seedPhrase = List(22) { "word$it" },
            network = DarkfiNetwork.Testnet,
            endpoint = DarkfiEndpoint("example.org", 12_345, true),
            birthdayHeight = birthday,
        )

    private fun modelFor(wallet: PersistableDarkfiWallet): WalletViewModel {
        runBlocking {
            val preferences = EncryptedPreferenceSingleton.getInstance(application)
            EncryptedPreferenceKeys.PERSISTABLE_DARKFI_WALLET.putValue(preferences, wallet)
            EncryptedPreferenceKeys.ADDRESS_BOOK_JSON.putValue(preferences, "kept")
        }
        assertEquals(wallet, storedWallet())
        return WalletViewModel(application).also { models.put("model", it) }
    }

    /** Does what the second confirmation of the dialog does, and waits for the end. */
    private fun recover(
        model: WalletViewModel,
        expected: State = State.Offered,
    ) {
        val attempt = field(model.walletRecovery, "attempt") as StateFlow<*>
        model.walletRecovery.start()
        await("the end of the recovery") { attempt.value != State.Running }
        assertEquals(expected, attempt.value)
    }

    private fun storedWallet(): PersistableDarkfiWallet =
        PersistableDarkfiWallet.fromJsonObject(
            JSONObject(storedValue(EncryptedPreferenceKeys.PERSISTABLE_DARKFI_WALLET.key.key)),
        )

    private fun storedValue(key: String): String {
        val name = "com.nighthawkapps.lib.android.encrypted"
        val aead = SecurePreferencesSerializer.createAead(application, name)
        val preferences =
            runBlocking {
                File(dataStores, "$name.preferences_pb").inputStream().use {
                    SecurePreferencesSerializer(aead).readFrom(it)
                }
            }
        return preferences
            .asMap()
            .entries
            .single { it.key.name == key }
            .value
            .toString()
    }

    private fun await(
        what: String,
        isDone: () -> Boolean,
    ) {
        repeat(500) {
            if (isDone()) return
            Thread.sleep(20)
        }
        throw AssertionError("Waited too long for $what")
    }

    /** The singletons outlive a test, but the files of the application do not. */
    private fun forgetSingletons() {
        listOf(
            EncryptedPreferenceSingleton to "lazy",
            StandardPreferenceSingleton to "lazy",
            AppWalletCoordinator to "lazyCoordinator",
        ).forEach { (owner, name) ->
            val lazy = checkNotNull(field(owner, name))
            lazy.javaClass
                .getDeclaredField("singletonInstance")
                .apply { isAccessible = true }
                .set(lazy, null)
        }
        Class
            .forName("com.nighthawkapps.lib.android.sdk.wallet.DrkWalletPassStore")
            .getDeclaredField("dataStoreInstance")
            .apply { isAccessible = true }
            .set(null, null)
    }

    private fun field(
        owner: Any,
        name: String,
    ): Any? =
        owner.javaClass
            .getDeclaredField(name)
            .apply { isAccessible = true }
            .get(owner)
}

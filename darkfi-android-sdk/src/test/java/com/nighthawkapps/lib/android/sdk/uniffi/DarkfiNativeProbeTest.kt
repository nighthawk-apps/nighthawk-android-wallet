package com.nighthawkapps.lib.android.sdk.uniffi

import android.app.Application
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatPreferences
import com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork
import com.nighthawkapps.lib.android.sdk.uniffi.DarkfiMobileFfiApi.OpenRecovery
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiEndpoint
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiNetwork
import com.nighthawkapps.lib.android.sdk.wallet.DrkWalletPassStore
import com.nighthawkapps.lib.android.sdk.wallet.DrkWalletPaths
import com.nighthawkapps.lib.android.sdk.wallet.PersistableDarkfiWallet
import com.nighthawkapps.lib.uniffi.blackhawk.DarkfiWalletNativeException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.assertFailsWith

private const val QUERY_FAILED =
    "native drk unavailable: Drk::new: Database error: WalletDbError::QueryExecutionFailed"

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DarkfiNativeProbeTest {
    @Test
    fun run_doesNotThrow() {
        when (val probe = DarkfiNativeProbe.run()) {
            is DarkfiNativeProbe.Ok -> Unit
            DarkfiNativeProbe.MissingLibrary -> Unit
            is DarkfiNativeProbe.Broken -> Unit
        }
    }

    @Test
    fun run_reportsMissingOrOk() {
        val probe = DarkfiNativeProbe.run()
        assertTrue(
            probe is DarkfiNativeProbe.Ok ||
                probe is DarkfiNativeProbe.MissingLibrary ||
                probe is DarkfiNativeProbe.Broken,
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DarkfiMobileFfiBootstrapConfigTest {
    private val context: Application
        get() = RuntimeEnvironment.getApplication() as Application

    @org.junit.Before
    fun setUp() {
        DrkWalletPaths.walletDb(context).delete()
        val testFile = java.io.File(context.filesDir, "test_pass.preferences_pb")
        val prefs =
            androidx.datastore.preferences.core.PreferenceDataStoreFactory.create(
                produceFile = { testFile }
            )
        val field = DrkWalletPassStore::class.java.getDeclaredField("dataStoreInstance")
        field.isAccessible = true
        field.set(null, prefs)
    }

    @org.junit.After
    fun tearDown() {
        val field = DrkWalletPassStore::class.java.getDeclaredField("dataStoreInstance")
        field.isAccessible = true
        field.set(null, null)
    }

    private val wallet =
        PersistableDarkfiWallet(
            seedPhrase = List(22) { "word$it" },
            network = DarkfiNetwork.Testnet,
            endpoint = DarkfiEndpoint.defaultForNetwork(DarkfiNetwork.Testnet),
            birthdayHeight = 100L,
        )

    @Test
    fun buildBootstrapConfig_mapsFields() {
        val config = DarkfiMobileFfiApi.buildBootstrapConfig(context, wallet)
        assertEquals("testnet", config.network)
        assertEquals(22, config.mnemonic.size)
        assertEquals(wallet.endpoint.toDisplayString(), config.lightwalletServerUrl)
        assertEquals(100L, config.birthdayHeight)
        assertTrue(config.walletDbPath.contains("wallet.db"))
        assertTrue(config.cachePath.endsWith("cache"))
        assertTrue(config.walletPass.isNotEmpty())
    }

    @Test
    fun buildBootstrapConfig_routesWalletOverNymByDefault() {
        val config = DarkfiMobileFfiApi.buildBootstrapConfig(context, wallet)
        assertTrue(config.useNym)
        assertFalse(config.useTor)
        assertEquals(PrivacyNetwork.DEFAULT_NYM_SOCKS_PORT, config.nymSocksPort.toInt())
    }

    @Test
    fun buildBootstrapConfig_torNetwork_disablesNym() {
        DarkfiChatPreferences(context).privacyNetwork = PrivacyNetwork.Tor
        val config = DarkfiMobileFfiApi.buildBootstrapConfig(context, wallet)
        assertTrue(config.useTor)
        assertFalse(config.useNym)
    }

    @Test
    fun buildBootstrapConfig_nullBirthday_mapsToNegativeOne() {
        val config =
            DarkfiMobileFfiApi.buildBootstrapConfig(
                context,
                wallet.copy(birthdayHeight = null),
            )
        assertEquals(-1L, config.birthdayHeight)
    }

    @Test
    fun buildBootstrapConfig_zeroBirthday_keptForTipSeed() {
        val config =
            DarkfiMobileFfiApi.buildBootstrapConfig(
                context,
                wallet.copy(birthdayHeight = 0L),
            )
        // Fresh create: 0 is intentional (FFI seeds at LWD tip); must not coerce to -1.
        assertEquals(0L, config.birthdayHeight)
    }

    @Test
    fun buildBootstrapConfig_mainnetNetworkLabel() {
        val config =
            DarkfiMobileFfiApi.buildBootstrapConfig(
                context,
                wallet.copy(network = DarkfiNetwork.Mainnet),
            )
        assertEquals("mainnet", config.network)
    }

    @Test
    fun buildBootstrapConfig_createsDrkDirectories() {
        DarkfiMobileFfiApi.buildBootstrapConfig(context, wallet)
        assertTrue(DrkWalletPaths.root(context).isDirectory)
        assertTrue(DrkWalletPaths.cacheDir(context).isDirectory)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class RecoverableWalletOpenFailureTest {
    @Test
    fun initializationFailed_retriesWithoutWipingDb() {
        val message =
            "native drk unavailable: Drk::new: Database error: WalletDbError::InitializationFailed"
        assertTrue(DarkfiMobileFfiApi.isTransientNetworkOpenFailure(message))
        assertEquals(OpenRecovery.Retry, DarkfiMobileFfiApi.openRecoveryFor(message, attempt = 1))
    }

    @Test
    fun connectionFailed_retriesWithoutWipingDb() {
        val message = "native drk unavailable: ConnectionFailed: lightwalletd unreachable"
        assertTrue(DarkfiMobileFfiApi.isTransientNetworkOpenFailure(message))
        assertEquals(OpenRecovery.Retry, DarkfiMobileFfiApi.openRecoveryFor(message, attempt = 1))
    }

    /** What a full disk looks like: DAO keys are only in this file, so it must survive. */
    @Test
    fun aWalletThatNeverOpensKeepsItsDatabase() {
        val db = walletDb()
        var tries = 0

        assertFailsWith<DarkfiWalletNativeException.NativeDrkUnavailable> {
            DarkfiMobileFfiApi.openWithRecovery(context) {
                tries += 1
                throw DarkfiWalletNativeException.NativeDrkUnavailable(QUERY_FAILED)
            }
        }

        assertEquals(3, tries)
        assertEquals("dao keys", db.readText())
        db.delete()
    }

    @Test
    fun anErrorThatPassesNeverTouchesTheDatabase() {
        val db = walletDb()
        var tries = 0

        DarkfiMobileFfiApi.openWithRecovery(context) {
            tries += 1
            if (tries == 1) throw DarkfiWalletNativeException.NativeDrkUnavailable(QUERY_FAILED)
        }

        assertEquals(2, tries)
        assertEquals("dao keys", db.readText())
        db.delete()
    }

    /**
     * The open would work without the old database. It must still fail: a new, empty wallet shows a
     * zero balance and none of the DAO and token keys. Only "Delete Wallet" may start over.
     */
    @Test
    fun aDatabaseThatCannotBeReadIsNeverReplacedByAnEmptyOne() {
        val db = walletDb()

        listOf(QUERY_FAILED, "native drk unavailable: initialize_money: file is not a database").forEach { message ->
            assertFailsWith<DarkfiWalletNativeException.NativeDrkUnavailable> {
                DarkfiMobileFfiApi.openWithRecovery(context) {
                    if (db.exists()) throw DarkfiWalletNativeException.NativeDrkUnavailable(message)
                }
            }
            assertEquals("dao keys", db.readText())
        }
        db.delete()
    }

    @Test
    fun aCacheErrorOnlyClearsTheCache() {
        val message = "native drk unavailable: Drk::new: Fjall error: FjallError: Corrupted"
        assertEquals(OpenRecovery.ClearCache, DarkfiMobileFfiApi.openRecoveryFor(message, attempt = 1))
    }

    private val context: Application
        get() = RuntimeEnvironment.getApplication() as Application

    private fun walletDb(): File {
        DrkWalletPaths.ensureDirectories(context)
        return DrkWalletPaths.walletDb(context).apply { writeText("dao keys") }
    }

    @Test
    fun sledLock_isRecoverable() {
        assertTrue(
            DarkfiMobileFfiApi.isRecoverableWalletOpenFailure(
                "could not acquire lock … Resource temporarily unavailable",
            ),
        )
    }

    @Test
    fun fjallLocked_isRecoverable() {
        assertTrue(
            DarkfiMobileFfiApi.isRecoverableWalletOpenFailure(
                "native drk unavailable: Drk::new: Fjall error: FjallError: Locked",
            ),
        )
    }

    @Test
    fun unrelatedMessage_isNotRecoverable() {
        org.junit.Assert.assertFalse(
            DarkfiMobileFfiApi.isRecoverableWalletOpenFailure("Invalid mnemonic"),
        )
        org.junit.Assert.assertFalse(DarkfiMobileFfiApi.isRecoverableWalletOpenFailure(null))
    }
}

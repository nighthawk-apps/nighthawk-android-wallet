package com.nighthawkapps.lib.android.ui.screen.home.model

import android.app.Application
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiEndpoint
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiNetwork
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSynchronizer
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiWalletAddresses
import com.nighthawkapps.lib.android.sdk.wallet.PersistableDarkfiWallet
import com.nighthawkapps.lib.android.sdk.wallet.StubDarkfiSynchronizer
import com.nighthawkapps.lib.android.ui.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
class ReceiveAddressGenerationTest {
    private val application = RuntimeEnvironment.getApplication() as Application

    private inner class Wallet(
        var full: List<String>?,
    ) : DarkfiSynchronizer by StubDarkfiSynchronizer(
            PersistableDarkfiWallet(
                seedPhrase = List(22) { "abandon" },
                network = DarkfiNetwork.Testnet,
                endpoint = DarkfiEndpoint.defaultForNetwork(DarkfiNetwork.Testnet),
                birthdayHeight = null,
            ),
            RuntimeEnvironment.getApplication(),
        ) {
        var generated = 0

        override fun walletAddresses() = DarkfiWalletAddresses(listOf("drk_primary"))

        override fun addressesForGeneration(): List<String> = full ?: error("listing failed")

        override fun generateNewAddress(): String {
            generated += 1
            return "drk_new"
        }
    }

    private fun request(
        wallet: Wallet,
        failures: MutableList<Throwable>,
    ): HdReceiveAddressResult? =
        runBlocking {
            val attempt =
                wallet.requestReceiveAddress(
                    currentAddress = { listed -> listed.lastOrNull() },
                    onFailure = { failures.add(it) },
                )
            assertEquals(wallet.full == null, attempt.listingFailed)
            attempt.result
        }

    @Test
    fun failedListingBlocksGenerationAndReportsFailure() {
        val wallet = Wallet(full = null)
        val failures = mutableListOf<Throwable>()

        assertNull(request(wallet, failures))
        assertEquals(0, wallet.generated)
        assertEquals(1, failures.size)

        wallet.full = listOf("drk_primary")
        assertEquals("drk_new", request(wallet, failures)?.address)
        assertEquals(1, wallet.generated)
    }

    @Test
    fun fullWindowStillBlocksDerivationWhenDisplayListIsIncomplete() {
        val wallet = Wallet(full = listOf("drk_primary") + (1..5).map { "drk_extra_$it" })
        val failures = mutableListOf<Throwable>()

        val result = request(wallet, failures)

        assertEquals(true, result?.reusedDueToLimit)
        assertEquals(0, wallet.generated)
        assertTrue(failures.isEmpty())
    }

    @Test(expected = CancellationException::class)
    fun cancellationIsNotReportedAsFailure() {
        val wallet = Wallet(full = emptyList())
        val cancelled =
            object : DarkfiSynchronizer by wallet {
                override fun addressesForGeneration(): List<String> = throw CancellationException("cancelled")
            }
        cancelled.loadAddressesForGeneration { throw AssertionError(it) }
    }

    @Config(qualifiers = "de")
    @Test
    fun germanErrorIsLocalized() {
        assertEquals(
            "Empfangsadressen konnten nicht geladen werden. " +
                "Es wurde keine neue Adresse erzeugt. Bitte versuche es erneut.",
            application.getString(R.string.ns_receive_addresses_load_failed),
        )
    }

    @Test
    fun walletViewModelBlocksGenerationAndShowsErrorWhenListingFails() {
        val main = mainDir()
        val vm =
            main
                .resolve("java/com/nighthawkapps/lib/android/ui/screen/home/viewmodel/WalletViewModel.kt")
                .readText()
                .substringAfter("fun generateNewAddress()")
                .substringBefore("fun updateAuthenticationState")
        val load = vm.indexOf("sync.requestReceiveAddress")
        val error = vm.indexOf("GenerateAddressFeedback.ListingFailed")
        val derive = vm.indexOf("EncryptedPreferenceKeys.CURRENT_RECEIVE_ADDRESS.putValue")
        assertTrue(load >= 0 && error > load && derive > error)
        assertTrue(!vm.contains("sync.walletAddresses()"))
        val blocked = vm.substring(error, derive)
        assertTrue(blocked.contains("return@withLock"))

        val feedback =
            main
                .resolve("java/com/nighthawkapps/lib/android/ui/screen/receive/GenerateAddressFeedback.kt")
                .readText()
        assertTrue(feedback.contains("R.string.ns_receive_addresses_load_failed"))

        val locales =
            main
                .resolve("res-i18n")
                .listFiles()
                .orEmpty()
                .filter { it.name.startsWith("values-") }
        assertEquals(37, locales.size)
        for (locale in locales) {
            val nodes =
                DocumentBuilderFactory
                    .newInstance()
                    .newDocumentBuilder()
                    .parse(locale.resolve("strings.xml"))
                    .getElementsByTagName("string")
            val value =
                (0 until nodes.length)
                    .map { nodes.item(it) }
                    .firstOrNull { it.attributes.getNamedItem("name").nodeValue == "ns_receive_addresses_load_failed" }
                    ?.textContent
            assertTrue(locale.name, !value.isNullOrBlank())
            assertTrue(locale.name, value != application.getString(R.string.ns_receive_addresses_load_failed))
        }
    }

    private fun mainDir(): File = listOf(File("src/main"), File("ui-lib/src/main")).first(File::isDirectory)
}

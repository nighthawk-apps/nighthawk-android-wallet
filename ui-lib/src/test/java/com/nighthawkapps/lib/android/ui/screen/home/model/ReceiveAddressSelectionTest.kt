package com.nighthawkapps.lib.android.ui.screen.home.model

import com.nighthawkapps.lib.android.sdk.wallet.DarkfiWalletAddresses
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReceiveAddressSelectionTest {
    private val original = "drk_original_receive"
    private val generated = "drk_generated_receive"

    /** Generate new address must make QR and copy show the returned HD address, not the original. */
    @Test
    fun afterGenerate_receiveAddressIsTheReturnedAddress() {
        val listedAfterGenerate =
            DarkfiWalletAddresses(privateAddresses = listOf(original, generated))
        val shown = listedAfterGenerate.withCurrentReceiveAddressFirst(generated)
        assertEquals(generated, shown.receiveAddress())
        assertEquals(listOf(generated, original), shown.privateAddresses)
    }

    /** Until the user generates, Receive keeps the original listed address. */
    @Test
    fun withoutGeneratedAddress_receiveAddressStaysOriginal() {
        val listed = DarkfiWalletAddresses(privateAddresses = listOf(original, generated))
        assertEquals(original, listed.withCurrentReceiveAddressFirst(null).receiveAddress())
        assertEquals(original, listed.receiveAddress())
    }

    /** The native return value is shown even if list_addresses has not caught up yet. */
    @Test
    fun generatedAddressMissingFromList_isStillShown() {
        val listed = DarkfiWalletAddresses(privateAddresses = listOf(original))
        val shown = listed.withCurrentReceiveAddressFirst(generated)
        assertEquals(generated, shown.receiveAddress())
        assertEquals(listOf(generated, original), shown.privateAddresses)
    }

    /** A blank generate result must not replace the address already on screen. */
    @Test
    fun blankGeneratedAddress_keepsListedOrder() {
        val listed = DarkfiWalletAddresses(privateAddresses = listOf(original, generated))
        assertEquals(original, listed.withCurrentReceiveAddressFirst("  ").receiveAddress())
    }

    /**
     * After process death the in-memory generate result is gone. The persisted
     * address must still be shown when it belongs to this wallet.
     */
    @Test
    fun afterProcessDeath_persistedGeneratedAddressIsShown() {
        val listed = listOf(original, generated)
        val preferred =
            preferredReceiveAddress(
                listed = listed,
                inMemoryGenerated = null,
                persisted = generated,
            )
        val shown =
            DarkfiWalletAddresses(privateAddresses = listed)
                .withCurrentReceiveAddressFirst(preferred)
        assertEquals(generated, preferred)
        assertEquals(generated, shown.receiveAddress())
        assertEquals(listOf(generated, original), shown.privateAddresses)
    }

    /**
     * If the preference was never written, the wallet list still holds the
     * generated address last. Cold start must load that latest HD address.
     */
    @Test
    fun afterProcessDeath_walletListLastAddressIsShownWhenPreferenceMissing() {
        val listed = listOf(original, generated)
        val preferred =
            preferredReceiveAddress(
                listed = listed,
                inMemoryGenerated = null,
                persisted = "",
            )
        val shown =
            DarkfiWalletAddresses(privateAddresses = listed)
                .withCurrentReceiveAddressFirst(preferred)
        assertEquals(generated, shown.receiveAddress())
    }

    /** A persisted address from another wallet must not replace this wallet's receive address. */
    @Test
    fun persistedAddressFromAnotherWallet_isIgnored() {
        val listed = listOf(original)
        val preferred =
            preferredReceiveAddress(
                listed = listed,
                inMemoryGenerated = null,
                persisted = generated,
            )
        assertEquals(null, preferred)
        assertEquals(
            original,
            DarkfiWalletAddresses(privateAddresses = listed)
                .withCurrentReceiveAddressFirst(preferred)
                .receiveAddress(),
        )
    }

    /** A just-generated address still wins before list_addresses catches up. */
    @Test
    fun inMemoryGeneratedAddress_winsOverPersistedAndList() {
        assertEquals(
            generated,
            preferredReceiveAddress(
                listed = listOf(original),
                inMemoryGenerated = generated,
                persisted = original,
            ),
        )
    }

    /** WalletViewModel must keep the address generateNewAddress returns and persist it. */
    @Test
    fun walletViewModel_usesGenerateNewAddressReturnValue() {
        val source =
            readMain(
                "java/com/nighthawkapps/lib/android/ui/screen/home/viewmodel/WalletViewModel.kt",
            )
        assertTrue(source.contains("sync.generateNewAddress()"))
        assertTrue(source.contains("HdReceiveLookahead.generateOrReuse"))
        assertTrue(source.contains(".getOrNull()"))
        assertTrue(source.contains("withCurrentReceiveAddressFirst"))
        assertTrue(source.contains("GeneratedReceiveAddress(sync, generated)"))
        assertTrue(source.contains("preferredReceiveAddress"))
        assertTrue(source.contains("CURRENT_RECEIVE_ADDRESS.putValue"))
        assertTrue(source.contains("CURRENT_RECEIVE_ADDRESS.observe"))
        assertTrue(source.contains("GenerateAddressFeedback.LookaheadLimitReached"))
    }

    /** Both generate-new-address buttons share WalletViewModel.generateNewAddress. */
    @Test
    fun generateButtons_shareCappedGenerateNewAddressPath() {
        val receive =
            readMain("java/com/nighthawkapps/lib/android/ui/screen/receive/nighthawk/AndroidReceive.kt")
        val qr =
            readMain("java/com/nighthawkapps/lib/android/ui/screen/receiveqrcodes/AndroidReceiveQrCode.kt")
        assertTrue(receive.contains("walletViewModel.generateNewAddress()"))
        assertTrue(qr.contains("walletViewModel.generateNewAddress()"))
        assertTrue(receive.contains("CollectGenerateAddressFeedback"))
        assertTrue(qr.contains("CollectGenerateAddressFeedback"))
    }

    /** Receive QR and copy must read the current receive address, not insertion-order first. */
    @Test
    fun receiveSurfaces_useCurrentReceiveAddress() {
        val qr = readMain("java/com/nighthawkapps/lib/android/ui/screen/receiveqrcodes/view/ReceiveQrCodes.kt")
        val copy = readMain("java/com/nighthawkapps/lib/android/ui/screen/receive/nighthawk/AndroidReceive.kt")
        assertTrue(qr.contains("walletAddresses.receiveAddress()"))
        assertTrue(copy.contains("walletAddresses?.receiveAddress()"))
        assertFalse(qr.contains("privateAddresses.firstOrNull()"))
        assertFalse(copy.contains("privateAddresses?.firstOrNull()"))
    }

    private fun readMain(relative: String): String =
        listOf(File("src/main"), File("ui-lib/src/main"))
            .first(File::isDirectory)
            .resolve(relative)
            .readText()
}

package com.nighthawkapps.lib.android.sdk.wallet

import com.nighthawkapps.lib.uniffi.blackhawk.DarkfiWalletHandle
import com.nighthawkapps.lib.uniffi.blackhawk.DarkfiWalletNativeException
import com.nighthawkapps.lib.uniffi.blackhawk.NoHandle
import com.nighthawkapps.lib.uniffi.blackhawk.ReorgEventCallback
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class NativeAddressesForGenerationTest {
    private class Handle : DarkfiWalletHandle(NoHandle) {
        var failListing = false
        var generated = 0

        override fun setReorgCallback(callback: ReorgEventCallback?) = Unit

        override fun listAddresses(): List<String> {
            if (failListing) throw DarkfiWalletNativeException.WalletNotInitialized("list failed")
            return listOf(" drk_primary ", "", "drk_one", "drk_two")
        }

        override fun primaryDepositAddress(): String = "drk_primary"

        override fun generateNewAddress(): String {
            generated += 1
            return "drk_new"
        }
    }

    private fun synchronizer(handle: Handle): NativeDarkfiSynchronizer =
        NativeDarkfiSynchronizer(
            PersistableDarkfiWallet(
                seedPhrase = List(22) { "abandon" },
                network = DarkfiNetwork.Testnet,
                endpoint = DarkfiEndpoint.defaultForNetwork(DarkfiNetwork.Testnet),
                birthdayHeight = null,
            ),
            handle,
        )

    @Test
    fun completeListIsNormalized() {
        val handle = Handle()
        val sync = synchronizer(handle)
        try {
            assertEquals(listOf("drk_primary", "drk_one", "drk_two"), sync.addressesForGeneration())
        } finally {
            sync.close()
        }
    }

    @Test
    fun failedListingThrowsInsteadOfReturningDisplayFallback() {
        val handle = Handle().apply { failListing = true }
        val sync = synchronizer(handle)
        try {
            assertEquals(listOf("drk_primary"), sync.walletAddresses().privateAddresses)
            assertFailsWith<DarkfiWalletNativeException.WalletNotInitialized> {
                sync.addressesForGeneration()
            }
            assertEquals(0, handle.generated)
        } finally {
            sync.close()
        }
    }
}

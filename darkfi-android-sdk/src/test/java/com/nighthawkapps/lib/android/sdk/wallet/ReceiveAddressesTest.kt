package com.nighthawkapps.lib.android.sdk.wallet

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReceiveAddressesTest {
    @Test
    fun listed_addresses_are_returned_without_calling_primary() {
        var primaryCalled = false
        val addresses =
            receiveAddresses(Result.success(listOf("drk_real"))) {
                primaryCalled = true
                "drk_primary"
            }
        assertEquals(listOf("drk_real"), addresses.privateAddresses)
        assertTrue(!primaryCalled)
    }

    @Test
    fun primary_address_is_used_when_list_fails() {
        val addresses =
            receiveAddresses(Result.failure(IllegalStateException("node down"))) {
                "drk_primary"
            }
        assertEquals(listOf("drk_primary"), addresses.privateAddresses)
    }

    @Test
    fun blank_primary_returns_no_address() {
        val addresses =
            receiveAddresses(Result.failure(IllegalStateException("list failed"))) {
                "  "
            }
        assertTrue(addresses.privateAddresses.isEmpty())
    }

    @Test
    fun both_failures_return_no_address() {
        val addresses =
            receiveAddresses(Result.failure(IllegalStateException("list failed"))) {
                throw IllegalStateException("primary failed")
            }
        assertTrue(addresses.privateAddresses.isEmpty())
    }

    @Test
    fun empty_listed_addresses_fall_back_to_primary() {
        val addresses =
            receiveAddresses(Result.success(emptyList())) {
                "drk_primary"
            }
        assertEquals(listOf("drk_primary"), addresses.privateAddresses)
    }

    @Test
    fun blank_listed_addresses_fall_back_to_primary() {
        val addresses =
            receiveAddresses(Result.success(listOf("  ", ""))) {
                "drk_primary"
            }
        assertEquals(listOf("drk_primary"), addresses.privateAddresses)
    }
}

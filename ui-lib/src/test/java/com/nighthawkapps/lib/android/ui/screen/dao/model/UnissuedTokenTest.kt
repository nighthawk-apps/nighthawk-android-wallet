package com.nighthawkapps.lib.android.ui.screen.dao.model

import com.nighthawkapps.lib.android.sdk.wallet.DarkfiTransferResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class UnissuedTokenTest {
    private val tokens = UnissuedToken()
    private var made = 0

    private fun create(alias: String?) =
        runBlocking {
            tokens.create(alias) { DarkfiTransferResult.Success("token${++made}") }
        }

    @Test
    fun trying_again_after_a_failed_issue_uses_the_same_token() {
        assertEquals(DarkfiTransferResult.Success("token1"), create("GARD"))
        assertEquals(DarkfiTransferResult.Success("token1"), create("GARD"))
        tokens.clear()
        assertEquals(DarkfiTransferResult.Success("token2"), create("GARD"))
    }

    @Test
    fun another_name_is_another_token() {
        create("GARD")
        assertEquals(DarkfiTransferResult.Success("token2"), create("RELAY"))
    }

    @Test
    fun a_failed_creation_leaves_nothing_to_reuse() {
        val failure = DarkfiTransferResult.Failure("no wallet")
        assertEquals(failure, runBlocking { tokens.create("GARD") { failure } })
        assertEquals(DarkfiTransferResult.Success("token1"), create("GARD"))
    }
}

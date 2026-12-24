package com.nighthawkapps.lib.android.ui.screen.home.model

import com.nighthawkapps.lib.android.ui.fixture.DarkfiTransactionOverviewFixture
import com.nighthawkapps.lib.android.ui.screen.transactiondetails.model.DarkfiTransactionUiState
import com.nighthawkapps.lib.android.ui.screen.transactiondetails.model.uiTransactionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FailedSendsTest {
    private fun sent(
        id: String,
        failed: Boolean,
    ) = DarkfiTransactionOverviewFixture
        .new(rawId = id, minedHeight = null, isSentTransaction = true)
        .copy(isFailed = failed)

    @Test
    fun each_failed_send_is_told_once_and_the_oldest_first() {
        val history = listOf(sent("d", false), sent("c", true), sent("b", true), sent("a", false))
        val first = nextFailedSend(history, "")
        assertEquals("b", first?.rawId)
        val afterFirst = withSeenFailedSend("", "b")
        assertEquals("c", nextFailedSend(history, afterFirst)?.rawId)
        val afterBoth = withSeenFailedSend(afterFirst, "c")
        assertEquals("b,c", afterBoth)
        assertNull(nextFailedSend(history, afterBoth))
    }

    @Test
    fun a_failed_send_is_not_pending_until_a_block_holds_it() {
        assertEquals(DarkfiTransactionUiState.Pending, sent("a", false).uiTransactionState)
        assertEquals(DarkfiTransactionUiState.Failed, sent("a", true).uiTransactionState)
        assertEquals(DarkfiTransactionUiState.Confirmed, sent("a", true).copy(minedHeight = 7L).uiTransactionState)
    }
}

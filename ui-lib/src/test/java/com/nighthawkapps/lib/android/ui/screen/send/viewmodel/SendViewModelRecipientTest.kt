package com.nighthawkapps.lib.android.ui.screen.send.viewmodel

import androidx.lifecycle.SavedStateHandle
import com.nighthawkapps.lib.android.sdk.wallet.isDarkfiAddress
import com.nighthawkapps.lib.android.ui.screen.send.model.SendStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SendViewModelRecipientTest {
    private val address = "fXgUiBiz6zVxd9FX2527DfEXSZ2z23BMEUCc5MYhmqjwyfvTYKviBcnq"
    private val model = SendViewModel(RuntimeEnvironment.getApplication(), SavedStateHandle())

    @Test
    fun aPastedPaymentLinkFillsAddressAmountAndMemo() {
        model.setRecipient(" drk:$address?amount=3.5&memo=Q29mZmVlICYgY2FrZQ%3D%3D ")
        assertEquals(address, model.recipient.value)
        assertEquals("3.5", model.amountText.value)
        assertEquals("Coffee & cake", model.memoText.value)
        assertEquals(SendStage.Review.name, model.stage.value)
    }

    @Test
    fun aPlainAddressLeavesTheAmountAlone() {
        model.setAmountText("2")
        model.setRecipient(address)
        assertEquals(listOf(address, "2"), listOf(model.recipient.value, model.amountText.value))
    }

    @Test
    fun onlyAnAddressIsAnAddress() {
        assertTrue(isDarkfiAddress(address))
        listOf("", "notanaddress", "drk", "drk:$address", address.dropLast(20), "0$address").forEach { text ->
            assertFalse(text, isDarkfiAddress(text))
        }
    }
}

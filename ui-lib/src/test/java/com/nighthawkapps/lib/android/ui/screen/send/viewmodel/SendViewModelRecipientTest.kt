package com.nighthawkapps.lib.android.ui.screen.send.viewmodel

import androidx.lifecycle.SavedStateHandle
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiAmountParser
import com.nighthawkapps.lib.android.sdk.wallet.isDarkfiAddress
import com.nighthawkapps.lib.android.ui.common.typedDecimal
import com.nighthawkapps.lib.android.ui.screen.send.model.SendStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.Locale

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

    /** The scanner hands over a plain dot decimal, whatever the phone types. */
    @Test
    fun aScannedAmountIsReadOnAPhoneWithADecimalComma() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            model.applyIncoming(recipientAddress = address, amountDisplay = "0.125")
            assertEquals("0,125", model.amountText.value)
            val typed = model.amountText.value.typedDecimal()
            assertEquals(12_500_000L, DarkfiAmountParser.parseDisplayAmountToAtomic(typed))

            model.setRecipient("drk:$address?amount=3.5")
            assertEquals("3,5", model.amountText.value)
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun aPaymentLinkWithAWrongAddressStopsAtTheAddress() {
        model.setRecipient("drk:notanaddress?amount=3.5")
        assertEquals("notanaddress", model.recipient.value)
        assertEquals("3.5", model.amountText.value)
        assertEquals(SendStage.Recipient.name, model.stage.value)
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

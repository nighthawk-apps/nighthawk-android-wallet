package com.nighthawkapps.lib.android.ui.screen.send.viewmodel

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiEndpoint
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiNetwork
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSynchronizer
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiTransferResult
import com.nighthawkapps.lib.android.sdk.wallet.PersistableDarkfiWallet
import com.nighthawkapps.lib.android.sdk.wallet.StubDarkfiSynchronizer
import com.nighthawkapps.lib.android.ui.screen.send.model.SendStage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** A payment that may be on its way must not be offered a second time. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SendViewModelOutcomeTest {
    private val address = "fXgUiBiz6zVxd9FX2527DfEXSZ2z23BMEUCc5MYhmqjwyfvTYKviBcnq"
    private val application = RuntimeEnvironment.getApplication() as Application
    private val dispatcher = UnconfinedTestDispatcher()
    private val wallet = Wallet(application)
    private val sent = mutableListOf<String>()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun aPaymentUnderWayKeepsItsScreenAndTellsTheChatWhenItIsClosed() =
        withModel { model ->
            pay(model)
            model.closeSending()
            assertEquals(SendStage.Sending.name, model.stage.value)

            pay(model)
            assertEquals(1, wallet.submitted)

            wallet.answer.complete(DarkfiTransferResult.Success("tx"))
            assertEquals("tx", model.lastTxId.value)
            assertEquals(listOf("tx"), sent)
        }

    @Test
    fun aFailureThatMayStillLandIsNotOfferedAgain() =
        withModel { model ->
            pay(model)
            wallet.answer.complete(
                DarkfiTransferResult.Failure(
                    "timed out. The payment may still go through. Check your history before you send it again.",
                ),
            )
            model.setStage(SendStage.Failed)
            assertTrue(model.mayHaveBeenSent.value)
            model.tryAgain()
            assertEquals(SendStage.Failed.name, model.stage.value)
            model.closeFailed()
            assertEquals(listOf(SendStage.Amount.name, ""), listOf(model.stage.value, model.amountText.value))
        }

    @Test
    fun aFailureBeforeTheNetworkCanBeTriedAgain() =
        withModel { model ->
            pay(model)
            wallet.answer.complete(DarkfiTransferResult.Failure("no route"))
            model.setStage(SendStage.Failed)
            assertFalse(model.mayHaveBeenSent.value)
            model.tryAgain()
            assertEquals(listOf(SendStage.Review.name, "1"), listOf(model.stage.value, model.amountText.value))
        }

    /** The system ended the app during the send, or on the screen that said so. */
    @Test
    fun aSendThatWasInterruptedIsNotOfferedAgain() {
        for (stage in listOf(SendStage.Sending, SendStage.Failed)) {
            val saved = SavedStateHandle(mapOf("send_stage" to stage.name, "send_amount" to "1"))
            val model = SendViewModel(application, saved, MutableStateFlow(wallet))
            assertTrue(model.mayHaveBeenSent.value)
            assertFalse(model.errorMessage.value.isNullOrBlank())
            model.tryAgain()
            assertEquals(SendStage.Failed.name, model.stage.value)
        }
    }

    private fun withModel(test: suspend (SendViewModel) -> Unit) =
        runTest(dispatcher) {
            val model = SendViewModel(application, SavedStateHandle(), MutableStateFlow(wallet))
            backgroundScope.launch { model.synchronizer.collect {} }
            model.setAmountText("1")
            model.setRecipient(address)
            model.estimateFee(address, "1")
            test(model)
        }

    private fun pay(model: SendViewModel) {
        model.setStage(SendStage.Sending)
        model.submitTransfer(address, "1", confirmedBalanceAtomic = 1_000_000_000L) { sent += it }
    }

    private class Wallet(
        application: Application,
        stub: DarkfiSynchronizer =
            StubDarkfiSynchronizer(
                PersistableDarkfiWallet(
                    seedPhrase = List(22) { "abandon" },
                    network = DarkfiNetwork.Testnet,
                    endpoint = DarkfiEndpoint.defaultForNetwork(DarkfiNetwork.Testnet),
                    birthdayHeight = null,
                ),
                application,
            ),
    ) : DarkfiSynchronizer by stub {
        val answer = CompletableDeferred<DarkfiTransferResult<String>>()
        var submitted = 0

        override val supportsNativeTransfer = true

        override suspend fun refreshNow() = Unit

        override suspend fun estimateTransferFee(
            recipientAddress: String,
            amountDisplay: String,
            tokenId: String?,
            paymentMemo: String?,
        ) = DarkfiTransferResult.Success(1L)

        override suspend fun submitTransfer(
            recipientAddress: String,
            amountDisplay: String,
            tokenId: String?,
            paymentMemo: String?,
        ): DarkfiTransferResult<String> {
            submitted++
            return answer.await()
        }
    }
}

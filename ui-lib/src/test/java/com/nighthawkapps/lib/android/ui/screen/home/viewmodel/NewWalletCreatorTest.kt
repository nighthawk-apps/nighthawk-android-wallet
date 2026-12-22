package com.nighthawkapps.lib.android.ui.screen.home.viewmodel

import com.nighthawkapps.lib.android.sdk.wallet.DarkfiEndpoint
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiNetwork
import com.nighthawkapps.lib.android.sdk.wallet.PersistableDarkfiWallet
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class NewWalletCreatorTest {
    private val saved = mutableListOf<Long?>()

    private fun wallet(birthday: Long) =
        PersistableDarkfiWallet(
            seedPhrase = List(22) { "word$it" },
            network = DarkfiNetwork.Testnet,
            endpoint = DarkfiEndpoint.defaultForNetwork(DarkfiNetwork.Testnet),
            birthdayHeight = birthday,
        )

    private fun TestScope.creator(prepare: suspend () -> PersistableDarkfiWallet) =
        NewWalletCreator(backgroundScope + SupervisorJob(), prepare) { saved += it.birthdayHeight }

    /** The block height request is native code, so cancelling does not stop it. */
    @Test
    fun aLateBlockHeightDoesNotSaveAWalletAfterTheUserWentToRestore() =
        runTest {
            val height = CompletableDeferred<Long>()
            val creator = creator { withContext(NonCancellable) { wallet(height.await()) } }
            creator.start()
            runCurrent()
            assertTrue(creator.isCreating.value)

            creator.cancel()
            assertFalse(creator.isCreating.value)
            height.complete(99_000L)
            runCurrent()
            assertEquals(emptyList<Long?>(), saved)
            assertNull(creator.error.value)
        }

    @Test
    fun theUserCanComeBackAndCreateAWallet() =
        runTest {
            val heights = listOf(CompletableDeferred<Long>(), CompletableDeferred())
            var run = 0
            val creator = creator { heights[run++].let { withContext(NonCancellable) { wallet(it.await()) } } }
            creator.start()
            runCurrent()
            creator.cancel()
            creator.start()
            runCurrent()
            heights[1].complete(2_000L)
            runCurrent()
            heights[0].complete(1_000L)
            runCurrent()
            assertEquals(listOf<Long?>(2_000L), saved)
            assertFalse(creator.isCreating.value)
        }

    @Test
    fun aSecondTapDoesNotStartASecondRun() =
        runTest {
            var runs = 0
            val creator =
                creator {
                    runs++
                    wallet(5_000L)
                }
            creator.start()
            creator.start()
            runCurrent()
            assertEquals(1, runs)
            assertEquals(listOf<Long?>(5_000L), saved)
        }

    @Test
    fun aFailureIsShownAndClearedByTheNextTry() =
        runTest {
            var fail = true
            val creator = creator { if (fail) error("no server") else wallet(1L) }
            creator.start()
            runCurrent()
            assertEquals("no server", creator.error.value)
            assertFalse(creator.isCreating.value)
            fail = false
            creator.start()
            assertNull(creator.error.value)
            runCurrent()
            assertEquals(listOf<Long?>(1L), saved)
        }
}

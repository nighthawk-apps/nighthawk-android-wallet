package com.nighthawkapps.lib.android.ui.screen.home.viewmodel

import com.nighthawkapps.lib.android.sdk.wallet.DarkfiWalletError
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.WalletRecovery.State
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class WalletRecoveryTest {
    private val errors = MutableStateFlow<DarkfiWalletError?>(null)
    private val states = mutableListOf<State>()
    private var isPassLost = true
    private var archiveError: Exception? = null
    private var reloadError: Exception? = null
    private var archived = 0
    private var reloaded = 0

    private fun TestScope.recovery(): WalletRecovery {
        val recovery =
            WalletRecovery(
                scope = backgroundScope,
                walletErrors = errors,
                isNeeded = { isPassLost },
                archiveAndReset = {
                    archived++
                    archiveError?.let { throw it }
                    isPassLost = false
                },
                reload = {
                    reloaded++
                    reloadError?.let { throw it }
                    errors.value = null
                },
                dispatcher = StandardTestDispatcher(testScheduler),
            )
        backgroundScope.launch { recovery.state.collect { states += it } }
        runCurrent()
        return recovery
    }

    @Test
    fun aLostPassIsOfferedButNeverResetByItself() =
        runTest {
            recovery()
            assertEquals(listOf(State.NotNeeded), states)
            repeat(3) {
                errors.value = DarkfiWalletError.Processor(IllegalStateException("cannot be read $it"))
                runCurrent()
            }
            assertEquals(listOf(State.NotNeeded, State.Offered), states)
            assertEquals(0, archived)
            assertEquals(0, reloaded)
        }

    @Test
    fun anotherWalletErrorOffersNothing() =
        runTest {
            isPassLost = false
            recovery()
            errors.value = DarkfiWalletError.Processor(IOException("lightwalletd unreachable"))
            runCurrent()
            assertEquals(listOf(State.NotNeeded), states)
        }

    @Test
    fun aConfirmedRecoveryRunsOnceAndOpensTheWalletAgain() =
        runTest {
            val recovery = recovery()
            errors.value = DarkfiWalletError.Processor(null)
            runCurrent()
            repeat(2) { recovery.start() }
            runCurrent()
            assertEquals(1, archived)
            assertEquals(1, reloaded)
            assertEquals(listOf(State.NotNeeded, State.Offered, State.Running, State.NotNeeded), states)
        }

    @Test
    fun aSecondLossIsOfferedAgain() =
        runTest {
            val recovery = recovery()
            repeat(2) {
                isPassLost = true
                errors.value = DarkfiWalletError.Processor(IllegalStateException("loss $it"))
                runCurrent()
                assertEquals(State.Offered, states.last())
                recovery.start()
                runCurrent()
                assertEquals(State.NotNeeded, states.last())
            }
            assertEquals(2, archived)
        }

    /** The error stays, but the old files are archived, so there is nothing to offer or to report. */
    @Test
    fun aWalletThatDoesNotOpenAfterTheResetIsNoFailedRecovery() =
        runTest {
            val recovery = recovery()
            errors.value = DarkfiWalletError.Processor(null)
            reloadError = IOException("server unreachable")
            runCurrent()
            recovery.start()
            runCurrent()
            assertEquals(1, reloaded)
            assertEquals(listOf(State.NotNeeded, State.Offered, State.Running, State.NotNeeded), states)
        }

    @Test
    fun aFailedArchiveIsReportedAndCanBeTriedAgain() =
        runTest {
            val recovery = recovery()
            errors.value = DarkfiWalletError.Processor(null)
            archiveError = IOException("no space left")
            runCurrent()
            recovery.start()
            runCurrent()
            assertEquals(State.Failed, states.last())
            assertEquals(0, reloaded)

            archiveError = null
            recovery.start()
            runCurrent()
            assertEquals(2, archived)
            assertEquals(1, reloaded)
            assertEquals(State.NotNeeded, states.last())
        }
}

package com.nighthawkapps.lib.android.ui.screen.home.viewmodel

import com.nighthawkapps.lib.android.sdk.wallet.DarkfiWalletError
import com.nighthawkapps.lib.android.spackle.Twig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

/**
 * Offers to start over when the password of the wallet database is lost. It only looks until the
 * user confirms: [start] is the one place that calls [archiveAndReset].
 *
 * @param isNeeded whether the password is lost. Asked again for every wallet error and after every attempt.
 * @param archiveAndReset keeps the old files and makes room for a new database, or throws.
 * @param reload opens the wallet again.
 */
internal class WalletRecovery(
    private val scope: CoroutineScope,
    walletErrors: Flow<DarkfiWalletError?>,
    private val isNeeded: () -> Boolean,
    private val archiveAndReset: suspend () -> Unit,
    private val reload: suspend () -> Unit,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    enum class State { NotNeeded, Offered, Running, Failed }

    private val attempt = MutableStateFlow(State.Offered)

    val state: Flow<State> =
        walletErrors
            .combine(attempt) { error, attempt ->
                when {
                    error == null -> State.NotNeeded
                    attempt == State.Running || isNeeded() -> attempt
                    else -> State.NotNeeded
                }
            }.distinctUntilChanged()
            .flowOn(dispatcher)

    /** Call only after the user has confirmed. */
    fun start() {
        val before = attempt.value
        if (before == State.Running || !attempt.compareAndSet(before, State.Running)) return
        scope.launch(dispatcher) {
            val result = runCatching { archiveAndReset() }.onFailure { Twig.error(it) { "Wallet recovery failed" } }
            attempt.value = if (result.isSuccess) State.Offered else State.Failed
            if (result.isSuccess) {
                // The old files are archived by now, so this is no failed recovery.
                runCatching { reload() }.onFailure {
                    if (it is CancellationException) throw it
                    Twig.error(it) { "Could not open the wallet after its recovery" }
                }
            }
        }
    }
}

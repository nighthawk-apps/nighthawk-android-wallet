package com.nighthawkapps.lib.android.ui.screen.home.viewmodel

import android.app.Application
import com.nighthawkapps.lib.android.sdk.uniffi.DarkfiMobileFfiApi
import com.nighthawkapps.lib.android.sdk.wallet.PersistableDarkfiWallet
import com.nighthawkapps.lib.android.sdk.wallet.WalletInitMode
import com.nighthawkapps.lib.android.sdk.wallet.checkpointBirthday
import com.nighthawkapps.lib.android.sdk.wallet.darkfiNetworkFromPackage
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.android.ui.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Creates the first wallet, one run at a time. [prepare] asks the server for the block height and
 * can take a while over Nym or Tor. A user who goes to restore a backup meanwhile must not have
 * the restored wallet replaced by the new one, so [cancel] drops a run at once.
 *
 * @param prepare a new wallet with its real birthday; its failure message is shown to the user.
 * @param save stores the wallet unless there is one already.
 */
internal class NewWalletCreator(
    private val scope: CoroutineScope,
    private val prepare: suspend () -> PersistableDarkfiWallet,
    private val save: suspend (PersistableDarkfiWallet) -> Unit,
) {
    private val _isCreating = MutableStateFlow(false)
    val isCreating: StateFlow<Boolean> = _isCreating

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private var job: Job? = null

    @Synchronized
    fun start() {
        if (job?.isActive == true) return
        _isCreating.value = true
        _error.value = null
        // On its own, because native code does not notice a cancelled coroutine.
        val wallet = scope.async { prepare() }
        job =
            scope.launch {
                try {
                    save(wallet.await())
                } catch (e: CancellationException) {
                    throw e
                } catch (
                    @Suppress("TooGenericExceptionCaught") e: Exception
                ) {
                    Twig.error(e) { "Create wallet failed" }
                    _error.value = e.message ?: e.javaClass.simpleName
                }
                _isCreating.value = false
            }
    }

    @Synchronized
    fun cancel() {
        job?.cancel()
        job = null
        _isCreating.value = false
        _error.value = null
    }
}

/** A new wallet with a birthday close to the current block. */
internal suspend fun prepareNewWallet(application: Application): PersistableDarkfiWallet {
    val newWallet =
        PersistableDarkfiWallet.create(
            application,
            darkfiNetworkFromPackage(application),
            WalletInitMode.NewWallet,
        )
    // The birthday is shown with the seed backup, so it must be real
    // before the wallet is persisted. Never fall back to 0.
    val tip =
        runCatching { DarkfiMobileFfiApi.lightwalletChainTip(application, newWallet) }
            .getOrElse { e ->
                throw IOException(
                    application.getString(
                        R.string.ns_create_wallet_birthday_failed,
                        e.message ?: e.javaClass.simpleName,
                    ),
                    e,
                )
            }
    val birthday = checkpointBirthday(tip)
    Twig.info { "New wallet birthday $birthday (tip $tip)" }
    return newWallet.copy(birthdayHeight = birthday)
}

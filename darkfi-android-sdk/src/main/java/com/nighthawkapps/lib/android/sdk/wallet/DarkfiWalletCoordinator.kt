package com.nighthawkapps.lib.android.sdk.wallet

import android.content.Context
import com.nighthawkapps.lib.android.sdk.uniffi.DarkfiNativeProbe
import com.nighthawkapps.lib.android.sdk.wallet.darkfid.DarkfidConnectionProbe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class DarkfiWalletCoordinator internal constructor(
    private val context: Context,
    private val walletFlow: Flow<PersistableDarkfiWallet?>,
    private val useNativeSynchronizer: Boolean? = null,
    synchronizerAllowed: Flow<Boolean> = flowOf(true),
    private val createSynchronizer: (PersistableDarkfiWallet, Context, Boolean) -> DarkfiSynchronizer =
        DarkfiSynchronizerFactory::create,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val appContext = context.applicationContext

    val persistableWallet: StateFlow<PersistableDarkfiWallet?> =
        walletFlow
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    private val _synchronizer = MutableStateFlow<DarkfiSynchronizer?>(null)
    val synchronizer: StateFlow<DarkfiSynchronizer?> = _synchronizer

    private val synchronizerAllowedState: StateFlow<Boolean> =
        synchronizerAllowed.stateIn(scope, SharingStarted.Eagerly, true)

    /** One live Fjall cache at a time — Tor reload vs collectLatest used to overlap `Drk::new`. */
    private val replaceMutex = Mutex()
    private val resolvedUseNative: Boolean by lazy {
        useNativeSynchronizer ?: (DarkfiNativeProbe.run() is DarkfiNativeProbe.Ok)
    }

    init {
        scope.launch(Dispatchers.IO) {
            combine(walletFlow, synchronizerAllowed) { _, allowed ->
                allowed
            }.collectLatest { allowed ->
                replaceSynchronizer(allowed)
            }
        }
    }

    /** Reads the stored wallet under the lock, because a copy from before it may be outdated by now. */
    private suspend fun replaceSynchronizer(allowed: Boolean) {
        replaceMutex.withLock {
            val wallet = if (allowed) walletFlow.first() else null
            val previous = _synchronizer.getAndUpdate { null }
            previous?.close()
            // Do not construct DarkfiWalletHandle (Arti wait ≤120s + LWD tip
            // probe) until the user finishes seed backup. Create Wallet used
            // to look dead because persist immediately opened the handle.
            _synchronizer.value =
                if (wallet != null) {
                    createSynchronizer(wallet, appContext, resolvedUseNative)
                } else {
                    null
                }
        }
    }

    /** Reads balances and history that the engine already has. */
    fun refresh() {
        scope.launch {
            synchronizer.value?.refreshNow()
        }
    }

    /**
     * Forgets the balance and scans the chain again from the wallet birthday. Only for a user who asks
     * for it: a caller that repeats it never lets the scan end. [refresh] is enough after a reconnect.
     */
    fun rescanBlockchain() {
        scope.launch {
            synchronizer.value?.rescan()
        }
    }

    /** Runs [block] while no synchronizer is replaced. The next one is built from the wallet stored by then. */
    suspend fun withoutReplacing(block: suspend () -> Unit) = replaceMutex.withLock { block() }

    /**
     * Recreates the synchronizer (e.g. after Tor toggle rewrites the darkfid connect URL).
     * Completes only after the previous handle is closed and the replacement is installed,
     * so callers can refresh without racing close-while-refresh.
     */
    suspend fun reloadSynchronizer() {
        withContext(Dispatchers.IO) {
            replaceSynchronizer(synchronizerAllowedState.value)
        }
    }

    /** Probes darkfid JSON-RPC and maps result to synchronizer status (upstream DrkPlugin `connect`). */
    fun probeDarkfidAndUpdateStatus() {
        scope.launch(Dispatchers.IO) {
            val wallet = persistableWallet.value ?: return@launch
            val reachable = DarkfidConnectionProbe.isReachable(appContext, wallet.endpoint)
            synchronizer.value?.applyDarkfidReachability(reachable)
        }
    }

    fun resetSdk() {
        scope.launch(Dispatchers.IO) {
            replaceSynchronizer(allowed = false)
        }
    }

    companion object {
        fun create(
            context: Context,
            walletFlow: Flow<PersistableDarkfiWallet?>,
            synchronizerAllowed: Flow<Boolean> = flowOf(true),
        ): DarkfiWalletCoordinator =
            DarkfiWalletCoordinator(
                context.applicationContext,
                walletFlow,
                synchronizerAllowed = synchronizerAllowed,
            )
    }
}

package com.nighthawkapps.lib.android.ui.screen.home.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.viewModelScope
import com.nighthawkapps.lib.android.global.AppWalletCoordinator
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiEndpoint
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiEndpointNetworkGuard
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSpendKey
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSyncStatus
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSynchronizer
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiTransactionOverview
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiWalletAddresses
import com.nighthawkapps.lib.android.sdk.wallet.DrkWalletRecovery
import com.nighthawkapps.lib.android.sdk.wallet.PersistableDarkfiWallet
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.android.ui.common.ANDROID_STATE_FLOW_TIMEOUT
import com.nighthawkapps.lib.android.ui.common.throttle
import com.nighthawkapps.lib.android.ui.preference.EncryptedPreferenceKeys
import com.nighthawkapps.lib.android.ui.preference.EncryptedPreferenceSingleton
import com.nighthawkapps.lib.android.ui.preference.StandardPreferenceKeys
import com.nighthawkapps.lib.android.ui.preference.StandardPreferenceSingleton
import com.nighthawkapps.lib.android.ui.screen.fiatcurrency.model.FiatCurrency
import com.nighthawkapps.lib.android.ui.screen.history.state.TransactionHistorySyncState
import com.nighthawkapps.lib.android.ui.screen.home.model.WalletSnapshot
import com.nighthawkapps.lib.android.ui.screen.home.model.nextFailedSend
import com.nighthawkapps.lib.android.ui.screen.home.model.preferredReceiveAddress
import com.nighthawkapps.lib.android.ui.screen.home.model.requestReceiveAddress
import com.nighthawkapps.lib.android.ui.screen.home.model.withCurrentReceiveAddressFirst
import com.nighthawkapps.lib.android.ui.screen.home.model.withSeenFailedSend
import com.nighthawkapps.lib.android.ui.security.WalletPinSecureStore
import com.nighthawkapps.lib.android.ui.sound.NighthawkSounds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds

class WalletViewModel(
    application: Application
) : AndroidViewModel(application) {
    private val walletCoordinator = AppWalletCoordinator.get(application)

    private val persistWalletMutex = Mutex()

    private val generateAddressMutex = Mutex()

    private val _generateAddressFeedback =
        MutableSharedFlow<GenerateAddressFeedback>(extraBufferCapacity = 1)
    val generateAddressFeedback: SharedFlow<GenerateAddressFeedback> =
        _generateAddressFeedback.asSharedFlow()

    private val _endpointSaveError = MutableStateFlow<String?>(null)
    val endpointSaveError: StateFlow<String?> = _endpointSaveError

    internal val newWallet =
        NewWalletCreator(viewModelScope + Dispatchers.IO, { prepareNewWallet(application) }, ::saveNewWallet)

    val synchronizer: StateFlow<DarkfiSynchronizer?> =
        walletCoordinator.synchronizer.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(ANDROID_STATE_FLOW_TIMEOUT.inWholeMilliseconds),
            null,
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    internal val walletRecovery =
        WalletRecovery(
            scope = viewModelScope,
            walletErrors = walletCoordinator.synchronizer.flatMapLatest { it?.walletErrors ?: flowOf(null) },
            isNeeded = { DrkWalletRecovery.isNeeded(application) },
            archiveAndReset = {
                walletCoordinator.withoutReplacing {
                    DrkWalletRecovery.archiveAndReset(application, confirmedByUser = true) {
                        runBlocking {
                            persistWalletMutex.withLock {
                                EncryptedPreferenceKeys.PERSISTABLE_DARKFI_WALLET.clearZeroBirthday(
                                    EncryptedPreferenceSingleton.getInstance(application),
                                )
                            }
                        }
                    }
                }
            },
            reload = walletCoordinator::reloadSynchronizer,
        )

    val preferredFiatCurrency: StateFlow<FiatCurrency?> =
        flow<FiatCurrency?> {
            val preferenceProvider = StandardPreferenceSingleton.getInstance(application)
            emitAll(StandardPreferenceKeys.PREFERRED_FIAT_CURRENCY.observe(preferenceProvider))
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(ANDROID_STATE_FLOW_TIMEOUT.inWholeMilliseconds),
            null,
        )

    private val isBackupComplete =
        flow {
            val preferenceProvider = StandardPreferenceSingleton.getInstance(application)
            emitAll(StandardPreferenceKeys.IS_USER_BACKUP_COMPLETE.observe(preferenceProvider))
        }

    private val resetAuthOnBackground =
        object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                AppWalletCoordinator.setUserAuthenticated(false)
            }
        }

    init {
        val register = {
            ProcessLifecycleOwner.get().lifecycle.addObserver(resetAuthOnBackground)
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            register()
        } else {
            android.os.Handler(android.os.Looper.getMainLooper()).post(register)
        }
    }

    override fun onCleared() {
        val remove =
            Runnable {
                ProcessLifecycleOwner.get().lifecycle.removeObserver(resetAuthOnBackground)
            }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            remove.run()
        } else {
            android.os.Handler(android.os.Looper.getMainLooper()).post(remove)
        }
        super.onCleared()
    }

    private val isAuthenticationRequire =
        WalletPinSecureStore.isConfiguredFlow(application).combine(
            AppWalletCoordinator.isUserAuthenticated,
        ) { isAuthenticationEnabled, authenticated ->
            if (isAuthenticationEnabled) {
                authenticated.not()
            } else {
                false
            }
        }

    val secretState: StateFlow<SecretState> =
        combine(
            walletCoordinator.persistableWallet,
            isBackupComplete,
            isAuthenticationRequire,
        ) {
            persistableWallet: PersistableDarkfiWallet?,
            isBackupComplete: Boolean,
            isAuthenticationRequire: Boolean,
            ->
            when {
                isAuthenticationRequire -> SecretState.NeedAuthentication
                persistableWallet == null -> SecretState.None
                !isBackupComplete -> SecretState.NeedsBackup(persistableWallet)
                else -> SecretState.Ready(persistableWallet)
            }
        }.stateIn(
            viewModelScope,
            // Eagerly: splash keep-on-screen reads .value before Compose subscribes.
            SharingStarted.Eagerly,
            SecretState.Loading,
        )

    val spendingKey: StateFlow<DarkfiSpendKey?> =
        secretState
            .map {
                when (it) {
                    is SecretState.Ready -> DarkfiSpendKey(0)
                    else -> null
                }
            }.stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(ANDROID_STATE_FLOW_TIMEOUT.inWholeMilliseconds),
                null,
            )

    @OptIn(ExperimentalCoroutinesApi::class)
    val walletSnapshot: StateFlow<WalletSnapshot?> =
        synchronizer
            .flatMapLatest { sync ->
                sync?.toWalletSnapshotFlow() ?: flowOf(null)
            }.throttle(1.seconds)
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(ANDROID_STATE_FLOW_TIMEOUT.inWholeMilliseconds),
                null,
            )

    @OptIn(ExperimentalCoroutinesApi::class)
    val transactionSnapshot: StateFlow<ImmutableList<DarkfiTransactionOverview>> =
        synchronizer
            .flatMapLatest { sync ->
                sync?.transactions?.map { list -> list.toPersistentList() } ?: flowOf(persistentListOf())
            }.stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(ANDROID_STATE_FLOW_TIMEOUT.inWholeMilliseconds),
                persistentListOf(),
            )

    /** A failed send the user has not been told about yet. */
    val failedSend: StateFlow<DarkfiTransactionOverview?> =
        combine(
            transactionSnapshot,
            flow {
                emitAll(
                    EncryptedPreferenceKeys.SEEN_FAILED_SENDS.observe(
                        EncryptedPreferenceSingleton.getInstance(application),
                    ),
                )
            },
            ::nextFailedSend,
        ).stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(ANDROID_STATE_FLOW_TIMEOUT.inWholeMilliseconds),
            null,
        )

    fun onFailedSendSeen(rawId: String) {
        viewModelScope.launch {
            val preferenceProvider = EncryptedPreferenceSingleton.getInstance(getApplication())
            val seen = EncryptedPreferenceKeys.SEEN_FAILED_SENDS.getValue(preferenceProvider)
            EncryptedPreferenceKeys.SEEN_FAILED_SENDS.putValue(preferenceProvider, withSeenFailedSend(seen, rawId))
        }
    }

    init {
        viewModelScope.launch {
            var seen: Set<String>? = null
            transactionSnapshot.collect { list ->
                val ids = list.map { it.rawId }.toSet()
                val previous = seen
                seen = ids
                if (previous == null) {
                    return@collect
                }
                val now = System.currentTimeMillis()
                val freshReceives =
                    list.filter { tx ->
                        val at = tx.timestampEpochMillis ?: return@filter false
                        tx.rawId !in previous &&
                            !tx.isSentTransaction &&
                            now - at in 0..NighthawkSounds.RECEIVE_WINDOW_MS
                    }
                if (freshReceives.size == 1) {
                    NighthawkSounds.receive(getApplication())
                }
            }
        }
    }

    val isBandit: StateFlow<Boolean> =
        flowOf(false).stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(ANDROID_STATE_FLOW_TIMEOUT.inWholeMilliseconds),
            false,
        )

    private val addressRefreshTrigger =
        kotlinx.coroutines.flow
            .MutableSharedFlow<Unit>(replay = 1)
            .apply { tryEmit(Unit) }

    /**
     * Address returned by the last successful [generateNewAddress] for this synchronizer.
     * Receive lists stay in insertion order, so this is what QR and copy must show.
     */
    private val generatedReceiveAddress = MutableStateFlow<GeneratedReceiveAddress?>(null)

    private val persistedReceiveAddress =
        flow {
            emitAll(
                EncryptedPreferenceKeys.CURRENT_RECEIVE_ADDRESS.observe(
                    EncryptedPreferenceSingleton.getInstance(application),
                ),
            )
        }

    val addresses: StateFlow<DarkfiWalletAddresses?> =
        combine(
            synchronizer,
            addressRefreshTrigger,
            generatedReceiveAddress,
            persistedReceiveAddress,
        ) { sync, _, generated, persisted ->
            withContext(Dispatchers.IO) {
                val listed = sync?.walletAddresses() ?: return@withContext null
                val inMemory =
                    generated
                        ?.takeIf { it.synchronizer === sync }
                        ?.address
                val preferred =
                    preferredReceiveAddress(
                        listed = listed.privateAddresses,
                        inMemoryGenerated = inMemory,
                        persisted = persisted,
                    )
                listed.withCurrentReceiveAddressFirst(preferred)
            }
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(ANDROID_STATE_FLOW_TIMEOUT.inWholeMilliseconds),
            null,
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    val transactionHistoryState: StateFlow<TransactionHistorySyncState> =
        synchronizer
            .flatMapLatest { sync ->
                if (sync == null) {
                    flowOf(TransactionHistorySyncState.Loading)
                } else {
                    combine(sync.transactions, sync.status) { transactions, status ->
                        when (status) {
                            DarkfiSyncStatus.SYNCING,
                            DarkfiSyncStatus.SCANNING -> {
                                TransactionHistorySyncState.Syncing(transactions.toPersistentList())
                            }

                            else -> {
                                TransactionHistorySyncState.Done(transactions.toPersistentList())
                            }
                        }
                    }
                }
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(ANDROID_STATE_FLOW_TIMEOUT.inWholeMilliseconds),
                initialValue = TransactionHistorySyncState.Loading,
            )

    private suspend fun saveNewWallet(wallet: PersistableDarkfiWallet) {
        val application = getApplication<Application>()
        val preferenceProvider = EncryptedPreferenceSingleton.getInstance(application)
        persistWalletMutex.withLock {
            if (EncryptedPreferenceKeys.PERSISTABLE_DARKFI_WALLET.getValue(preferenceProvider) != null) {
                Twig.info { "Wallet already exists; skipping create" }
                return
            }
            EncryptedPreferenceKeys.PERSISTABLE_DARKFI_WALLET.putValue(preferenceProvider, wallet)
        }
        withContext(Dispatchers.Main) {
            NighthawkSounds.receive(application)
        }
    }

    /** The user just typed the seed in, so there is nothing to back up. */
    fun persistRestoredWallet(wallet: PersistableDarkfiWallet) {
        val application = getApplication<Application>()
        newWallet.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            persistWalletMutex.withLock {
                StandardPreferenceKeys.IS_USER_BACKUP_COMPLETE.putValue(
                    StandardPreferenceSingleton.getInstance(application),
                    true,
                )
                EncryptedPreferenceKeys.PERSISTABLE_DARKFI_WALLET.putValue(
                    EncryptedPreferenceSingleton.getInstance(application),
                    wallet,
                )
            }
        }
    }

    fun updateDarkfiEndpoint(endpoint: DarkfiEndpoint): Boolean {
        val application = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            persistWalletMutex.withLock {
                val preferenceProvider = EncryptedPreferenceSingleton.getInstance(application)
                // The in-memory flow can be null or outdated. Read the persisted wallet, so
                // that Change Server rewrites only the endpoint the synchronizer dials.
                val wallet =
                    EncryptedPreferenceKeys.PERSISTABLE_DARKFI_WALLET.getValue(preferenceProvider)
                        ?: return@withLock
                when (val check = DarkfiEndpointNetworkGuard.validate(wallet.network, endpoint)) {
                    is DarkfiEndpointNetworkGuard.Result.Mismatch -> {
                        _endpointSaveError.value = DarkfiEndpointNetworkGuard.mismatchMessage(check)
                        return@withLock
                    }

                    DarkfiEndpointNetworkGuard.Result.Ok -> {
                        _endpointSaveError.value = null
                    }
                }
                EncryptedPreferenceKeys.PERSISTABLE_DARKFI_WALLET.putValue(
                    preferenceProvider,
                    wallet.copyWithEndpoint(endpoint),
                )
                Twig.info { "Persisted wallet endpoint ${endpoint.toDisplayString()}" }
            }
        }
        return true
    }

    fun persistBackupComplete() {
        val application = getApplication<Application>()
        viewModelScope.launch {
            val preferenceProvider = StandardPreferenceSingleton.getInstance(application)
            persistWalletMutex.withLock {
                StandardPreferenceKeys.IS_USER_BACKUP_COMPLETE.putValue(preferenceProvider, true)
            }
        }
    }

    fun rescanBlockchain() {
        viewModelScope.launch {
            walletCoordinator.rescanBlockchain()
        }
    }

    fun resetSdk() {
        walletCoordinator.resetSdk()
    }

    /**
     * Derive the next receive sub-address, or reuse one inside the restore lookahead
     * window, then refresh [addresses] so Receive can show it. Both generate buttons
     * share this path. A missing synchronizer or a native failure leaves the previous
     * address list in place. If the existing addresses cannot be listed, no address
     * is derived and an error is shown.
     */
    fun generateNewAddress() {
        viewModelScope.launch(Dispatchers.IO) {
            generateAddressMutex.withLock {
                val sync = synchronizer.value ?: return@withLock
                val preferenceProvider =
                    EncryptedPreferenceSingleton.getInstance(getApplication())
                val attempt =
                    sync.requestReceiveAddress(
                        currentAddress = { listed ->
                            val persisted =
                                EncryptedPreferenceKeys.CURRENT_RECEIVE_ADDRESS.getValue(preferenceProvider)
                            val inMemory =
                                generatedReceiveAddress.value
                                    ?.takeIf { it.synchronizer === sync }
                                    ?.address
                            preferredReceiveAddress(
                                listed = listed,
                                inMemoryGenerated = inMemory,
                                persisted = persisted,
                            )
                        },
                        onFailure = { Twig.warn(it) { "generateNewAddress failed" } },
                    )
                if (attempt.listingFailed) {
                    _generateAddressFeedback.tryEmit(GenerateAddressFeedback.ListingFailed)
                    return@withLock
                }
                val result = attempt.result
                val generated = result?.address?.trim()?.takeIf { it.isNotEmpty() }
                if (result != null && generated != null) {
                    generatedReceiveAddress.value = GeneratedReceiveAddress(sync, generated)
                    EncryptedPreferenceKeys.CURRENT_RECEIVE_ADDRESS.putValue(
                        preferenceProvider,
                        generated,
                    )
                    val feedback =
                        if (result.reusedDueToLimit) {
                            GenerateAddressFeedback.LookaheadLimitReached
                        } else {
                            GenerateAddressFeedback.Generated
                        }
                    _generateAddressFeedback.tryEmit(feedback)
                }
                addressRefreshTrigger.tryEmit(Unit)
            }
        }
    }

    fun updateAuthenticationState(isUserAuthenticated: Boolean) {
        AppWalletCoordinator.setUserAuthenticated(isUserAuthenticated)
    }
}

private data class GeneratedReceiveAddress(
    val synchronizer: DarkfiSynchronizer,
    val address: String,
)

/** Toast shown after a generate-new-address tap. */
enum class GenerateAddressFeedback {
    Generated,
    LookaheadLimitReached,
    ListingFailed,
}

sealed class SecretState {
    data object Loading : SecretState()

    data object NeedAuthentication : SecretState()

    data object None : SecretState()

    class NeedsBackup(
        val persistableWallet: PersistableDarkfiWallet
    ) : SecretState()

    class Ready(
        val persistableWallet: PersistableDarkfiWallet
    ) : SecretState()
}

private fun DarkfiSynchronizer.toWalletSnapshotFlow() =
    com.nighthawkapps.lib.android.ui.common
        .combineNine(
            status,
            processorInfo,
            confirmedBalanceAtomic,
            progress,
            walletErrors,
            syncType,
            syncStatusMessage,
            syncTypeMessage,
            omrAvailable,
        ) {
            status,
            processorInfo,
            confirmedBalanceAtomic,
            progress,
            walletErrors,
            syncType,
            syncStatusMessage,
            syncTypeMessage,
            omrAvailable,
            ->
            WalletSnapshot(
                status = status,
                processorInfo = processorInfo,
                confirmedBalanceAtomic = confirmedBalanceAtomic,
                progress = progress,
                walletError = walletErrors,
                syncType = syncType,
                syncStatusMessage = syncStatusMessage,
                syncTypeMessage = syncTypeMessage,
                omrAvailable = omrAvailable,
            )
        }.combine(syncMethod) { snapshot, method ->
            snapshot.copy(syncMethod = method)
        }.combine(fallbackReason) { snapshot, reason ->
            snapshot.copy(fallbackReason = reason)
        }.combine(fallbackUserMessage) { snapshot, message ->
            snapshot.copy(fallbackUserMessage = message)
        }.combine(omrOverflowHeight) { snapshot, overflowHeight ->
            snapshot.copy(omrOverflowHeight = overflowHeight)
        }.combine(clueKeyStatus) { snapshot, clueStatus ->
            snapshot.copy(clueKeyStatus = clueStatus)
        }

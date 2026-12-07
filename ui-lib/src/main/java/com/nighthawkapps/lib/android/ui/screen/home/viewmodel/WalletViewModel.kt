package com.nighthawkapps.lib.android.ui.screen.home.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.viewModelScope
import com.nighthawkapps.lib.android.global.AppWalletCoordinator
import com.nighthawkapps.lib.android.sdk.uniffi.DarkfiMobileFfiApi
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiEndpoint
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiEndpointNetworkGuard
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSpendKey
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSyncStatus
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSynchronizer
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiTransactionOverview
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiWalletAddresses
import com.nighthawkapps.lib.android.sdk.wallet.PersistableDarkfiWallet
import com.nighthawkapps.lib.android.sdk.wallet.WalletInitMode
import com.nighthawkapps.lib.android.sdk.wallet.checkpointBirthday
import com.nighthawkapps.lib.android.sdk.wallet.darkfiNetworkFromPackage
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.ANDROID_STATE_FLOW_TIMEOUT
import com.nighthawkapps.lib.android.ui.common.throttle
import com.nighthawkapps.lib.android.ui.preference.EncryptedPreferenceKeys
import com.nighthawkapps.lib.android.ui.preference.EncryptedPreferenceSingleton
import com.nighthawkapps.lib.android.ui.preference.StandardPreferenceKeys
import com.nighthawkapps.lib.android.ui.preference.StandardPreferenceSingleton
import com.nighthawkapps.lib.android.ui.screen.fiatcurrency.model.FiatCurrency
import com.nighthawkapps.lib.android.ui.screen.history.state.TransactionHistorySyncState
import com.nighthawkapps.lib.android.ui.screen.home.model.WalletSnapshot
import com.nighthawkapps.lib.android.ui.security.WalletPinSecureStore
import com.nighthawkapps.lib.android.ui.sound.NighthawkSounds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds

class WalletViewModel(
    application: Application
) : AndroidViewModel(application) {
    private val walletCoordinator = AppWalletCoordinator.get(application)

    private val persistWalletMutex = Mutex()

    private val _endpointSaveError = MutableStateFlow<String?>(null)
    val endpointSaveError: StateFlow<String?> = _endpointSaveError

    private val _createWalletError = MutableStateFlow<String?>(null)
    val createWalletError: StateFlow<String?> = _createWalletError

    private val _isCreatingWallet = MutableStateFlow(false)
    val isCreatingWallet: StateFlow<Boolean> = _isCreatingWallet

    val synchronizer: StateFlow<DarkfiSynchronizer?> =
        walletCoordinator.synchronizer.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(ANDROID_STATE_FLOW_TIMEOUT.inWholeMilliseconds),
            null,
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

    val addresses: StateFlow<DarkfiWalletAddresses?> =
        combine(synchronizer, addressRefreshTrigger) { sync, _ ->
            withContext(Dispatchers.IO) {
                sync?.walletAddresses()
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

    fun persistNewWallet() {
        val application = getApplication<Application>()
        if (_isCreatingWallet.value) {
            return
        }
        _isCreatingWallet.value = true
        _createWalletError.value = null
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val preferenceProvider = EncryptedPreferenceSingleton.getInstance(application)
                if (EncryptedPreferenceKeys.PERSISTABLE_DARKFI_WALLET.getValue(preferenceProvider) != null) {
                    Twig.info { "Wallet already exists; skipping create" }
                    return@launch
                }
                val network = darkfiNetworkFromPackage(application)
                val newWallet =
                    runCatching {
                        PersistableDarkfiWallet.create(
                            application,
                            network,
                            WalletInitMode.NewWallet,
                        )
                    }.getOrElse { e ->
                        Twig.error(e) {
                            "Create wallet failed (rebuild ./scripts/build-darkfi-mobile-ffi-android.sh " +
                                "if UniFFI checksum mismatch)"
                        }
                        _createWalletError.value = e.message ?: "Create wallet failed"
                        return@launch
                    }
                // The birthday is shown with the seed backup, so it must be real
                // before the wallet is persisted. Never fall back to 0.
                val tip =
                    runCatching { DarkfiMobileFfiApi.lightwalletChainTip(application, newWallet) }
                        .getOrElse { e ->
                            Twig.error(e) { "Chain tip for new wallet birthday failed" }
                            _createWalletError.value =
                                application.getString(
                                    R.string.ns_create_wallet_birthday_failed,
                                    e.message ?: e.javaClass.simpleName,
                                )
                            return@launch
                        }
                val birthday = checkpointBirthday(tip)
                Twig.info { "New wallet birthday $birthday (tip $tip)" }
                persistExistingWalletSuspend(newWallet.copy(birthdayHeight = birthday))
                withContext(Dispatchers.Main) {
                    NighthawkSounds.receive(application)
                }
            } finally {
                _isCreatingWallet.value = false
            }
        }
    }

    fun persistExistingWallet(persistableWallet: PersistableDarkfiWallet) {
        viewModelScope.launch(Dispatchers.IO) {
            persistExistingWalletSuspend(persistableWallet)
        }
    }

    private suspend fun persistExistingWalletSuspend(persistableWallet: PersistableDarkfiWallet) {
        val application = getApplication<Application>()
        val preferenceProvider = EncryptedPreferenceSingleton.getInstance(application)
        persistWalletMutex.withLock {
            EncryptedPreferenceKeys.PERSISTABLE_DARKFI_WALLET.putValue(preferenceProvider, persistableWallet)
        }
    }

    fun updateDarkfiEndpoint(endpoint: DarkfiEndpoint): Boolean {
        val application = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            persistWalletMutex.withLock {
                val preferenceProvider = EncryptedPreferenceSingleton.getInstance(application)
                // The in-memory flow drops to null when the home screen stops
                // collecting it. Read the persisted wallet so Change Server still
                // rewrites the endpoint the synchronizer actually dials.
                val wallet =
                    walletCoordinator.persistableWallet.value
                        ?: EncryptedPreferenceKeys.PERSISTABLE_DARKFI_WALLET.getValue(preferenceProvider)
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

    fun generateNewAddress() {
        viewModelScope.launch(Dispatchers.IO) {
            synchronizer.value?.generateNewAddress()
            addressRefreshTrigger.tryEmit(Unit)
        }
    }

    fun updateAuthenticationState(isUserAuthenticated: Boolean) {
        AppWalletCoordinator.setUserAuthenticated(isUserAuthenticated)
    }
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
        }

package com.nighthawkapps.lib.android.ui.screen.settings.viewmodel

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nighthawkapps.lib.android.global.AppWalletCoordinator
import com.nighthawkapps.lib.android.preference.model.entry.BooleanPreferenceDefault
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatPreferences
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.android.ui.common.ANDROID_STATE_FLOW_TIMEOUT
import com.nighthawkapps.lib.android.ui.design.theme.AppThemeVariant
import com.nighthawkapps.lib.android.ui.preference.StandardPreferenceKeys
import com.nighthawkapps.lib.android.ui.preference.StandardPreferenceSingleton
import com.nighthawkapps.lib.android.ui.screen.advancesetting.model.AvailableLogo
import com.nighthawkapps.lib.android.ui.screen.advancesetting.model.OneLauncherAlias
import com.nighthawkapps.lib.android.ui.screen.advancesetting.model.TwoLauncherAlias
import com.nighthawkapps.lib.android.ui.screen.navigation.DefaultHomeTab
import com.nighthawkapps.lib.android.ui.theme.isSystemInNightMode
import com.nighthawkapps.lib.android.ui.theme.systemNightMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SettingsViewModel(
    application: Application
) : AndroidViewModel(application) {
    private val mutex = Mutex()

    val isBackgroundSync: StateFlow<Boolean?> =
        booleanStateFlow(StandardPreferenceKeys.IS_BACKGROUND_SYNC_ENABLED)

    val isKeepScreenOnWhileSyncing: StateFlow<Boolean?> =
        booleanStateFlow(StandardPreferenceKeys.IS_KEEP_SCREEN_ON_DURING_SYNC)

    val soundsEnabled: StateFlow<Boolean?> =
        booleanStateFlow(StandardPreferenceKeys.SOUNDS_ENABLED)

    val isUnifomrV4Enabled: StateFlow<Boolean> =
        DarkfiChatPreferences(getApplication())
            .observeUnifomrV4Enabled()
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(ANDROID_STATE_FLOW_TIMEOUT.inWholeMilliseconds),
                initialValue = DarkfiChatPreferences(getApplication()).unifomrV4Enabled,
            )

    private val _isDirectConnectionDisabled =
        MutableStateFlow(DarkfiChatPreferences(getApplication()).disableDirectConnection)
    val isDirectConnectionDisabled: StateFlow<Boolean> = _isDirectConnectionDisabled.asStateFlow()

    val isBanditAvailable =
        flow {
            val preferenceProvider = StandardPreferenceSingleton.getInstance(getApplication())
            emit(StandardPreferenceKeys.IS_BANDIT_AVAILABLE.getValue(preferenceProvider))
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(ANDROID_STATE_FLOW_TIMEOUT.inWholeMilliseconds),
            initialValue = false
        )

    val preferredLogo =
        flow {
            val preferenceProvider = StandardPreferenceSingleton.getInstance(getApplication())
            emitAll(
                StandardPreferenceKeys.PREFERRED_LOGO
                    .observe(preferenceProvider)
                    .map {
                        AvailableLogo.getAvailableLogo(it.toIntOrNull())
                    }
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(ANDROID_STATE_FLOW_TIMEOUT.inWholeMilliseconds),
            AvailableLogo.DEFAULT
        )

    val appThemeVariant: StateFlow<AppThemeVariant> =
        flow {
            val prefs = StandardPreferenceSingleton.getInstance(getApplication())
            emitAll(
                combine(
                    StandardPreferenceKeys.APP_THEME_VARIANT.observe(prefs),
                    getApplication<Application>().systemNightMode(),
                    AppThemeVariant::resolve,
                ),
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(ANDROID_STATE_FLOW_TIMEOUT.inWholeMilliseconds),
            AppThemeVariant.resolve(null, getApplication<Application>().isSystemInNightMode()),
        )

    /** The stored choice; null is System. */
    val themeSelection: StateFlow<AppThemeVariant?> =
        flow {
            val prefs = StandardPreferenceSingleton.getInstance(getApplication())
            emitAll(StandardPreferenceKeys.APP_THEME_VARIANT.observe(prefs).map(AppThemeVariant::fromStorage))
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(ANDROID_STATE_FLOW_TIMEOUT.inWholeMilliseconds),
            null,
        )

    val defaultHomeTabSelection: StateFlow<DefaultHomeTab> =
        flow {
            val prefs = StandardPreferenceSingleton.getInstance(getApplication())
            emitAll(
                StandardPreferenceKeys.APP_DEFAULT_HOME_TAB
                    .observe(prefs)
                    .map(DefaultHomeTab::fromStorage),
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(ANDROID_STATE_FLOW_TIMEOUT.inWholeMilliseconds),
            DefaultHomeTab.Chat,
        )

    private fun booleanStateFlow(default: BooleanPreferenceDefault): StateFlow<Boolean?> =
        flow<Boolean?> {
            val preferenceProvider = StandardPreferenceSingleton.getInstance(getApplication())
            emitAll(default.observe(preferenceProvider))
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(ANDROID_STATE_FLOW_TIMEOUT.inWholeMilliseconds), null)

    fun setBackgroundSyncEnabled(enabled: Boolean) {
        setBooleanPreference(StandardPreferenceKeys.IS_BACKGROUND_SYNC_ENABLED, enabled)
    }

    fun setKeepScreenOnWhileSyncing(enabled: Boolean) {
        setBooleanPreference(StandardPreferenceKeys.IS_KEEP_SCREEN_ON_DURING_SYNC, enabled)
    }

    fun setSoundsEnabled(enabled: Boolean) {
        setBooleanPreference(StandardPreferenceKeys.SOUNDS_ENABLED, enabled)
    }

    fun setUnifomrV4Enabled(enabled: Boolean) {
        DarkfiChatPreferences(getApplication()).unifomrV4Enabled = enabled
        // Apply immediately to the live wallet handle when open.
        viewModelScope.launch {
            AppWalletCoordinator
                .get(getApplication())
                .synchronizer.value
                ?.setUnifomrV4Enabled(enabled)
        }
    }

    fun setDirectConnectionDisabled(disabled: Boolean) {
        val app = getApplication<Application>()
        val chatPrefs = DarkfiChatPreferences(app)
        val wasDirectOrSession =
            com.nighthawkapps.lib.android.sdk.net.SessionTransport
                .effective(chatPrefs) ==
                com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork.Direct
        chatPrefs.disableDirectConnection = disabled
        setBooleanPreference(StandardPreferenceKeys.IS_DIRECT_CONNECTION_DISABLED, disabled)
        com.nighthawkapps.lib.android.sdk.net.TransportNative
            .setDirectDisabled(disabled)
        _isDirectConnectionDisabled.value = disabled
        if (disabled && wasDirectOrSession) {
            com.nighthawkapps.lib.android.sdk.nym.AppNymCoordinator.applyPrivacyNetworkAsync(
                app,
                com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork.Nym,
                AppWalletCoordinator.get(app),
            )
        }
    }

    fun setBanditStatus(enabled: Boolean) {
        viewModelScope.launch {
            val prefs = StandardPreferenceSingleton.getInstance(getApplication())
            val wasEnabled =
                mutex.withLock {
                    StandardPreferenceKeys.IS_BANDIT_AVAILABLE.getValue(prefs)
                }
            // Wallet opens call this with the current flag. Only a real
            // Bandit -> off transition restores the default logo and theme (System).
            if (wasEnabled == enabled) return@launch
            setBooleanPreference(StandardPreferenceKeys.IS_BANDIT_AVAILABLE, enabled)
            if (wasEnabled && !enabled) {
                setPreferredLogo(availableLogo = AvailableLogo.DEFAULT)
                setAppThemeVariant(null)
            }
        }
    }

    /** Null selects System. */
    fun setAppThemeVariant(variant: AppThemeVariant?) {
        viewModelScope.launch {
            val prefs = StandardPreferenceSingleton.getInstance(getApplication())
            mutex.withLock {
                val stored = variant?.let(AppThemeVariant::storageValue).orEmpty()
                StandardPreferenceKeys.APP_THEME_VARIANT.putValue(prefs, stored)
            }
        }
    }

    fun setDefaultHomeTab(tab: DefaultHomeTab) {
        viewModelScope.launch {
            val prefs = StandardPreferenceSingleton.getInstance(getApplication())
            mutex.withLock {
                StandardPreferenceKeys.APP_DEFAULT_HOME_TAB.putValue(prefs, tab.storageValue)
            }
        }
    }

    fun setPreferredLogo(availableLogo: AvailableLogo) {
        // save preference to local db
        viewModelScope.launch {
            val prefs = StandardPreferenceSingleton.getInstance(getApplication())
            mutex.withLock {
                StandardPreferenceKeys.PREFERRED_LOGO.putValue(prefs, "${availableLogo.logoNo}")
            }
        }

        // change app logo
        try {
            val packageManager = getApplication<Application>().packageManager
            val enableClassId: Class<*>
            val disableClassId: Class<*>
            when (availableLogo) {
                AvailableLogo.DEFAULT -> {
                    enableClassId = OneLauncherAlias::class.java
                    disableClassId = TwoLauncherAlias::class.java
                }

                AvailableLogo.LEGACY -> {
                    enableClassId = TwoLauncherAlias::class.java
                    disableClassId = OneLauncherAlias::class.java
                }
            }
            packageManager.setComponentEnabledSetting(
                ComponentName(getApplication(), enableClassId),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            packageManager.setComponentEnabledSetting(
                ComponentName(getApplication(), disableClassId),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        } catch (e: Exception) {
            Twig.error { "Exception in setting dynamic icons $e" }
        }
    }

    private fun setBooleanPreference(
        default: BooleanPreferenceDefault,
        newState: Boolean
    ) {
        viewModelScope.launch {
            val prefs = StandardPreferenceSingleton.getInstance(getApplication())
            mutex.withLock {
                default.putValue(prefs, newState)
            }
        }
    }
}

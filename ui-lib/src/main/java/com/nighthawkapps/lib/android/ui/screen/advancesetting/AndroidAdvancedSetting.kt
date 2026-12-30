package com.nighthawkapps.lib.android.ui.screen.advancesetting

import android.app.ActivityManager
import android.content.Context.ACTIVITY_SERVICE
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nighthawkapps.lib.android.ui.MainActivity
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.showMessage
import com.nighthawkapps.lib.android.ui.screen.advancesetting.model.AvailableLogo
import com.nighthawkapps.lib.android.ui.screen.advancesetting.view.AdvanceSetting
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.WalletViewModel
import com.nighthawkapps.lib.android.ui.screen.settings.viewmodel.SettingsViewModel
import kotlinx.collections.immutable.toPersistentList

@Composable
internal fun MainActivity.AndroidAdvancedSetting(onBack: () -> Unit) {
    WrapAdvanceSetting(activity = this, onBack = onBack)
}

@Composable
internal fun WrapAdvanceSetting(
    activity: ComponentActivity,
    onBack: () -> Unit
) {
    val walletViewModel by activity.viewModels<WalletViewModel>()
    val settingsViewModel = viewModel<SettingsViewModel>()
    val isScreenOnEnabled = settingsViewModel.isKeepScreenOnWhileSyncing.collectAsStateWithLifecycle().value
    val soundsEnabled = settingsViewModel.soundsEnabled.collectAsStateWithLifecycle().value
    val isUnifomrV4Enabled = settingsViewModel.isUnifomrV4Enabled.collectAsStateWithLifecycle().value
    val isDirectConnectionDisabled = settingsViewModel.isDirectConnectionDisabled.collectAsStateWithLifecycle().value
    val isBanditAvailable = settingsViewModel.isBanditAvailable.collectAsStateWithLifecycle().value
    val preferredLogo = settingsViewModel.preferredLogo.collectAsStateWithLifecycle().value
    AdvanceSetting(
        isScreenOnEnabled = isScreenOnEnabled,
        soundsEnabled = soundsEnabled,
        isUnifomrV4Enabled = isUnifomrV4Enabled,
        isDirectConnectionDisabled = isDirectConnectionDisabled,
        isBanditAvailable = isBanditAvailable,
        preferredLogo = preferredLogo,
        allAvailableLogo = AvailableLogo.entries.toPersistentList(),
        onScreenOnEnabledChanged =
            settingsViewModel::setKeepScreenOnWhileSyncing,
        onSoundsEnabledChange = settingsViewModel::setSoundsEnabled,
        onUnifomrV4EnabledChange = settingsViewModel::setUnifomrV4Enabled,
        onDirectConnectionDisabledChange = settingsViewModel::setDirectConnectionDisabled,
        onBack = onBack,
        onNukeWallet = {
            (activity.getSystemService(ACTIVITY_SERVICE) as ActivityManager)
                .clearApplicationUserData()
        },
        onLogoPreferenceChanged = settingsViewModel::setPreferredLogo,
        onRescan = {
            walletViewModel.rescanBlockchain()
            activity.showMessage(activity.getString(R.string.dialog_rescan_initiated_title))
        },
    )
}

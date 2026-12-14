package com.nighthawkapps.lib.android.ui.screen.display

import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nighthawkapps.lib.android.ui.MainActivity
import com.nighthawkapps.lib.android.ui.screen.display.view.DisplaySettings
import com.nighthawkapps.lib.android.ui.screen.fiatcurrency.model.FiatCurrency
import com.nighthawkapps.lib.android.ui.screen.fiatcurrency.viewmodel.FiatCurrencyViewModel
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.HomeViewModel
import com.nighthawkapps.lib.android.ui.screen.settings.viewmodel.SettingsViewModel

@Composable
internal fun MainActivity.AndroidDisplaySettings(onBack: () -> Unit) {
    WrapDisplaySettings(activity = this, onBack = onBack)
}

@Composable
internal fun WrapDisplaySettings(
    activity: ComponentActivity,
    onBack: () -> Unit,
    settingsViewModel: SettingsViewModel = viewModel(),
    fiatCurrencyViewModel: FiatCurrencyViewModel = viewModel(),
) {
    val homeViewModel by activity.viewModels<HomeViewModel>()
    val themeVariant by settingsViewModel.themeSelection.collectAsStateWithLifecycle()
    val defaultHomeTab by settingsViewModel.defaultHomeTabSelection.collectAsStateWithLifecycle()
    val preferredFiatCurrency by fiatCurrencyViewModel.preferredFiatCurrency.collectAsStateWithLifecycle()

    DisplaySettings(
        themeVariant = themeVariant,
        defaultHomeTab = defaultHomeTab,
        preferredFiatCurrency = preferredFiatCurrency,
        onBack = onBack,
        onThemeVariantChange = settingsViewModel::setAppThemeVariant,
        onDefaultHomeTabChange = settingsViewModel::setDefaultHomeTab,
        onPreferredFiatCurrencyChange = { selected ->
            fiatCurrencyViewModel.updateFiatCurrency(selected)
            if (selected != FiatCurrency.OFF) {
                homeViewModel.refreshSpotPrice(selected.serverUrl)
            }
        },
    )
}

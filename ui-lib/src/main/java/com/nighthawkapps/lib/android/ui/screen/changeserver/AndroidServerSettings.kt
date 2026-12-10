package com.nighthawkapps.lib.android.ui.screen.changeserver

import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nighthawkapps.lib.android.ui.MainActivity
import com.nighthawkapps.lib.android.ui.screen.changeserver.view.ServerSettingsSection
import com.nighthawkapps.lib.android.ui.screen.changeserver.viewmodel.ChangeServerViewModel
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.WalletViewModel
import kotlinx.coroutines.launch

/** The Server section at the top of Settings → Network. */
@Composable
internal fun MainActivity.AndroidServerSettings(changeServerViewModel: ChangeServerViewModel = viewModel()) {
    val walletViewModel by viewModels<WalletViewModel>()
    val selectedPreset by changeServerViewModel.selectedPreset.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    ServerSettingsSection(
        presetOptionList = changeServerViewModel.presetOptions(),
        selectedPreset = selectedPreset,
        onPresetSelect = { preset ->
            if (preset == null) return@ServerSettingsSection
            scope.launch {
                changeServerViewModel.updateSelectedPreset(preset)
                walletViewModel.updateDarkfiEndpoint(preset.endpoint)
            }
        },
    )
}

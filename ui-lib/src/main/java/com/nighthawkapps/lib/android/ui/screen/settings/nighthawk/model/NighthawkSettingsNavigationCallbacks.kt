package com.nighthawkapps.lib.android.ui.screen.settings.nighthawk.model

data class NighthawkSettingsNavigationCallbacks(
    val onSyncNotifications: () -> Unit,
    val onDisplaySettings: () -> Unit,
    val onChatSettings: () -> Unit,
    val onSecurity: () -> Unit,
    val onBackupWallet: () -> Unit,
    val onTorNetworkSettings: () -> Unit,
    val onAdvancedSetting: () -> Unit,
    val onAbout: () -> Unit,
)

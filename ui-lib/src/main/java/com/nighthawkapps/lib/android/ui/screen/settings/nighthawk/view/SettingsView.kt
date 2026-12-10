package com.nighthawkapps.lib.android.ui.screen.settings.nighthawk.view

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.AlertDialog
import com.nighthawkapps.lib.android.ui.common.SettingsListItem
import com.nighthawkapps.lib.android.ui.common.VersionInfo
import com.nighthawkapps.lib.android.ui.design.component.TitleMedium
import com.nighthawkapps.lib.android.ui.design.theme.LocalCyberpunkChrome
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.fixture.VersionInfoFixture
import com.nighthawkapps.lib.android.ui.screen.settings.nighthawk.model.NighthawkSettingsNavigationCallbacks
import com.nighthawkapps.lib.android.ui.screen.settings.nighthawk.share.ShareAppDialog

@Preview
@Composable
fun SettingsPreview() {
    WalletTheme(darkTheme = false) {
        Surface {
            SettingsView(
                versionInfo = VersionInfoFixture.new(),
                navigation =
                    NighthawkSettingsNavigationCallbacks(
                        onSyncNotifications = {},
                        onDisplaySettings = {},
                        onChatSettings = {},
                        onSecurity = {},
                        onBackupWallet = {},
                        onTorNetworkSettings = {},
                        onAdvancedSetting = {},
                        onAbout = {},
                    ),
            )
        }
    }
}

/**
 * Settings list, in order: sync notifications, display, chat, security, backup, network,
 * advanced, share, about.
 */
@Composable
fun SettingsView(
    versionInfo: VersionInfo,
    navigation: NighthawkSettingsNavigationCallbacks,
) {
    var showSeedBackUpDialog by remember { mutableStateOf(false) }
    var showShareAppDialog by remember { mutableStateOf(false) }

    val margin = dimensionResource(id = R.dimen.screen_standard_margin)
    val wordmarkClearance =
        if (LocalCyberpunkChrome.current) {
            dimensionResource(id = R.dimen.wallpaper_wordmark_clearance)
        } else {
            0.dp
        }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = margin,
                    end = margin,
                    bottom = margin,
                    top = margin + wordmarkClearance,
                ),
    ) {
        TitleMedium(text = stringResource(id = R.string.ns_settings).uppercase())
        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(
            modifier = Modifier.fillMaxWidth(),
            thickness = 1.dp,
            color = WalletTheme.colors.divider,
        )
        SettingsHubUpperRows(navigation = navigation)
        SettingsHubLowerRows(
            versionInfo = versionInfo,
            navigation = navigation,
            onBackupTap = { showSeedBackUpDialog = true },
            onShareAppTap = { showShareAppDialog = true },
        )
        if (showShareAppDialog) {
            ShareAppDialog(onDismiss = { showShareAppDialog = false })
        }
        if (showSeedBackUpDialog) {
            AlertDialog(
                title = stringResource(id = R.string.ns_back_up_seed_dialog_title),
                desc = stringResource(id = R.string.ns_back_up_seed_dialog_body),
                confirmText = stringResource(id = R.string.ns_back_up_seed_dialog_positive),
                dismissText = stringResource(id = R.string.ns_cancel),
                onConfirm = {
                    showSeedBackUpDialog = false
                    navigation.onBackupWallet()
                },
                onDismiss = { showSeedBackUpDialog = false },
            )
        }
    }
}

@Composable
private fun SettingsHubRow(
    @DrawableRes iconRes: Int,
    title: String,
    desc: String,
    onClick: () -> Unit,
) {
    SettingsListItem(
        iconRes = iconRes,
        title = title,
        desc = desc,
        modifier =
            Modifier
                .heightIn(min = dimensionResource(id = R.dimen.setting_list_item_min_height))
                .clickable { onClick() },
    )
}

@Composable
private fun SettingsHubUpperRows(navigation: NighthawkSettingsNavigationCallbacks) {
    Column {
        SettingsHubRow(
            iconRes = R.drawable.ic_icon_bell,
            title = stringResource(id = R.string.ns_sync_notifications),
            desc = stringResource(id = R.string.ns_sync_notifications_text),
            onClick = navigation.onSyncNotifications,
        )
        SettingsHubRow(
            iconRes = R.drawable.ic_icon_display,
            title = stringResource(id = R.string.ns_display_settings_row_title),
            desc = stringResource(id = R.string.ns_display_settings_row_desc),
            onClick = navigation.onDisplaySettings,
        )
        SettingsHubRow(
            iconRes = R.drawable.ic_icon_chat,
            title = stringResource(id = R.string.ns_chat_settings_row_title),
            desc = stringResource(id = R.string.ns_chat_settings_row_desc),
            onClick = navigation.onChatSettings,
        )
        SettingsHubRow(
            iconRes = R.drawable.ic_icon_security,
            title = stringResource(id = R.string.ns_security),
            desc = stringResource(id = R.string.ns_security_text),
            onClick = navigation.onSecurity,
        )
    }
}

@Composable
private fun SettingsHubLowerRows(
    versionInfo: VersionInfo,
    navigation: NighthawkSettingsNavigationCallbacks,
    onBackupTap: () -> Unit,
    onShareAppTap: () -> Unit,
) {
    Column {
        SettingsHubRow(
            iconRes = R.drawable.ic_icon_backup,
            title = stringResource(id = R.string.ns_backup_wallet),
            desc = stringResource(id = R.string.ns_backup_wallet_text),
            onClick = onBackupTap,
        )
        SettingsHubRow(
            iconRes = R.drawable.ic_icon_external_services,
            title = stringResource(id = R.string.ns_tor_network_settings_row_title),
            desc = stringResource(id = R.string.ns_tor_network_settings_row_desc),
            onClick = navigation.onTorNetworkSettings,
        )
        SettingsHubRow(
            iconRes = R.drawable.ic_icon_settings,
            title = stringResource(id = R.string.advanced),
            desc = stringResource(id = R.string.advanced_msg),
            onClick = navigation.onAdvancedSetting,
        )
        SettingsHubRow(
            iconRes = R.drawable.ic_icon_transfer,
            title = stringResource(id = R.string.ns_share_app_row_title),
            desc = stringResource(id = R.string.ns_share_app_row_desc),
            onClick = onShareAppTap,
        )
        SettingsHubRow(
            iconRes = R.drawable.ic_icon_about,
            title = stringResource(id = R.string.ns_about),
            desc = stringResource(id = R.string.ns_about_text, versionInfo.versionName),
            onClick = navigation.onAbout,
        )
    }
}

package com.nighthawkapps.lib.android.ui.screen.advancesetting.view

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.AlertDialog
import com.nighthawkapps.lib.android.ui.design.component.BodyMedium
import com.nighthawkapps.lib.android.ui.design.component.DangerousButton
import com.nighthawkapps.lib.android.ui.design.component.NighthawkTopBar
import com.nighthawkapps.lib.android.ui.design.component.NighthawkTopBarLeading
import com.nighthawkapps.lib.android.ui.design.component.RadioButton
import com.nighthawkapps.lib.android.ui.design.component.SecondaryButton
import com.nighthawkapps.lib.android.ui.design.component.Switch
import com.nighthawkapps.lib.android.ui.design.component.TitleMedium
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.screen.advancesetting.model.AvailableLogo
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.toPersistentList

@Preview
@Composable
fun AdvanceSettingPreview() {
    WalletTheme(darkTheme = true) {
        Surface {
            AdvanceSetting(
                isScreenOnEnabled = true,
                soundsEnabled = true,
                isUnifomrV4Enabled = false,
                isBanditAvailable = true,
                preferredLogo = null,
                allAvailableLogo = AvailableLogo.entries.toPersistentList(),
                onScreenOnEnabledChanged = {},
                onSoundsEnabledChange = {},
                onUnifomrV4EnabledChange = {},
                onBack = {},
                onNukeWallet = {},
                onLogoPreferenceChanged = {},
                onRescan = {},
            )
        }
    }
}

@Composable
fun AdvanceSetting(
    isScreenOnEnabled: Boolean?,
    soundsEnabled: Boolean?,
    isUnifomrV4Enabled: Boolean,
    isBanditAvailable: Boolean,
    preferredLogo: AvailableLogo?,
    allAvailableLogo: PersistentList<AvailableLogo>,
    onScreenOnEnabledChanged: (isEnabled: Boolean) -> Unit,
    onSoundsEnabledChange: (isEnabled: Boolean) -> Unit,
    onUnifomrV4EnabledChange: (isEnabled: Boolean) -> Unit,
    onBack: () -> Unit,
    onNukeWallet: () -> Unit,
    onLogoPreferenceChanged: (availableLogo: AvailableLogo) -> Unit,
    onRescan: () -> Unit,
    isDirectConnectionDisabled: Boolean = false,
    onDirectConnectionDisabledChange: (disabled: Boolean) -> Unit = {},
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = WalletTheme.dimens.spacingDefault)
                .padding(vertical = dimensionResource(id = R.dimen.screen_standard_margin))
    ) {
        var showNukeWalletDialog by remember {
            mutableStateOf(false)
        }
        var showDisableDirectDialog by remember {
            mutableStateOf(false)
        }
        var showRescanDialog by remember {
            mutableStateOf(false)
        }
        NighthawkTopBar(
            onLeadingClick = onBack,
            leading = NighthawkTopBarLeading.Back,
            title = stringResource(id = R.string.advanced),
        )
        Spacer(modifier = Modifier.height(16.dp))
        TitleMedium(
            text = stringResource(id = R.string.keep_screen_on),
            color =
                WalletTheme.colors.secondaryTitleText
        )
        Spacer(modifier = Modifier.height(24.dp))
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BodyMedium(
                text = stringResource(id = R.string.keep_screen_on_detail_msg),
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = isScreenOnEnabled ?: false,
                onCheckedChange = { onScreenOnEnabledChanged(it) },
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
        TitleMedium(
            text = stringResource(id = R.string.sounds_title),
            color = WalletTheme.colors.secondaryTitleText,
        )
        Spacer(modifier = Modifier.height(24.dp))
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BodyMedium(
                text = stringResource(id = R.string.sounds_detail),
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = soundsEnabled ?: true,
                onCheckedChange = { onSoundsEnabledChange(it) },
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
        TitleMedium(
            text = stringResource(id = R.string.unifomr_v4_title),
            color =
                WalletTheme.colors.secondaryTitleText
        )
        Spacer(modifier = Modifier.height(24.dp))
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BodyMedium(
                text = stringResource(id = R.string.unifomr_v4_detail_msg),
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = isUnifomrV4Enabled,
                onCheckedChange = { onUnifomrV4EnabledChange(it) },
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
        TitleMedium(
            text = stringResource(id = R.string.disable_direct_connection_title),
            color = WalletTheme.colors.secondaryTitleText,
        )
        Spacer(modifier = Modifier.height(24.dp))
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BodyMedium(
                text = stringResource(id = R.string.disable_direct_connection_detail_msg),
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = isDirectConnectionDisabled,
                onCheckedChange = { checked ->
                    if (checked) {
                        showDisableDirectDialog = true
                    } else {
                        onDirectConnectionDisabledChange(false)
                    }
                },
            )
        }

        if (isBanditAvailable) {
            Spacer(modifier = Modifier.height(24.dp))
            TitleMedium(
                text = stringResource(id = R.string.app_icon),
                color =
                    WalletTheme.colors.secondaryTitleText
            )

            allAvailableLogo.forEach { logo ->
                val isSelected = logo == preferredLogo
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = isSelected,
                                onClick = { onLogoPreferenceChanged(logo) },
                                role = Role.RadioButton,
                            ).padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = isSelected,
                        onClick = null,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Image(
                        imageVector = ImageVector.vectorResource(id = logo.logoId),
                        contentDescription = null,
                        modifier =
                            Modifier
                                .size(40.dp)
                                .background(color = Color.Black, shape = RoundedCornerShape(4.dp))
                                .border(
                                    width = 1.dp,
                                    color = Color.White,
                                    shape = RoundedCornerShape(4.dp)
                                ).padding(vertical = 3.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    BodyMedium(text = stringResource(id = logo.nameId))
                }
            }
        }

        RescanWalletSection(onRescanTap = { showRescanDialog = true })

        Spacer(modifier = Modifier.height(24.dp))
        TitleMedium(
            text = stringResource(id = R.string.delete_wallet),
            color =
                WalletTheme.colors.secondaryTitleText
        )
        Spacer(modifier = Modifier.height(12.dp))
        BodyMedium(
            text = stringResource(id = R.string.nuke_wallet_caution),
            color = WalletTheme.colors.dangerous
        )
        Spacer(modifier = Modifier.height(8.dp))
        DangerousButton(
            onClick = { showNukeWalletDialog = true },
            text = stringResource(id = R.string.delete_wallet).uppercase(),
            modifier =
                Modifier
                    .align(Alignment.Start)
                    .sizeIn(
                        minWidth = dimensionResource(id = R.dimen.button_min_width),
                        minHeight = dimensionResource(id = R.dimen.button_height)
                    ),
        )

        if (showDisableDirectDialog) {
            AlertDialog(
                title = stringResource(id = R.string.disable_direct_connection_title),
                desc = stringResource(id = R.string.disable_direct_connection_confirm_msg),
                confirmText = stringResource(id = R.string.disable_direct_connection_confirm_btn),
                dismissText = stringResource(id = R.string.ns_cancel),
                onConfirm = {
                    showDisableDirectDialog = false
                    onDirectConnectionDisabledChange(true)
                },
                onDismiss = {
                    showDisableDirectDialog = false
                },
            )
        }

        if (showRescanDialog) {
            AlertDialog(
                title = stringResource(id = R.string.dialog_rescan_wallet_title),
                desc = stringResource(id = R.string.dialog_rescan_wallet_message),
                confirmText = stringResource(id = R.string.ns_rescan_wallet).uppercase(),
                dismissText = stringResource(id = R.string.ns_cancel).uppercase(),
                onConfirm = {
                    showRescanDialog = false
                    onRescan()
                },
                onDismiss = { showRescanDialog = false },
                onDismissRequest = { showRescanDialog = false },
            )
        }

        if (showNukeWalletDialog) {
            AlertDialog(
                title = stringResource(id = R.string.are_you_sure),
                desc = stringResource(id = R.string.nuke_wallet_dialog_msg),
                confirmText = stringResource(id = R.string.delete_wallet),
                dismissText = stringResource(id = R.string.ns_cancel),
                onConfirm = {
                    onNukeWallet()
                    showNukeWalletDialog = false
                },
                onDismiss = {
                    showNukeWalletDialog = false
                }
            )
        }
    }
}

@Composable
private fun RescanWalletSection(onRescanTap: () -> Unit) {
    Column {
        Spacer(modifier = Modifier.height(24.dp))
        TitleMedium(
            text = stringResource(id = R.string.ns_rescan_wallet),
            color = WalletTheme.colors.secondaryTitleText,
        )
        Spacer(modifier = Modifier.height(12.dp))
        BodyMedium(text = stringResource(id = R.string.ns_rescan_wallet_text))
        Spacer(modifier = Modifier.height(8.dp))
        SecondaryButton(
            onClick = onRescanTap,
            text = stringResource(id = R.string.ns_rescan_wallet).uppercase(),
            modifier =
                Modifier.sizeIn(
                    minWidth = dimensionResource(id = R.dimen.button_min_width),
                    minHeight = dimensionResource(id = R.dimen.button_height),
                ),
        )
    }
}

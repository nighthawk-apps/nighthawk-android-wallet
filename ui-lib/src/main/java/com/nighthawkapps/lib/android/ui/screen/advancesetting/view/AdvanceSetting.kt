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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import com.nighthawkapps.lib.android.ui.design.component.BodySmall
import com.nighthawkapps.lib.android.ui.design.component.DangerousButton
import com.nighthawkapps.lib.android.ui.design.component.NighthawkTopBar
import com.nighthawkapps.lib.android.ui.design.component.NighthawkTopBarLeading
import com.nighthawkapps.lib.android.ui.design.component.TitleMedium
import com.nighthawkapps.lib.android.ui.design.theme.AppThemeVariant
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
                isStrictOmrOnly = false,
                isBanditAvailable = true,
                themeVariant = null,
                preferredLogo = null,
                allAvailableLogo = AvailableLogo.entries.toPersistentList(),
                onScreenOnEnabledChanged = {},
                onSoundsEnabledChanged = {},
                onStrictOmrOnlyChanged = {},
                onBack = {},
                onNukeWallet = {},
                onLogoPreferenceChanged = {},
                onThemeVariantChanged = {}
            )
        }
    }
}

@Composable
fun AdvanceSetting(
    isScreenOnEnabled: Boolean?,
    soundsEnabled: Boolean?,
    isStrictOmrOnly: Boolean,
    isBanditAvailable: Boolean,
    preferredLogo: AvailableLogo?,
    themeVariant: AppThemeVariant?,
    allAvailableLogo: PersistentList<AvailableLogo>,
    onScreenOnEnabledChanged: (isEnabled: Boolean) -> Unit,
    onSoundsEnabledChanged: (isEnabled: Boolean) -> Unit,
    onStrictOmrOnlyChanged: (isEnabled: Boolean) -> Unit,
    onBack: () -> Unit,
    onNukeWallet: () -> Unit,
    onLogoPreferenceChanged: (availableLogo: AvailableLogo) -> Unit,
    onThemeVariantChanged: (AppThemeVariant?) -> Unit,
    isDirectConnectionDisabled: Boolean = false,
    onDirectConnectionDisabledChanged: (disabled: Boolean) -> Unit = {},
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
                onCheckedChange = { onSoundsEnabledChanged(it) },
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
        TitleMedium(
            text = stringResource(id = R.string.strict_omr_only),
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
                text = stringResource(id = R.string.strict_omr_only_detail_msg),
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = isStrictOmrOnly,
                onCheckedChange = { onStrictOmrOnlyChanged(it) },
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
                        onDirectConnectionDisabledChanged(false)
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

        Spacer(modifier = Modifier.height(24.dp))
        TitleMedium(
            text = stringResource(id = R.string.theme_section_title),
            color =
                WalletTheme.colors.secondaryTitleText
        )
        Spacer(modifier = Modifier.height(12.dp))
        ThemeVariantRow(
            label = stringResource(id = R.string.theme_variant_system),
            detail = stringResource(id = R.string.theme_variant_system_detail),
            selected = themeVariant == null,
            onClick = { onThemeVariantChanged(null) },
        )
        ThemeVariantRow(
            label = stringResource(id = R.string.theme_variant_stealth),
            detail = stringResource(id = R.string.theme_variant_stealth_detail),
            selected = themeVariant == AppThemeVariant.STEALTH_DEFAULT,
            onClick = { onThemeVariantChanged(AppThemeVariant.STEALTH_DEFAULT) },
        )
        ThemeVariantRow(
            label = stringResource(id = R.string.theme_variant_light),
            detail = stringResource(id = R.string.theme_variant_light_detail),
            selected = themeVariant == AppThemeVariant.LIGHT,
            onClick = { onThemeVariantChanged(AppThemeVariant.LIGHT) },
        )
        ThemeVariantRow(
            label = stringResource(id = R.string.theme_variant_paper),
            detail = stringResource(id = R.string.theme_variant_paper_detail),
            selected = themeVariant == AppThemeVariant.PAPER,
            onClick = { onThemeVariantChanged(AppThemeVariant.PAPER) },
        )
        ThemeVariantRow(
            label = stringResource(id = R.string.theme_variant_midnight),
            detail = stringResource(id = R.string.theme_variant_midnight_detail),
            selected = themeVariant == AppThemeVariant.MIDNIGHT,
            onClick = { onThemeVariantChanged(AppThemeVariant.MIDNIGHT) },
        )
        ThemeVariantRow(
            label = stringResource(id = R.string.theme_variant_cyberpunk),
            detail = stringResource(id = R.string.theme_variant_cyberpunk_detail),
            selected = themeVariant == AppThemeVariant.CYBERPUNK,
            onClick = { onThemeVariantChanged(AppThemeVariant.CYBERPUNK) },
        )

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
                    onDirectConnectionDisabledChanged(true)
                },
                onDismiss = {
                    showDisableDirectDialog = false
                },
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
private fun ThemeVariantRow(
    label: String,
    detail: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .selectable(
                    selected = selected,
                    onClick = onClick,
                    role = Role.RadioButton,
                ).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            BodyMedium(text = label)
            BodySmall(text = detail)
        }
    }
}

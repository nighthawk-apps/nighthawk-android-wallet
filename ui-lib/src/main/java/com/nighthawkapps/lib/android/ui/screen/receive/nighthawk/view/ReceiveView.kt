@file:Suppress("LongMethod")

package com.nighthawkapps.lib.android.ui.screen.receive.nighthawk.view

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.SettingsListItem
import com.nighthawkapps.lib.android.ui.design.component.BodyMedium
import com.nighthawkapps.lib.android.ui.design.component.NighthawkTopBar
import com.nighthawkapps.lib.android.ui.design.component.NighthawkTopBarLeading
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme

@Preview
@Composable
fun ReceiveViewPreview() {
    WalletTheme(darkTheme = false) {
        Surface {
            ReceiveView(
                onBack = {},
                onCopyPrivateAddress = {},
                onShowQrCode = {},
                onGenerateNewAddress = {},
            )
        }
    }
}

@Composable
fun ReceiveView(
    onBack: () -> Unit,
    onShowQrCode: () -> Unit,
    onCopyPrivateAddress: () -> Unit,
    onGenerateNewAddress: () -> Unit = {},
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(horizontal = WalletTheme.dimens.spacingDefault)
                .padding(vertical = dimensionResource(id = R.dimen.screen_standard_margin))
    ) {
        NighthawkTopBar(
            onLeadingClick = onBack,
            leading = NighthawkTopBarLeading.Back,
            title = null,
            leadingContentDescription = stringResource(R.string.receive_back_content_description),
        )
        Spacer(modifier = Modifier.height(16.dp))
        BodyMedium(
            text = stringResource(id = R.string.ns_send_and_receive_drk),
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.CenterHorizontally),
            color = WalletTheme.colors.secondaryTitleText
        )
        Spacer(modifier = Modifier.height(32.dp))
        BodyMedium(
            text = stringResource(id = R.string.ns_receive_money_securely),
            color = WalletTheme.colors.secondaryTitleText
        )
        Spacer(modifier = Modifier.height(12.dp))
        SettingsListItem(
            iconRes = R.drawable.ic_icon_scan_qr,
            title = stringResource(id = R.string.ns_show_qr_code),
            desc = stringResource(id = R.string.ns_show_qr_code_text),
            modifier =
                Modifier
                    .heightIn(min = dimensionResource(id = R.dimen.setting_list_item_min_height))
                    .clickable { onShowQrCode() }
        )
        SettingsListItem(
            iconRes = R.drawable.ic_content_copy,
            title = stringResource(id = R.string.ns_copy_private_address),
            desc = stringResource(id = R.string.ns_copy_private_address_text),
            modifier =
                Modifier
                    .heightIn(min = dimensionResource(id = R.dimen.setting_list_item_min_height))
                    .clickable { onCopyPrivateAddress() }
        )
        SettingsListItem(
            iconRes = R.drawable.ic_icon_scan_qr,
            title = stringResource(id = R.string.ns_generate_new_address),
            desc = stringResource(id = R.string.ns_generate_new_address_text),
            modifier =
                Modifier
                    .heightIn(min = dimensionResource(id = R.dimen.setting_list_item_min_height))
                    .clickable { onGenerateNewAddress() }
        )
    }
}

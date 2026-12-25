package com.nighthawkapps.lib.android.ui.screen.display.view

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.component.BodyMedium
import com.nighthawkapps.lib.android.ui.design.component.BodySmall
import com.nighthawkapps.lib.android.ui.design.component.HorizontalDivider
import com.nighthawkapps.lib.android.ui.design.component.NighthawkTopBar
import com.nighthawkapps.lib.android.ui.design.component.NighthawkTopBarLeading
import com.nighthawkapps.lib.android.ui.design.component.RadioButton
import com.nighthawkapps.lib.android.ui.design.component.TitleMedium
import com.nighthawkapps.lib.android.ui.design.theme.AppThemeVariant
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.screen.fiatcurrency.model.FiatCurrency
import com.nighthawkapps.lib.android.ui.screen.navigation.DefaultHomeTab
import com.nighthawkapps.lib.android.ui.sketch.ThemeSwatch

@Preview
@Composable
private fun DisplaySettingsPreview() {
    WalletTheme(darkTheme = true) {
        Surface {
            DisplaySettings(
                themeVariant = null,
                defaultHomeTab = DefaultHomeTab.Chat,
                preferredFiatCurrency = FiatCurrency.OFF,
                onBack = {},
                onThemeVariantChange = {},
                onDefaultHomeTabChange = {},
                onPreferredFiatCurrencyChange = {},
            )
        }
    }
}

/** Settings → Display: app theme and the fiat currency shown next to balances. */
@Composable
internal fun DisplaySettings(
    themeVariant: AppThemeVariant?,
    defaultHomeTab: DefaultHomeTab,
    preferredFiatCurrency: FiatCurrency,
    onBack: () -> Unit,
    onThemeVariantChange: (AppThemeVariant?) -> Unit,
    onDefaultHomeTabChange: (DefaultHomeTab) -> Unit,
    onPreferredFiatCurrencyChange: (FiatCurrency) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = WalletTheme.dimens.spacingDefault)
                .padding(vertical = dimensionResource(id = R.dimen.screen_standard_margin)),
    ) {
        NighthawkTopBar(
            onLeadingClick = onBack,
            leading = NighthawkTopBarLeading.Back,
            title = stringResource(id = R.string.ns_display_settings_screen_title),
        )
        Spacer(modifier = Modifier.height(16.dp))
        ThemeSection(selected = themeVariant, onSelect = onThemeVariantChange)
        Spacer(modifier = Modifier.height(24.dp))
        DefaultHomeTabSection(selected = defaultHomeTab, onSelect = onDefaultHomeTabChange)
        Spacer(modifier = Modifier.height(24.dp))
        HorizontalDivider()
        Spacer(modifier = Modifier.height(24.dp))
        FiatCurrencySection(selected = preferredFiatCurrency, onSelect = onPreferredFiatCurrencyChange)
    }
}

private val themeOptions: List<Triple<AppThemeVariant?, Int, Int>> =
    listOf(
        Triple(null, R.string.theme_variant_system, R.string.theme_variant_system_detail),
        Triple(AppThemeVariant.STEALTH_DEFAULT, R.string.theme_variant_stealth, R.string.theme_variant_stealth_detail),
        Triple(AppThemeVariant.LIGHT, R.string.theme_variant_light, R.string.theme_variant_light_detail),
        Triple(AppThemeVariant.PAPER, R.string.theme_variant_paper, R.string.theme_variant_paper_detail),
        Triple(AppThemeVariant.MIDNIGHT, R.string.theme_variant_midnight, R.string.theme_variant_midnight_detail),
        Triple(AppThemeVariant.CYBERPUNK, R.string.theme_variant_cyberpunk, R.string.theme_variant_cyberpunk_detail),
    )

private val defaultHomeTabOptions: List<Pair<DefaultHomeTab, Int>> =
    listOf(
        DefaultHomeTab.Wallet to R.string.default_home_tab_wallet,
        DefaultHomeTab.Chat to R.string.default_home_tab_chat,
    )

@Composable
private fun DefaultHomeTabSection(
    selected: DefaultHomeTab,
    onSelect: (DefaultHomeTab) -> Unit,
) {
    Column(modifier = Modifier.selectableGroup()) {
        TitleMedium(
            text = stringResource(id = R.string.default_home_tab_section_title),
            color = WalletTheme.colors.secondaryTitleText,
        )
        Spacer(modifier = Modifier.height(12.dp))
        defaultHomeTabOptions.forEach { (tab, label) ->
            DisplayRadioRow(
                label = stringResource(id = label),
                detail = null,
                selected = selected == tab,
                onClick = { onSelect(tab) },
            )
        }
    }
}

@Composable
private fun ThemeSection(
    selected: AppThemeVariant?,
    onSelect: (AppThemeVariant?) -> Unit,
) {
    Column(modifier = Modifier.selectableGroup()) {
        TitleMedium(
            text = stringResource(id = R.string.theme_section_title),
            color = WalletTheme.colors.secondaryTitleText,
        )
        Spacer(modifier = Modifier.height(12.dp))
        themeOptions.forEach { (variant, label, detail) ->
            DisplayRadioRow(
                label = stringResource(id = label),
                detail = stringResource(id = detail),
                selected = selected == variant,
                onClick = { onSelect(variant) },
                swatch = { ThemeSwatch(variant) },
            )
        }
    }
}

@Composable
private fun FiatCurrencySection(
    selected: FiatCurrency,
    onSelect: (FiatCurrency) -> Unit,
) {
    Column(modifier = Modifier.selectableGroup()) {
        TitleMedium(
            text = stringResource(id = R.string.ns_fiat_currency),
            color = WalletTheme.colors.secondaryTitleText,
        )
        Spacer(modifier = Modifier.height(8.dp))
        BodyMedium(text = stringResource(id = R.string.ns_fiat_currency_body))
        Spacer(modifier = Modifier.height(8.dp))
        FiatCurrency.entries.forEach { currency ->
            DisplayRadioRow(
                label = currency.currencyText,
                detail = null,
                selected = currency == selected,
                onClick = { onSelect(currency) },
            )
        }
    }
}

@Composable
private fun DisplayRadioRow(
    label: String,
    detail: String?,
    selected: Boolean,
    onClick: () -> Unit,
    swatch: @Composable () -> Unit = {},
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
                .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            BodyMedium(text = label)
            if (detail != null) {
                BodySmall(text = detail)
            }
            swatch()
        }
    }
}

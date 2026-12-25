package com.nighthawkapps.lib.android.ui.design.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.rememberMoreContrast
import com.nighthawkapps.lib.android.ui.design.sketch.rememberSketch
import com.nighthawkapps.lib.android.ui.design.theme.internal.CyberpunkColorPalette
import com.nighthawkapps.lib.android.ui.design.theme.internal.CyberpunkExtendedColorPalette
import com.nighthawkapps.lib.android.ui.design.theme.internal.DarkColorPalette
import com.nighthawkapps.lib.android.ui.design.theme.internal.DarkExtendedColorPalette
import com.nighthawkapps.lib.android.ui.design.theme.internal.ExtendedTypography
import com.nighthawkapps.lib.android.ui.design.theme.internal.LightColorPalette
import com.nighthawkapps.lib.android.ui.design.theme.internal.LightExtendedColorPalette
import com.nighthawkapps.lib.android.ui.design.theme.internal.LocalExtendedColors
import com.nighthawkapps.lib.android.ui.design.theme.internal.LocalExtendedTypography
import com.nighthawkapps.lib.android.ui.design.theme.internal.MidnightColorPalette
import com.nighthawkapps.lib.android.ui.design.theme.internal.MidnightExtendedColorPalette
import com.nighthawkapps.lib.android.ui.design.theme.internal.PaperColorPalette
import com.nighthawkapps.lib.android.ui.design.theme.internal.PaperExtendedColorPalette
import com.nighthawkapps.lib.android.ui.design.theme.internal.Typography
import com.nighthawkapps.lib.android.ui.design.theme.internal.extendedTypography
import com.nighthawkapps.lib.android.ui.design.theme.internal.paperTypography

/**
 * Root Compose theme: **Stealth** (dark, default) uses moonlit neutrals + cool slate accent;
 * light mode uses the same accent family on mist neutrals; **Midnight** uses a deeper base with
 * violet accent. **Cyberpunk** is neon chalk on a blackboard and **Paper** is colored pencil on a
 * warm sheet, with a text serif: those two are drawn, see [LocalSketch].
 */
@Composable
fun WalletTheme(
    themeVariant: AppThemeVariant = AppThemeVariant.STEALTH_DEFAULT,
    content: @Composable () -> Unit
) {
    val paper = themeVariant == AppThemeVariant.PAPER
    val baseColors =
        when (themeVariant) {
            AppThemeVariant.LIGHT -> LightColorPalette
            AppThemeVariant.PAPER -> PaperColorPalette
            AppThemeVariant.STEALTH_DEFAULT -> DarkColorPalette
            AppThemeVariant.MIDNIGHT -> MidnightColorPalette
            AppThemeVariant.CYBERPUNK -> CyberpunkColorPalette
        }

    val extendedColors =
        when (themeVariant) {
            AppThemeVariant.LIGHT -> LightExtendedColorPalette
            AppThemeVariant.PAPER -> PaperExtendedColorPalette
            AppThemeVariant.STEALTH_DEFAULT -> DarkExtendedColorPalette
            AppThemeVariant.MIDNIGHT -> MidnightExtendedColorPalette
            AppThemeVariant.CYBERPUNK -> CyberpunkExtendedColorPalette
        }

    CompositionLocalProvider(
        LocalExtendedColors provides extendedColors,
        LocalExtendedTypography provides extendedTypography(paper),
        LocalSketch provides rememberSketch(themeVariant, moreContrast = rememberMoreContrast()),
    ) {
        ProvideDimens {
            MaterialTheme(
                colorScheme = baseColors,
                typography = if (paper) paperTypography() else Typography,
                content = content
            )
        }
    }
}

@Composable
fun WalletTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    WalletTheme(
        themeVariant =
            if (darkTheme) {
                AppThemeVariant.STEALTH_DEFAULT
            } else {
                AppThemeVariant.LIGHT
            },
        content = content,
    )
}

// Use with eg. WalletTheme.colors.tertiary
object WalletTheme {
    val colors: ExtendedColors
        @Composable
        get() = LocalExtendedColors.current

    val typography: ExtendedTypography
        @Composable
        get() = LocalExtendedTypography.current

    val dimens: Dimens
        @Composable
        get() = LocalDimens.current
}

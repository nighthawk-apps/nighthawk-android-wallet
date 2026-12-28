package com.nighthawkapps.lib.android.ui.design.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.createComposeRule
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.under
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Small text needs 4.5 to 1. The two drawn themes put it on a board, a sheet, a card and rubbed-in colors. */
@RunWith(RobolectricTestRunner::class)
class DrawnThemeContrastTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun chalk_text_is_readable() = check(AppThemeVariant.CYBERPUNK)

    @Test
    fun pencil_text_is_readable() = check(AppThemeVariant.PAPER)

    @Test
    fun the_other_themes_are_not_drawn() {
        val drawn = mutableListOf<AppThemeVariant>()
        compose.setContent {
            AppThemeVariant.entries.forEach { variant ->
                WalletTheme(themeVariant = variant) {
                    if (LocalSketch.current != null) drawn += variant
                }
            }
        }
        compose.runOnIdle { assertEquals(setOf(AppThemeVariant.CYBERPUNK, AppThemeVariant.PAPER), drawn.toSet()) }
    }

    private fun check(variant: AppThemeVariant) {
        var weak: List<String>? = null
        compose.setContent {
            WalletTheme(themeVariant = variant) {
                weak =
                    textPairs()
                        .filter { (_, text, ground) -> contrast(text, ground) < SMALL_TEXT }
                        .map { (name, text, ground) -> "$name ${contrast(text, ground)}" }
            }
        }
        compose.runOnIdle {
            assertNotNull(weak)
            assertEquals(emptyList<String>(), weak)
        }
    }
}

private const val SMALL_TEXT = 4.5f

private fun contrast(
    text: Color,
    ground: Color,
): Float {
    val a = text.compositeOver(ground).luminance() + 0.05f
    val b = ground.luminance() + 0.05f
    return maxOf(a, b) / minOf(a, b)
}

/** Every text color of the theme with each ground it stands on. */
@Composable
private fun textPairs(): List<Triple<String, Color, Color>> {
    val scheme = MaterialTheme.colorScheme
    val colors = WalletTheme.colors
    val sketch = requireNotNull(LocalSketch.current)
    val inks = StatusInk.on(scheme.background)
    val grounds =
        mapOf(
            "board" to scheme.background,
            "card" to scheme.surface,
            "raised" to scheme.surfaceVariant,
        )
    val texts =
        mapOf(
            "body" to scheme.onBackground,
            "header" to colors.onBackgroundHeader,
            "muted" to colors.secondaryTitleText,
            "variant" to scheme.onSurfaceVariant,
            "accent" to scheme.primary,
            "error" to scheme.error,
            "dangerous" to colors.dangerous,
            "success" to inks.success,
            "warning" to inks.warning,
            "danger" to inks.danger,
        ) +
            NickInk
                .current()
                .orEmpty()
                .withIndex()
                .associate { "nick ${it.index}" to it.value }
    val onColor =
        listOf(
            Triple("main button", scheme.onPrimary, scheme.primary),
            Triple("delete button", colors.onDangerous, colors.dangerous),
            Triple("picked chip", scheme.onSecondaryContainer, scheme.secondaryContainer),
            Triple("own message", scheme.onPrimaryContainer, scheme.primaryContainer),
            Triple("secondary", scheme.onSecondary, scheme.secondary),
            Triple("tertiary", scheme.onTertiary, scheme.tertiary),
            Triple("error fill", scheme.onError, scheme.error),
            Triple("error box", scheme.onErrorContainer, scheme.errorContainer),
        )
    val onGround =
        grounds.flatMap { (ground, color) ->
            texts.map { (name, text) -> Triple("$name on $ground", text, color) }
        }
    return onGround +
        onColor +
        onColor.map { (name, text, fill) -> Triple("$name, thin grain", text, sketch.under(fill)) }
}

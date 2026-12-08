package com.nighthawkapps.lib.android.ui.design.theme

/**
 * User-selectable visual themes. With no stored choice the app follows the
 * system: **Cyberpunk** in dark mode, **Paper** in light mode. **Stealth** is
 * the moonlit dark palette; **Light** is the mist palette; **Paper** is a white
 * reading theme; **Midnight** is a darker violet-accent variant.
 */
enum class AppThemeVariant {
    STEALTH_DEFAULT,
    LIGHT,
    PAPER,
    MIDNIGHT,
    CYBERPUNK,
    ;

    companion object {
        /** The stored choice, or null for System. */
        fun fromStorage(raw: String?): AppThemeVariant? = entries.firstOrNull { storageValue(it) == raw?.trim() }

        fun storageValue(variant: AppThemeVariant): String =
            when (variant) {
                STEALTH_DEFAULT -> "stealth_default"
                LIGHT -> "light"
                PAPER -> "paper"
                MIDNIGHT -> "midnight"
                CYBERPUNK -> "cyberpunk"
            }

        /** The stored theme, or for System: Cyberpunk when the system is dark, Paper when light. */
        fun resolve(
            stored: String?,
            systemDark: Boolean,
        ): AppThemeVariant = fromStorage(stored) ?: if (systemDark) CYBERPUNK else PAPER
    }
}

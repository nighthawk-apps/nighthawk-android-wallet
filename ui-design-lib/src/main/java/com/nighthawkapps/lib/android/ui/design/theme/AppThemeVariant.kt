package com.nighthawkapps.lib.android.ui.design.theme

/**
 * User-selectable visual themes. With no stored choice the app follows the
 * system: **Cyberpunk** in dark mode, **Paper** in light mode. **Stealth** is
 * the moonlit dark palette; **Light** is the mist palette;
 * **Midnight** is a darker violet-accent variant. **Cyberpunk** and **Paper**
 * are drawn: neon chalk on a blackboard, and colored pencil on a warm sheet.
 *
 * The user-facing dark theme name is **Stealth**. Canonical storage is
 * `stealth_default`. Legacy values `stealth` and `dark` still resolve to
 * Stealth and [migrateStorage] rewrites them.
 */
enum class AppThemeVariant {
    STEALTH_DEFAULT,
    LIGHT,
    PAPER,
    MIDNIGHT,
    CYBERPUNK,
    ;

    companion object {
        private const val STEALTH_STORAGE = "stealth_default"

        /** The stored choice, or null for System. */
        fun fromStorage(raw: String?): AppThemeVariant? {
            val value = raw?.trim()?.lowercase().orEmpty()
            if (value.isEmpty()) return null
            return when (value) {
                STEALTH_STORAGE, "stealth", "dark" -> STEALTH_DEFAULT
                else -> entries.firstOrNull { storageValue(it) == value }
            }
        }

        fun storageValue(variant: AppThemeVariant): String =
            when (variant) {
                STEALTH_DEFAULT -> STEALTH_STORAGE
                LIGHT -> "light"
                PAPER -> "paper"
                MIDNIGHT -> "midnight"
                CYBERPUNK -> "cyberpunk"
            }

        /**
         * Canonical stored value for [raw]. Blank stays blank (System).
         * Unknown values are left unchanged so a later build can still read them.
         */
        fun migrateStorage(raw: String?): String {
            val trimmed = raw?.trim().orEmpty()
            val variant = fromStorage(trimmed)
            return when {
                trimmed.isEmpty() -> ""
                variant == null -> trimmed
                else -> storageValue(variant)
            }
        }

        /** The stored theme, or for System: Cyberpunk when the system is dark, Paper when light. */
        fun resolve(
            stored: String?,
            systemDark: Boolean,
        ): AppThemeVariant = fromStorage(stored) ?: if (systemDark) CYBERPUNK else PAPER
    }
}

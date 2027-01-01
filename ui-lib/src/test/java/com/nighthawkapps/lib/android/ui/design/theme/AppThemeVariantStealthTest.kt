package com.nighthawkapps.lib.android.ui.design.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppThemeVariantStealthTest {
    @Test
    fun canonicalDarkThemeStorageIsStealthDefault() {
        assertEquals("stealth_default", AppThemeVariant.storageValue(AppThemeVariant.STEALTH_DEFAULT))
        assertEquals(AppThemeVariant.STEALTH_DEFAULT, AppThemeVariant.fromStorage("stealth_default"))
    }

    @Test
    fun legacyDarkAndStealthValuesResolveToStealth() {
        assertEquals(AppThemeVariant.STEALTH_DEFAULT, AppThemeVariant.fromStorage("dark"))
        assertEquals(AppThemeVariant.STEALTH_DEFAULT, AppThemeVariant.fromStorage("DARK"))
        assertEquals(AppThemeVariant.STEALTH_DEFAULT, AppThemeVariant.fromStorage("stealth"))
        assertEquals(AppThemeVariant.STEALTH_DEFAULT, AppThemeVariant.fromStorage(" stealth "))
    }

    @Test
    fun migrateStorageRewritesLegacyDarkThemeValues() {
        assertEquals("stealth_default", AppThemeVariant.migrateStorage("dark"))
        assertEquals("stealth_default", AppThemeVariant.migrateStorage("stealth"))
        assertEquals("stealth_default", AppThemeVariant.migrateStorage("stealth_default"))
        assertEquals("", AppThemeVariant.migrateStorage(""))
        assertEquals("", AppThemeVariant.migrateStorage(null))
        assertEquals("light", AppThemeVariant.migrateStorage("light"))
        assertEquals("unknown-theme", AppThemeVariant.migrateStorage("unknown-theme"))
    }

    @Test
    fun blankStorageStillMeansSystem() {
        assertNull(AppThemeVariant.fromStorage(null))
        assertNull(AppThemeVariant.fromStorage(""))
        assertEquals(AppThemeVariant.PAPER, AppThemeVariant.resolve(null, systemDark = false))
        assertEquals(AppThemeVariant.STEALTH_DEFAULT, AppThemeVariant.resolve("dark", systemDark = false))
        assertEquals(AppThemeVariant.STEALTH_DEFAULT, AppThemeVariant.resolve("dark", systemDark = true))
    }
}

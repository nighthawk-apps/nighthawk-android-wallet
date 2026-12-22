package com.nighthawkapps.lib.android.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File

class ShortcutTargetsTest {
    private val root = listOf(File(".."), File(".")).first { File(it, "settings.gradle.kts").isFile }

    @Test
    fun theMainnetEditionOpensItself() {
        assertTargets("ui-lib/src/main/res/ui/common/xml/shortcuts.xml", "com.nighthawkwallet.android")
    }

    @Test
    fun theTestnetEditionOpensItself() {
        assertTargets("app/src/darkfitestnet/res/xml/shortcuts.xml", "com.nighthawkwallet.android.testnet")
    }

    private fun assertTargets(
        path: String,
        applicationId: String,
    ) {
        val xml = File(root, path).readText()
        val packages = Regex("android:targetPackage=\"([^\"]+)\"").findAll(xml).map { it.groupValues[1] }.toSet()
        assertEquals(setOf(applicationId), packages)
        val actions = Regex("android:value=\"([^\"]+)\"").findAll(xml).map { it.groupValues[1] }.toList()
        assertEquals(ShortcutAction.values().size, actions.size)
        actions.forEach { assertNotNull(it, ShortcutAction.getShortcutAction(it)) }
    }
}

package com.nighthawkapps.lib.android.ui.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class StealthAndTestnetI18nTest {
    private val mainRoot =
        listOf(File("src/main"), File("ui-lib/src/main")).first(File::isDirectory)

    @Test
    fun everyPackLabelsTheDarkThemeStealth() {
        val defaultStrings = parse(File(mainRoot, "res/ui/restore/values/strings.xml"))
        assertEquals("Stealth", defaultStrings["theme_variant_stealth"])

        val mismatches =
            localeStringFiles().mapNotNull { file ->
                val locale = file.parentFile?.name
                val value = parse(file)["theme_variant_stealth"]
                when {
                    value.isNullOrBlank() -> "$locale/theme_variant_stealth missing"
                    value != "Stealth" -> "$locale/theme_variant_stealth is $value"
                    else -> null
                }
            }
        assertEquals(emptyList<String>(), mismatches)
    }

    @Test
    fun everyPackHasATestnetBadgeString() {
        val defaultStrings = parse(File(mainRoot, "res/ui/restore/values/strings.xml"))
        assertEquals("Testnet", defaultStrings["ns_wallet_testnet_badge"])

        val localeFiles = localeStringFiles()
        assertEquals(37, localeFiles.size)
        val missing =
            localeFiles.mapNotNull { file ->
                val locale = file.parentFile?.name
                val value = parse(file)["ns_wallet_testnet_badge"]
                if (value.isNullOrBlank()) "$locale/ns_wallet_testnet_badge missing" else null
            }
        assertEquals(emptyList<String>(), missing)

        val traditional = parse(File(mainRoot, "res-i18n/values-zh-rTW/strings.xml"))
        assertEquals("測試網", traditional["ns_wallet_testnet_badge"])
        assertEquals("Stealth", traditional["theme_variant_stealth"])
        assertTrue(File(mainRoot, "res-i18n/values-zh-rTW/strings.xml").isFile)
    }

    private fun localeStringFiles(): List<File> =
        File(mainRoot, "res-i18n")
            .listFiles { file -> file.isDirectory && file.name.startsWith("values-") }
            ?.map { File(it, "strings.xml") }
            ?.filter(File::isFile)
            .orEmpty()
            .sortedBy { it.parentFile?.name }

    private fun parse(file: File): Map<String, String> {
        val nodes =
            DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(file)
                .getElementsByTagName("string")
        return (0 until nodes.length).associate { index ->
            val node = nodes.item(index)
            node.attributes.getNamedItem("name").nodeValue to node.textContent
        }
    }
}

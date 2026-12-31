package com.nighthawkapps.lib.android.ui.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class AccessibilityI18nRegressionTest {
    private val mainRoot =
        listOf(File("src/main"), File("ui-lib/src/main")).first(File::isDirectory)

    @Test
    fun sendRecipientIconsHaveLocalizedDescriptionsAndFortyEightDpTargets() {
        val source =
            File(
                mainRoot,
                "java/com/nighthawkapps/lib/android/ui/screen/send/nighthawk/view/EnterReceiverAddress.kt",
            ).readText()
        assertFalse(source.contains("contentDescription = \"\""))
        assertTrue(source.contains("R.string.send_clear_recipient_content_description"))
        assertTrue(source.contains("R.string.send_scan_recipient_qr_content_description"))
        assertTrue(
            "clear and scan actions need a 48dp target",
            source.contains("IconButton") ||
                source.contains("minWidth = 48.dp") && source.contains("minHeight = 48.dp"),
        )

        val sendStrings = parse(File(mainRoot, "res/ui/send/values/strings.xml"))
        assertEquals("Clear recipient address", sendStrings["send_clear_recipient_content_description"])
        assertEquals("Scan recipient QR code", sendStrings["send_scan_recipient_qr_content_description"])
    }

    @Test
    fun sendRecipientTalkBackLabelsAreTranslatedInEveryLocale() {
        val englishClear = "Clear recipient address"
        val englishScan = "Scan recipient QR code"
        val localeFiles = localeStringFiles()
        assertEquals(36, localeFiles.size)

        val missingOrEnglish =
            localeFiles.flatMap { file ->
                val strings = parse(file)
                val locale = file.parentFile?.name
                listOf(
                    "send_clear_recipient_content_description" to englishClear,
                    "send_scan_recipient_qr_content_description" to englishScan,
                ).mapNotNull { (key, english) ->
                    val value = strings[key]
                    when {
                        value.isNullOrBlank() -> "$locale/$key missing"
                        value == english -> "$locale/$key still English: $value"
                        else -> null
                    }
                }
            }
        assertEquals(emptyList<String>(), missingOrEnglish)

        val german = parse(File(mainRoot, "res-i18n/values-de/strings.xml"))
        assertEquals("Empfängeradresse leeren", german["send_clear_recipient_content_description"])
        assertEquals("QR-Code des Empfängers scannen", german["send_scan_recipient_qr_content_description"])
    }

    @Test
    fun chatHudIrcStatusUsesAStringResource() {
        val source =
            File(
                mainRoot,
                "java/com/nighthawkapps/lib/android/ui/screen/chat/AndroidChat.kt",
            ).readText()
        assertFalse(source.contains("\"IRC: \${chatConnectionLabel"))
        assertTrue(source.contains("R.string.ns_chat_irc_status"))

        val chatStrings = parse(File(mainRoot, "res/ui/restore/values/strings.xml"))
        assertEquals("IRC: %1\$s", chatStrings["ns_chat_irc_status"])

        val localeFiles = localeStringFiles()
        assertEquals(36, localeFiles.size)
        val missingIrcStatus =
            localeFiles.mapNotNull { file ->
                val value = parse(file)["ns_chat_irc_status"]
                val locale = file.parentFile?.name
                when {
                    value.isNullOrBlank() -> "$locale/ns_chat_irc_status missing"
                    !value.contains("%1\$s") -> "$locale/ns_chat_irc_status missing %1\$s: $value"
                    !value.contains("IRC") -> "$locale/ns_chat_irc_status missing IRC: $value"
                    else -> null
                }
            }
        assertEquals(emptyList<String>(), missingIrcStatus)
    }

    @Test
    fun lowStorageWarningDescribesRealDarkFiSync() {
        val copies =
            listOf(File(mainRoot, "res"), File(mainRoot, "res-i18n"))
                .filter(File::isDirectory)
                .flatMap { root ->
                    root.walkTopDown().filter { it.name == "strings.xml" }.toList()
                }
                .mapNotNull { file ->
                    parse(file)["not_enough_space_description"]?.let { file to it }
                }
        assertTrue("found ${copies.size} low-storage warning copies", copies.size >= 37)

        val stale =
            copies.mapNotNull { (file, text) ->
                val lower = text.lowercase()
                val mentionsMock =
                    MOCK_OR_PLACEHOLDER.any { token -> lower.contains(token) }
                val missingDarkFi = !text.contains("DarkFi")
                val missingSpecifier = !text.contains("%1\$s")
                if (mentionsMock || missingDarkFi || missingSpecifier) {
                    "${file.parentFile?.name}: $text"
                } else {
                    null
                }
            }
        assertEquals(emptyList<String>(), stale)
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

    private companion object {
        val MOCK_OR_PLACEHOLDER =
            listOf(
                "mock",
                "placeholder",
                "platzhalter",
                "заглушк",
                "模拟",
                "모의",
                "仮の",
                "simul",
                "segnaposto",
                "fictif",
                "relleno",
                "pladsholder",
                "plassholder",
                "مک",
                "ماك",
            )
    }
}

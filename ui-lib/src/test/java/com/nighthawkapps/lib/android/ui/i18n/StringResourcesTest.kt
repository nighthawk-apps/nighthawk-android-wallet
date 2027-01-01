package com.nighthawkapps.lib.android.ui.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class StringResourcesTest {
    private val strings: Map<File, Map<String, String>> =
        listOf(File("src/main"), File("ui-lib/src/main"))
            .first(File::isDirectory)
            .walkTopDown()
            .filter { it.name == "strings.xml" }
            .associateWith(::parse)

    @Test
    fun noLanguageShowsARetiredLabel() {
        assertTrue("found ${strings.size} string files", strings.size > 36)
        val retired =
            listOf(
                "UnifOMR v1",
                "UnifOMR v2",
                "UnifOMR v3",
                "unifomr-v2",
                "darkirc_exec",
                "127.0.0.1:6667",
                "adb reverse",
            )
        val hits =
            strings.flatMap { (file, entries) ->
                entries
                    .filterValues { text -> retired.any(text::contains) }
                    .map { (name, text) -> "${file.parentFile?.name}/$name: $text" }
            }
        assertEquals(emptyList<String>(), hits)
    }

    @Test
    fun translationsKeepTheFormatSpecifiersOfTheDefaultText() {
        val base = mutableMapOf<String, String>()
        strings.filterKeys { it.parentFile?.name == "values" }.values.forEach(base::putAll)
        val hits =
            strings.filterKeys { it.parentFile?.name != "values" }.flatMap { (file, entries) ->
                entries
                    .filter { (name, text) -> base[name]?.let { specifiers(it) != specifiers(text) } == true }
                    .map { (name, text) -> "${file.parentFile?.name}/$name: $text" }
            }
        assertEquals(emptyList<String>(), hits)
    }

    @Test
    fun everyUnifomrV4KeyExistsInEveryLocaleAndRemovedKeysAreGone() {
        val removed = setOf("strict_omr_only", "strict_omr_only_detail_msg", "ns_home_sync_phase_fallback")
        val required =
            listOf(
                "unifomr_v4_title",
                "unifomr_v4_detail_msg",
                "send_omr_scheme_label",
                "send_omr_default_hint",
                "ns_sync_unifomr",
                "ns_sync_unifomr_fallback",
                "ns_home_sync_unifomr_fallback",
                "unifomr_v4_overflow_title",
                "unifomr_v4_overflow_body",
                "unifomr_v4_overflow_action",
                "unifomr_v4_directory_full",
                "unifomr_v4_clue_key_failed",
                "chat_share_clue_key",
                "chat_share_clue_key_note",
                "chat_share_clue_key_queued",
                "chat_share_clue_key_already_shared",
                "chat_share_clue_key_failed",
                "chat_payment_notice_send_failed",
                "wallet_recovery_title",
                "wallet_recovery_body",
                "wallet_recovery_failed",
                "wallet_recovery_continue",
                "wallet_recovery_confirm_title",
                "wallet_recovery_confirm_body",
                "wallet_recovery_confirm",
                "chat_payment_notice_incoming",
                "chat_payment_notice_outgoing",
                "chat_payment_notice_sent",
                "chat_payment_notice_pending",
                "chat_payment_notice_maybe_missed",
                "chat_payment_notice_verified",
                "chat_payment_notice_expired",
                "chat_payment_notice_claimed_tx",
                "chat_payment_notice_unreadable",
                "chat_receipt_unverified_badge",
            )
        val removedHits =
            strings.flatMap { (file, entries) ->
                entries.keys.filter { it in removed }.map { "${file.parentFile?.name}/$it" }
            }
        assertEquals(emptyList<String>(), removedHits)
        val localeFiles = strings.filterKeys { it.parentFile?.name != "values" }
        assertEquals(37, localeFiles.size)
        val missingHits =
            localeFiles.flatMap { (file, entries) ->
                required.filter { it !in entries }.map { "${file.parentFile?.name}/$it" }
            }
        assertEquals(emptyList<String>(), missingHits)
    }

    @Test
    fun walletRecoveryStringsAreTranslatedInEveryLocale() {
        val english =
            parse(
                listOf(File("src/main"), File("ui-lib/src/main"))
                    .first(File::isDirectory)
                    .resolve("res/ui/common/values/daemon_strings.xml"),
            )
        val keys =
            listOf(
                "wallet_recovery_title",
                "wallet_recovery_body",
                "wallet_recovery_failed",
                "wallet_recovery_continue",
                "wallet_recovery_confirm_title",
                "wallet_recovery_confirm_body",
                "wallet_recovery_confirm",
            )
        val localeFiles = strings.filterKeys { it.parentFile?.name != "values" }
        assertEquals(37, localeFiles.size)
        val missingOrEnglish =
            localeFiles.flatMap { (file, entries) ->
                keys.mapNotNull { key ->
                    val value = entries[key]
                    val englishValue = english[key]
                    when {
                        value.isNullOrBlank() -> "${file.parentFile?.name}/$key missing"
                        value == englishValue -> "${file.parentFile?.name}/$key still English: $value"
                        else -> null
                    }
                }
            }
        assertEquals(emptyList<String>(), missingOrEnglish)
        val traditional = strings.entries.first { it.key.parentFile?.name == "values-zh-rTW" }.value
        assertEquals("無法開啟錢包", traditional["wallet_recovery_title"])
    }

    @Test
    fun traditionalChinesePackIsKeptByTheLocaleFilter() {
        val conventions =
            listOf(
                File("../build-conventions-stealth/src/main/kotlin/stealth.android-build-conventions.gradle.kts"),
                File("build-conventions-stealth/src/main/kotlin/stealth.android-build-conventions.gradle.kts"),
            ).first(File::isFile)
        val filters =
            conventions
                .readText()
                .substringAfter("stealthAndroidLocaleFilters =")
                .substringBefore(")")
        // Without zh-rTW in localeFilters, aapt2 drops values-zh-rTW and zh-TW devices show English.
        assertTrue(filters.contains("zh-rTW"))
        assertTrue(conventions.readText().contains("localeFilters += stealthAndroidLocaleFilters"))
    }

    @Test
    fun everyTranslationPackIsKeptByTheLocaleFilter() {
        val conventions =
            listOf(
                File("../build-conventions-stealth/src/main/kotlin/stealth.android-build-conventions.gradle.kts"),
                File("build-conventions-stealth/src/main/kotlin/stealth.android-build-conventions.gradle.kts"),
            ).first(File::isFile)
        val filters =
            Regex("\"([^\"]+)\"")
                .findAll(
                    conventions
                        .readText()
                        .substringAfter("stealthAndroidLocaleFilters =")
                        .substringBefore(")"),
                ).map { it.groupValues[1] }
                .toSet()
        val packs =
            listOf(File("src/main/res-i18n"), File("ui-lib/src/main/res-i18n"))
                .first(File::isDirectory)
                .listFiles()
                .orEmpty()
                .filter { it.isDirectory && it.name.startsWith("values-") }
        assertTrue(packs.map { it.name }.containsAll(listOf("values-pt-rBR", "values-zh-rCN", "values-zh-rTW")))
        val dropped =
            packs.filter { pack ->
                pack.name.removePrefix("values-") !in filters
            }
        // aapt2 drops every language pack that is missing from localeFilters.
        assertEquals(emptyList<String>(), dropped.map { it.name })
        for (pack in packs) {
            val translated =
                pack
                    .listFiles()
                    .orEmpty()
                    .filter { it.extension == "xml" }
                    .map(::parse)
            assertTrue(pack.name, translated.any { it["wallet_recovery_title"].isNullOrBlank().not() })
        }
        assertTrue(conventions.readText().contains("localeFilters += stealthAndroidLocaleFilters"))
    }

    private fun specifiers(text: String): List<String> =
        SPECIFIER
            .findAll(text)
            .map { it.value }
            .sorted()
            .toList()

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
        val SPECIFIER = Regex("%%|%(?:\\d+\\$)?[-+ 0,#]*\\d*(?:\\.\\d+)?[sdfx]")
    }
}

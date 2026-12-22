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
        val retired = listOf("UnifOMR v1", "UnifOMR v2", "darkirc_exec", "127.0.0.1:6667", "adb reverse")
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

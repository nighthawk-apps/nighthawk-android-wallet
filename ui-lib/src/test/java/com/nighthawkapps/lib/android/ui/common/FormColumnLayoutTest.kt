package com.nighthawkapps.lib.android.ui.common

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FormColumnLayoutTest {
    @Test
    fun weight_inside_a_vertically_scrolling_column_is_unsafe() {
        assertFalse(
            FormColumnLayout(
                parentScrollsVertically = true,
                childUsesWeight = true,
            ).isSafe,
        )
    }

    @Test
    fun weight_on_a_bounded_column_child_is_safe() {
        assertTrue(
            FormColumnLayout(
                parentScrollsVertically = false,
                childUsesWeight = true,
            ).isSafe,
        )
        assertTrue(
            FormColumnLayout(
                parentScrollsVertically = true,
                childUsesWeight = false,
            ).isSafe,
        )
    }

    @Test
    fun the_scroll_helper_puts_weight_on_the_bounded_parent_child() {
        val helper = readUiSource("common/WeightedScrollColumn.kt")
        val weightAt = helper.indexOf(".weight(1f)")
        val scrollAt = helper.indexOf(".verticalScroll(")
        assertTrue(weightAt >= 0)
        assertTrue(scrollAt >= 0)
        assertTrue(weightAt < scrollAt)
        assertFalse(hasWeightInsideVerticallyScrollingColumn(helper.substringAfter("content: @Composable")))
    }

    @Test
    fun crash_screens_do_not_put_weight_inside_vertical_scroll() {
        val screens =
            listOf(
                "screen/send/nighthawk/view/EnterAmount.kt",
                "screen/send/nighthawk/view/EnterMemo.kt",
                "screen/send/nighthawk/view/ReviewSend.kt",
                "screen/receiveqrcodes/view/ReceiveQrCodes.kt",
                "screen/about/nighthawk/view/AboutView.kt",
            )
        screens.forEach { relative ->
            val source = readUiSource(relative)
            assertTrue("$relative should scroll through WeightedScrollColumn", source.contains("WeightedScrollColumn"))
            assertFalse(
                "$relative still uses weight inside a vertically scrolling Column",
                hasWeightInsideVerticallyScrollingColumn(source),
            )
        }
    }

    private fun readUiSource(relativeUnderUi: String): String {
        val roots =
            listOf(
                File("src/main/java/com/nighthawkapps/lib/android/ui"),
                File("ui-lib/src/main/java/com/nighthawkapps/lib/android/ui"),
            )
        val file = roots.map { File(it, relativeUnderUi) }.first { it.isFile }
        return file.readText()
    }
}

/**
 * True when a [Column] whose own modifier chain includes `verticalScroll` also
 * contains `.weight(` in its content. That combination is the crash layout.
 */
internal fun hasWeightInsideVerticallyScrollingColumn(source: String): Boolean {
    var searchFrom = 0
    while (true) {
        val columnAt = source.indexOf("Column(", searchFrom)
        if (columnAt < 0) {
            return false
        }
        val openParen = columnAt + "Column".length
        val closeParen = matchingCloser(source, openParen, '(', ')') ?: return false
        val header = source.substring(openParen, closeParen)
        val braceAt = source.indexOf('{', closeParen)
        if (header.contains("verticalScroll") && braceAt >= 0) {
            val closeBrace = matchingCloser(source, braceAt, '{', '}') ?: return false
            val body = source.substring(braceAt, closeBrace)
            if (body.contains(".weight(")) {
                return true
            }
        }
        searchFrom = columnAt + 1
    }
}

private fun matchingCloser(
    source: String,
    openAt: Int,
    open: Char,
    close: Char,
): Int? {
    var depth = 0
    for (i in openAt until source.length) {
        when (source[i]) {
            open -> depth++
            close -> {
                depth--
                if (depth == 0) {
                    return i
                }
            }
        }
    }
    return null
}

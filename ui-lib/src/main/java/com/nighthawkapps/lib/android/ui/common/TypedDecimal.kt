package com.nighthawkapps.lib.android.ui.common

import java.text.DecimalFormatSymbols

private val phoneSeparator: Char get() = DecimalFormatSymbols.getInstance().decimalSeparator

/**
 * A typed amount with a dot in place of the phone's decimal separator. When the phone's decimal
 * separator is not `.`, any `.` is turned into [separator] so parsers fail closed instead of
 * reading `"1.000"` as `1`.
 */
fun String.typedDecimal(separator: Char = phoneSeparator): String =
    when {
        separator == '.' -> this
        contains('.') -> replace('.', separator)
        else -> replace(separator, '.')
    }

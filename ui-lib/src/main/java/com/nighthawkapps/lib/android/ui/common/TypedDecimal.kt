package com.nighthawkapps.lib.android.ui.common

import java.text.DecimalFormatSymbols

private val phoneSeparator: Char get() = DecimalFormatSymbols.getInstance().decimalSeparator

/**
 * A typed amount with a dot in place of the phone's decimal separator. A thousands separator stays,
 * so the amount is refused and never read as a smaller one.
 */
fun String.typedDecimal(separator: Char = phoneSeparator): String = replace(separator, '.')

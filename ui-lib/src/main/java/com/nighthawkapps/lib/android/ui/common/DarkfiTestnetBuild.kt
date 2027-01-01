package com.nighthawkapps.lib.android.ui.common

import android.content.Context

/**
 * Whether this install is the DarkFi testnet edition (`darkfitestnet`).
 *
 * Mainnet builds ship `darkfi_is_testnet=false` and must never be treated as
 * testnet. When the merged bool is missing, only a `.testnet` application id
 * counts as testnet.
 */
fun isDarkfiTestnetBuild(
    hasTestnetFlag: Boolean,
    testnetFlag: Boolean,
    packageName: String,
): Boolean {
    if (hasTestnetFlag) return testnetFlag
    return packageName.endsWith(".testnet")
}

fun isDarkfiTestnetBuild(context: Context): Boolean {
    val boolId = context.resources.getIdentifier("darkfi_is_testnet", "bool", context.packageName)
    val hasFlag = boolId != 0
    val flag = hasFlag && context.resources.getBoolean(boolId)
    return isDarkfiTestnetBuild(hasFlag, flag, context.packageName)
}

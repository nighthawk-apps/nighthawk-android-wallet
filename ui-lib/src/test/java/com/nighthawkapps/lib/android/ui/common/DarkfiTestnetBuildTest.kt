package com.nighthawkapps.lib.android.ui.common

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DarkfiTestnetBuildTest {
    @Test
    fun testnetFlavorShowsTheBadgeAndMainnetHidesIt() {
        assertTrue(
            isDarkfiTestnetBuild(
                hasTestnetFlag = true,
                testnetFlag = true,
                packageName = "com.nighthawkwallet.android.testnet",
            ),
        )
        assertFalse(
            isDarkfiTestnetBuild(
                hasTestnetFlag = true,
                testnetFlag = false,
                packageName = "com.nighthawkwallet.android",
            ),
        )
    }

    @Test
    fun missingFlagFallsBackToTheTestnetApplicationIdOnly() {
        assertTrue(
            isDarkfiTestnetBuild(
                hasTestnetFlag = false,
                testnetFlag = false,
                packageName = "com.nighthawkwallet.android.testnet",
            ),
        )
        assertFalse(
            isDarkfiTestnetBuild(
                hasTestnetFlag = false,
                testnetFlag = true,
                packageName = "com.nighthawkwallet.android",
            ),
        )
    }
}

package com.nighthawkapps.lib.android.ui.screen.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class DefaultHomeTabTest {
    @Test
    fun startRoute_missingPreference_opensChat() {
        assertEquals(BottomNavItem.Chat.route, DefaultHomeTab.startRoute(null))
        assertEquals(BottomNavItem.Chat.route, DefaultHomeTab.startRoute(""))
        assertEquals(BottomNavItem.Chat.route, DefaultHomeTab.startRoute("unknown"))
    }

    @Test
    fun startRoute_walletPreference_opensWallet() {
        assertEquals(BottomNavItem.Wallet.route, DefaultHomeTab.startRoute("wallet"))
        assertEquals(BottomNavItem.Wallet.route, DefaultHomeTab.startRoute("WALLET"))
    }

    @Test
    fun startRoute_chatPreference_opensChat() {
        assertEquals(BottomNavItem.Chat.route, DefaultHomeTab.startRoute("chat"))
    }
}

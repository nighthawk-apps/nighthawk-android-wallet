package com.nighthawkapps.lib.android.ui.screen.navigation

/** Cold-start bottom tab; anything unknown maps to Chat. */
enum class DefaultHomeTab(val storageValue: String) {
    Chat("chat"),
    Wallet("wallet"),
    ;

    companion object {
        fun fromStorage(value: String?): DefaultHomeTab =
            if (value.equals(Wallet.storageValue, ignoreCase = true)) Wallet else Chat

        fun startRoute(stored: String?): String = fromStorage(stored).route
    }

    val route: String
        get() =
            when (this) {
                Chat -> BottomNavItem.Chat.route
                Wallet -> BottomNavItem.Wallet.route
            }
}
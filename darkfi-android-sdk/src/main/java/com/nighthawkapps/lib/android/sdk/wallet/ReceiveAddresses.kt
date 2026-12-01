package com.nighthawkapps.lib.android.sdk.wallet

/**
 * Addresses to show for receive. An empty list means the wallet could not
 * produce one. Never substitute a string derived from the seed.
 */
internal fun receiveAddresses(
    listed: Result<List<String>>,
    primary: () -> String,
): DarkfiWalletAddresses {
    val fromList =
        listed
            .getOrNull()
            .orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    if (fromList.isNotEmpty()) {
        return DarkfiWalletAddresses(privateAddresses = fromList)
    }
    return runCatching {
        val address = primary().trim()
        require(address.isNotEmpty()) { "primary address was blank" }
        DarkfiWalletAddresses(privateAddresses = listOf(address))
    }.getOrElse {
        DarkfiWalletAddresses(privateAddresses = emptyList())
    }
}

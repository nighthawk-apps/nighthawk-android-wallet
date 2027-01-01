package com.nighthawkapps.lib.android.ui.screen.home.model

import com.nighthawkapps.lib.android.sdk.wallet.DarkfiWalletAddresses

/**
 * Receive screens copy and show [DarkfiWalletAddresses.privateAddresses] first.
 * Native list_addresses stays in insertion order, so a newly generated HD
 * address is last. Put [current] first so QR, copy, and payment requests use it.
 */
internal fun DarkfiWalletAddresses.withCurrentReceiveAddressFirst(current: String?): DarkfiWalletAddresses {
    val preferred = current?.trim().orEmpty()
    if (preferred.isEmpty()) {
        return this
    }
    val rest =
        privateAddresses
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != preferred }
    return DarkfiWalletAddresses(privateAddresses = listOf(preferred) + rest)
}

/**
 * Address Receive should prefer after generate, process death, or a cold start.
 *
 * [inMemoryGenerated] wins so a just-returned address can show before
 * list_addresses catches up. [persisted] is used only when it still belongs to
 * this wallet. Otherwise the last listed address is the latest HD receive
 * address, because native list_addresses stays in insertion order.
 */
internal fun preferredReceiveAddress(
    listed: List<String>,
    inMemoryGenerated: String?,
    persisted: String?,
): String? {
    val memory = inMemoryGenerated?.trim().orEmpty()
    val listedTrimmed = listed.map { it.trim() }.filter { it.isNotEmpty() }
    val stored = persisted?.trim().orEmpty()
    return when {
        memory.isNotEmpty() -> memory
        stored.isNotEmpty() && listedTrimmed.any { it == stored } -> stored
        listedTrimmed.size > 1 -> listedTrimmed.last()
        else -> null
    }
}

/** Address Receive should show and copy. */
internal fun DarkfiWalletAddresses.receiveAddress(): String = privateAddresses.firstOrNull()?.trim().orEmpty()

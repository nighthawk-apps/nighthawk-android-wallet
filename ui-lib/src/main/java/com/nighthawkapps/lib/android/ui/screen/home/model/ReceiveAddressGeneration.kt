package com.nighthawkapps.lib.android.ui.screen.home.model

import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSynchronizer
import kotlinx.coroutines.CancellationException

/**
 * Reads the complete address list before enforcing the HD limit.
 * Returns null if the list cannot be read; the caller must then block generation.
 */
internal fun DarkfiSynchronizer.loadAddressesForGeneration(onFailure: (Throwable) -> Unit): List<String>? {
    val listing = runCatching { addressesForGeneration() }
    listing.exceptionOrNull()?.let { error ->
        if (error is CancellationException) throw error
        onFailure(error)
    }
    return listing.getOrNull()
}

/** Outcome of requesting a receive address. [listingFailed] means nothing was derived. */
internal data class ReceiveAddressAttempt(
    val result: HdReceiveAddressResult?,
    val listingFailed: Boolean,
)

/**
 * Generates or reuses a receive address only if the complete address list can be read.
 * The display-only list may omit addresses, so it is never used to enforce the limit.
 */
internal suspend fun DarkfiSynchronizer.requestReceiveAddress(
    currentAddress: suspend (List<String>) -> String?,
    onFailure: (Throwable) -> Unit,
): ReceiveAddressAttempt {
    val listed = loadAddressesForGeneration(onFailure)
    if (listed == null) {
        return ReceiveAddressAttempt(result = null, listingFailed = true)
    }
    val current = currentAddress(listed)
    val result =
        runCatching {
            HdReceiveLookahead.generateOrReuse(
                listed = listed,
                primary = listed.firstOrNull(),
                current = current,
                deriveNewAddress = { generateNewAddress() },
            )
        }.onFailure { error ->
            if (error is CancellationException) throw error
            onFailure(error)
        }.getOrNull()
    return ReceiveAddressAttempt(result = result, listingFailed = false)
}

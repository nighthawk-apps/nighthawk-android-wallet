package com.nighthawkapps.lib.android.ui.screen.dao.model

import com.nighthawkapps.lib.android.sdk.wallet.DarkfiTransferResult

/**
 * A token that was created while its first issue failed. Trying again under the
 * same name uses it, so a second token with that name is never made.
 */
class UnissuedToken {
    private var made: Pair<String?, String>? = null

    /** The waiting token named [alias], or what [generate] makes. */
    suspend fun create(
        alias: String?,
        generate: suspend () -> DarkfiTransferResult<String>,
    ): DarkfiTransferResult<String> {
        made?.takeIf { it.first == alias }?.let { return DarkfiTransferResult.Success(it.second) }
        return generate().also { if (it is DarkfiTransferResult.Success) made = alias to it.value }
    }

    /** Forget the token once it has been issued. */
    fun clear() {
        made = null
    }
}

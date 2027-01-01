package com.nighthawkapps.lib.android.ui.screen.chat

import androidx.annotation.StringRes
import com.nighthawkapps.lib.android.ui.R

/**
 * Maps native chat failures to string resources.
 *
 * Native exception text can include paths, hosts, or other internal details, so
 * callers must show only the returned resource.
 */
internal object NativeUserError {
    /** User-safe copy after a payment notice fails to send. The native message is never shown. */
    @StringRes
    fun paymentNoticeFailed(): Int = R.string.chat_payment_notice_send_failed

    /** User-safe copy after sharing a private pay key fails. The native message is never shown. */
    @StringRes
    fun clueKeyShareFailed(): Int = R.string.chat_share_clue_key_failed
}

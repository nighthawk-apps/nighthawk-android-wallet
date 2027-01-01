package com.nighthawkapps.lib.android.ui.screen.scan

import android.net.Uri
import androidx.core.net.toUri
import com.nighthawkapps.lib.android.global.DeepLinkUtil
import com.nighthawkapps.lib.android.sdk.wallet.isDarkfiAddress

/** Where a scanned QR payload should go: a payment, a contact card, or nowhere. */
internal sealed class ScanQrRoute {
    /** A DarkFi address or `drk:` invoice that Send can fill in. */
    data class Payment(
        val address: String,
        val amountAtomic: Long?,
        val memo: String?,
    ) : ScanQrRoute()

    /** A `nighthawk://card?` or `nighthawk://contact?` URI for chat to import. */
    data class ContactCard(
        val uri: String,
    ) : ScanQrRoute()

    /** Payload is neither a payment nor a Nighthawk contact URI. */
    data object Invalid : ScanQrRoute()

    companion object {
        /**
         * Classify [raw] from the camera. Contact-card URIs win over payment parsing so a
         * `nighthawk://card?` scan is never treated as an invalid DRK address.
         */
        fun classify(raw: String): ScanQrRoute {
            val trimmed = raw.trim()
            val card = trimmed.takeIf { it.isNotEmpty() }?.let(::contactCardUri)
            return when {
                trimmed.isEmpty() -> {
                    Invalid
                }

                card != null -> {
                    ContactCard(card)
                }

                else -> {
                    val uri = runCatching { trimmed.toUri() }.getOrNull()
                    val send = uri?.let(DeepLinkUtil::getSendDeepLinkData)
                    val address = send?.address ?: trimmed
                    if (isDarkfiAddress(address)) {
                        Payment(
                            address = address,
                            amountAtomic = send?.amount,
                            memo = send?.memo,
                        )
                    } else {
                        Invalid
                    }
                }
            }
        }

        /**
         * The contact-card URI in [raw], or null when [raw] is not a `nighthawk://card?` or
         * `nighthawk://contact?` link.
         */
        fun contactCardUri(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) {
                return null
            }
            val uri = runCatching { Uri.parse(trimmed) }.getOrNull()
            if (uri != null && DeepLinkUtil.isNighthawkCard(uri)) {
                return trimmed
            }
            val lower = trimmed.lowercase()
            return trimmed.takeIf {
                lower.startsWith("nighthawk://card?") ||
                    lower.startsWith("nighthawk://contact?") ||
                    lower.startsWith("nighthawk://card/") ||
                    lower.startsWith("nighthawk://contact/")
            }
        }
    }
}

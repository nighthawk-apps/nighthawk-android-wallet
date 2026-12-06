package com.nighthawkapps.lib.android.global

import android.net.Uri
import android.util.Base64
import androidx.core.net.toUri
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiPaymentMemo
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.android.ui.common.AMOUNT_QUERY
import com.nighthawkapps.lib.android.ui.common.MEMO_QUERY
import java.math.BigDecimal
import java.math.RoundingMode

object DeepLinkUtil {
    private const val SCHEME = "drk"
    private const val MAX_ADDRESS_LENGTH = 256
    private const val MAX_AMOUNT_ATOMIC = 21_000_000L * 100_000_000L

    fun isNighthawkCard(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "nighthawk") return false
        val host = uri.host?.lowercase()
        return host == "card" || host == "contact" || uri.toString().lowercase().startsWith("nighthawk://card")
    }

    fun getSendDeepLinkData(uri: Uri): SendDeepLinkData? {
        // sample deep link: drk:<address>?amount=0.001&memo=c2RrZmp3cw
        return try {
            if (uri.scheme?.equals(SCHEME, ignoreCase = true) != true) return null

            val withoutScheme = uri.toString().removePrefix("${uri.scheme}:")
            val queryStart = withoutScheme.indexOf('?')
            val addressRaw =
                if (queryStart >= 0) {
                    withoutScheme.substring(0, queryStart)
                } else {
                    withoutScheme
                }
            val address =
                addressRaw
                    .removePrefix("//")
                    .trim()
                    .takeIf { it.isNotBlank() && it.length <= MAX_ADDRESS_LENGTH }
                    ?.takeIf { it.none { ch -> ch.isISOControl() || ch.isWhitespace() } }
                    ?: return null

            val queryString =
                when {
                    !uri.encodedQuery.isNullOrBlank() -> uri.encodedQuery
                    queryStart >= 0 -> withoutScheme.substring(queryStart + 1)
                    else -> null
                }
            val queryUri =
                if (queryString.isNullOrBlank()) {
                    null
                } else {
                    "https://local/?$queryString".toUri()
                }

            val amountParam = queryUri?.getQueryParameter(AMOUNT_QUERY)
            val amountAtomic =
                if (amountParam.isNullOrBlank()) {
                    null
                } else {
                    val atomic = parseAtomicDrk(amountParam) ?: return null
                    if (atomic <= 0L || atomic > MAX_AMOUNT_ATOMIC) return null
                    atomic
                }

            val memoParam = queryUri?.getQueryParameter(MEMO_QUERY)
            val memo =
                if (memoParam.isNullOrBlank()) {
                    null
                } else {
                    runCatching {
                        String(Base64.decode(memoParam, Base64.DEFAULT), Charsets.UTF_8)
                    }.getOrNull()
                        ?.takeIf {
                            DarkfiPaymentMemo.utf8Size(it) <= DarkfiPaymentMemo.MAX_BYTES &&
                                it.none(Char::isISOControl)
                        }
                }

            SendDeepLinkData(address = address, amount = amountAtomic, memo = memo)
        } catch (e: Exception) {
            Twig.debug { "DeepLinkUtil: rejected deep link (${e.javaClass.simpleName})" }
            null
        }
    }

    /**
     * Encode a `drk:` invoice for the wallet's **single** receive address.
     * Amount is display DRK (same as send); memo is UTF-8, base64 in the query.
     */
    fun buildPaymentRequestUri(
        address: String,
        amountDisplay: String? = null,
        memo: String? = null,
    ): String? {
        val addr = address.trim()
        if (addr.isEmpty() || addr.length > MAX_ADDRESS_LENGTH) return null
        if (addr.any { it.isISOControl() || it.isWhitespace() }) return null
        val amountTrimmed =
            amountDisplay
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        if (amountTrimmed != null && parseAtomicDrk(amountTrimmed) == null) {
            return null
        }
        val memoNormalized =
            memo
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.takeIf {
                    DarkfiPaymentMemo.utf8Size(it) <= DarkfiPaymentMemo.MAX_BYTES &&
                        it.none(Char::isISOControl)
                }
        val queryBuilder = Uri.Builder()
        var hasQuery = false
        if (amountTrimmed != null) {
            queryBuilder.appendQueryParameter(AMOUNT_QUERY, amountTrimmed)
            hasQuery = true
        }
        if (memoNormalized != null) {
            val encoded =
                Base64.encodeToString(memoNormalized.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            queryBuilder.appendQueryParameter(MEMO_QUERY, encoded)
            hasQuery = true
        }
        val builder = StringBuilder(SCHEME).append(':').append(addr)
        if (hasQuery) {
            queryBuilder.build().encodedQuery?.takeIf { it.isNotEmpty() }?.let { encodedQuery ->
                builder.append('?').append(encodedQuery)
            }
        }
        return builder.toString()
    }

    data class SendDeepLinkData(
        val address: String,
        val amount: Long?,
        val memo: String?,
    )

    private fun parseAtomicDrk(display: String): Long? {
        return runCatching {
            val bd = BigDecimal(display.trim())
            if (bd <= BigDecimal.ZERO) return null
            bd.movePointRight(8).setScale(0, RoundingMode.DOWN).longValueExact()
        }.getOrNull()
    }
}

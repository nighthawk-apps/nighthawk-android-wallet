package com.nighthawkapps.lib.android.global

import android.net.Uri
import android.util.Base64
import androidx.core.net.toUri
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiAmountParser
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiPaymentMemo
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.android.ui.common.AMOUNT_QUERY
import com.nighthawkapps.lib.android.ui.common.MEMO_QUERY
import com.nighthawkapps.lib.android.ui.common.TOKEN_QUERY

object DeepLinkUtil {
    private const val SCHEME = "drk"

    /** Read, never written. iOS and desktop read both too. */
    private val READABLE_SCHEMES = setOf(SCHEME, "darkfi")
    private const val MAX_ADDRESS_LENGTH = 256

    fun isNighthawkCard(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "nighthawk") return false
        val host = uri.host?.lowercase()
        val raw = uri.toString().lowercase()
        return host == "card" ||
            host == "contact" ||
            raw.startsWith("nighthawk://card") ||
            raw.startsWith("nighthawk://contact")
    }

    fun getSendDeepLinkData(uri: Uri): SendDeepLinkData? {
        // sample deep link: drk:<address>?amount=0.001&memo=c2RrZmp3cw
        return try {
            if (uri.scheme?.lowercase() !in READABLE_SCHEMES) return null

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
            val params = queryParameters(queryString.orEmpty()) ?: return null

            // This wallet would pay the request in DRK.
            val token = params[TOKEN_QUERY]
            if (!token.isNullOrBlank() && !token.equals("DRK", ignoreCase = true)) return null

            val amountParam = params[AMOUNT_QUERY]
            val amountAtomic =
                if (amountParam.isNullOrBlank()) {
                    null
                } else {
                    val atomic = parseAtomicDrk(amountParam) ?: return null
                    if (atomic <= 0L || atomic > DarkfiAmountParser.MAX_SUPPLY_ATOMIC) return null
                    atomic
                }

            val memoParam = params[MEMO_QUERY]
            val memo =
                if (memoParam.isNullOrBlank()) {
                    null
                } else {
                    runCatching {
                        // Some wallets use the alphabet for URLs.
                        val standard = memoParam.replace('-', '+').replace('_', '/')
                        Base64.decode(standard, Base64.DEFAULT).decodeToString(throwOnInvalidSequence = true)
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
     * The query by lowercase name. Null when a name comes twice, because then two wallets could read
     * two different amounts. A `+` stays a `+`: it is part of the base64 of a memo.
     */
    private fun queryParameters(query: String): Map<String, String>? {
        val pairs =
            query.split('&').filter { it.isNotEmpty() }.map { pair ->
                Uri.decode(pair.substringBefore('=')).lowercase() to Uri.decode(pair.substringAfter('=', ""))
            }
        return pairs.toMap().takeIf { it.size == pairs.size }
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
        val amount = amountDisplay?.trim()?.takeIf { it.isNotEmpty() }
        // The wallet that opens the link refuses any other amount.
        val payable = 1..DarkfiAmountParser.MAX_SUPPLY_ATOMIC
        if (amount != null && parseAtomicDrk(amount)?.takeIf { it in payable } == null) {
            return null
        }
        // The keypad also types "7." and ".5", which not every wallet reads.
        val amountPlain = amount?.let(DarkfiAmountParser::parseDisplayAmountToDrkString)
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
        if (amountPlain != null) {
            queryBuilder.appendQueryParameter(AMOUNT_QUERY, amountPlain)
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

    private fun parseAtomicDrk(display: String): Long? = DarkfiAmountParser.parseDisplayAmountToAtomic(display)
}

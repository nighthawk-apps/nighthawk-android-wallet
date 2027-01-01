package com.nighthawkapps.lib.android.global

import android.net.Uri
import android.util.Base64
import com.nighthawkapps.lib.android.sdk.chat.ChatInvoices
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiAmountParser
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiPaymentMemo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DeepLinkUtilTest {
    @Test
    fun acceptsAddressOnlyDrkLink() {
        val data = DeepLinkUtil.getSendDeepLinkData(Uri.parse("drk:drk_u1abc"))
        assertNotNull(data)
        assertEquals("drk_u1abc", data!!.address)
        assertNull(data.amount)
        assertNull(data.memo)
    }

    @Test
    fun acceptsAmountAndMemoQueryParams() {
        val data = DeepLinkUtil.getSendDeepLinkData(Uri.parse("drk:drk_u1abc?amount=0.001&memo=YWFh"))
        assertNotNull(data)
        assertEquals("drk_u1abc", data!!.address)
        assertNotNull(data.amount)
        assertEquals("aaa", data.memo)
    }

    @Test
    fun rejectsNonDrkScheme() {
        assertNull(DeepLinkUtil.getSendDeepLinkData(Uri.parse("https://example.com?amount=1")))
    }

    /** Scan and OS deep links both treat card and contact URIs as Nighthawk contact cards. */
    @Test
    fun isNighthawkCard_acceptsCardAndContactUris() {
        assertEquals(true, DeepLinkUtil.isNighthawkCard(Uri.parse("nighthawk://card?v=2&k=abc")))
        assertEquals(true, DeepLinkUtil.isNighthawkCard(Uri.parse("nighthawk://contact?k=abc")))
        assertEquals(true, DeepLinkUtil.isNighthawkCard(Uri.parse("NIGHTHAWK://CONTACT?k=abc")))
        assertEquals(false, DeepLinkUtil.isNighthawkCard(Uri.parse("drk:abc")))
        assertEquals(false, DeepLinkUtil.isNighthawkCard(Uri.parse("https://example.com")))
    }

    @Test
    fun rejectsInvalidAmount() {
        assertNull(DeepLinkUtil.getSendDeepLinkData(Uri.parse("drk:drk_u1abc?amount=-1")))
        assertNull(DeepLinkUtil.getSendDeepLinkData(Uri.parse("drk:drk_u1abc?amount=1.123456789")))
        assertNull(DeepLinkUtil.buildPaymentRequestUri("drk_u1abc", "1.123456789"))
        assertNull(DeepLinkUtil.getSendDeepLinkData(Uri.parse("drk:drk_u1abc?amount=1e2")))
        assertNull(DeepLinkUtil.getSendDeepLinkData(Uri.parse("drk:drk_u1abc?amount=1e999999999")))
    }

    /** The chat card is all the user sees of a link, so it must name what Pay fills in, or not appear. */
    @Test
    fun aChatCardNeverNamesAnotherAmountThanPayFillsIn() {
        assertEquals("2", ChatInvoices.parse("drk:drk_u1abc?amount=2&token=DRK")?.amount)
        val misleading =
            listOf(
                "drk:drk_u1abc?amount=1000&amount=1",
                "drk:drk_u1abc?amount=1000&AMOUNT=1",
                "drk:drk_u1abc?amount=1000#&amount=1",
                "drk:drk_u1abc?amount=5&token=JUNK",
            )
        misleading.forEach { link ->
            val card = ChatInvoices.parse(link) ?: return@forEach
            val shown = "${card.amount?.let(DarkfiAmountParser::parseDisplayAmountToAtomic)} ${card.token ?: "DRK"}"
            assertEquals(link, "${DeepLinkUtil.getSendDeepLinkData(Uri.parse(link))?.amount} DRK", shown)
        }
    }

    /** Every field, for links that other wallets write in other ways. */
    @Test
    fun aChatCardSaysWhatPayFillsIn() {
        val queries =
            listOf("", "?amount=7.", "?amount=.5", "?amount=abc", "?amount=21000001", "?amount=%37", "?%61mount=3") +
                listOf("coffee", "YT5+Yj8+", "YT5-Yj8-", "YT5%2BYj8%2B", "YWFh", "/w==", "Cg==").map { "?memo=$it" }
        for (link in listOf("drk", "DRK", "darkfi").flatMap { scheme -> queries.map { "$scheme:drk_u1abc$it" } }) {
            val card = ChatInvoices.parse(link)
            val shown =
                card?.let {
                    val amount = it.amount?.let(DarkfiAmountParser::parseDisplayAmountToAtomic)
                    DeepLinkUtil.SendDeepLinkData(it.address, amount, it.memo)
                }
            assertEquals(link, DeepLinkUtil.getSendDeepLinkData(Uri.parse(link)), shown)
        }
    }

    @Test
    fun acceptsMaxUtf8Memo() {
        val memo = "x".repeat(DarkfiPaymentMemo.MAX_BYTES)
        val b64 = Base64.encodeToString(memo.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val data = DeepLinkUtil.getSendDeepLinkData(Uri.parse("drk:drk_u1abc?memo=$b64"))
        assertEquals(memo, data!!.memo)
    }

    @Test
    fun roundTripsPaymentRequestUri() {
        val uri = DeepLinkUtil.buildPaymentRequestUri("drk_u1abc", "0.001", "aaa")
        assertNotNull(uri)
        val data = DeepLinkUtil.getSendDeepLinkData(Uri.parse(uri))
        assertEquals("drk_u1abc", data!!.address)
        assertNotNull(data.amount)
        assertEquals("aaa", data.memo)
    }

    @Test
    fun rejectsOversizedMemo() {
        val memo = "x".repeat(DarkfiPaymentMemo.MAX_BYTES + 1)
        val b64 = Base64.encodeToString(memo.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val data = DeepLinkUtil.getSendDeepLinkData(Uri.parse("drk:drk_u1abc?memo=$b64"))
        assertNotNull(data)
        assertEquals("drk_u1abc", data!!.address)
        assertNull(data.memo)
    }

    @Test
    fun roundTripsBase64MemoWithPlusSlashEqualsAndTrimmedAmount() {
        // Base64("ab>cd?e") == "YWI+Y2Q/ZQ==" — exercises '+', '/', and '=' in query params.
        val memo = "ab>cd?e"
        val expectedB64 = Base64.encodeToString(memo.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        assertEquals("YWI+Y2Q/ZQ==", expectedB64)

        val uri = DeepLinkUtil.buildPaymentRequestUri("drk_u1abc", "  0.001  ", memo)
        assertNotNull(uri)
        assertEquals(true, uri!!.contains("amount=0.001"))
        assertEquals(false, uri.contains("amount=%20"))
        assertEquals(true, uri.contains("%2B"))
        assertEquals(true, uri.contains("%2F"))
        assertEquals(true, uri.contains("%3D"))

        val data = DeepLinkUtil.getSendDeepLinkData(Uri.parse(uri))
        assertNotNull(data)
        assertEquals("drk_u1abc", data!!.address)
        assertEquals(100_000L, data.amount)
        assertEquals(memo, data.memo)
    }

    /** Two amounts in one link: one wallet would pay the first and another the second. */
    @Test
    fun aLinkThatNamesAnAmountTwiceIsRefused() {
        assertNull(DeepLinkUtil.getSendDeepLinkData(Uri.parse("drk:addr?amount=1&amount=1000")))
        assertNull(DeepLinkUtil.getSendDeepLinkData(Uri.parse("drk:addr?amount=1&AMOUNT=1000")))
    }

    /** The amount would leave the wallet in DRK. */
    @Test
    fun aRequestForAnotherTokenIsRefused() {
        assertNull(DeepLinkUtil.getSendDeepLinkData(Uri.parse("drk:addr?amount=1&token=GOLD")))
        assertEquals("addr", DeepLinkUtil.getSendDeepLinkData(Uri.parse("drk:addr?amount=1&token=drk"))?.address)
    }

    /** Some wallets do not escape the `+` of base64. It must not become a space. */
    @Test
    fun aMemoWithAPlusIsReadUnescaped() {
        val memo = "a>~b?>"
        for (encoded in listOf("YT5+Yj8+", "YT5-Yj8-")) {
            assertEquals(memo, DeepLinkUtil.getSendDeepLinkData(Uri.parse("drk:addr?memo=$encoded"))?.memo)
        }
        // Plain text is not a memo. Decoded all the same, it would show as garbage.
        assertNull(DeepLinkUtil.getSendDeepLinkData(Uri.parse("drk:addr?memo=coffee"))?.memo)
    }

    @Test
    fun aRequestIsMadeOnlyForAnAmountThatTheOtherWalletAccepts() {
        assertNull(DeepLinkUtil.buildPaymentRequestUri("addr", "0"))
        assertNull(DeepLinkUtil.buildPaymentRequestUri("addr", "21000001"))
        assertEquals("drk:addr?amount=7", DeepLinkUtil.buildPaymentRequestUri("addr", "7."))
        assertEquals("drk:addr?amount=0.5", DeepLinkUtil.buildPaymentRequestUri("addr", ".5"))
        val link = checkNotNull(DeepLinkUtil.buildPaymentRequestUri("addr", "21000000"))
        assertEquals(21_000_000L * 100_000_000L, DeepLinkUtil.getSendDeepLinkData(Uri.parse(link))?.amount)
    }
}

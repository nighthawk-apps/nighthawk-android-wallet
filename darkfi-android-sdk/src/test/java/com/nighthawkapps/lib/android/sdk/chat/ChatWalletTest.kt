package com.nighthawkapps.lib.android.sdk.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatWalletTest {
    @Test
    fun invoice_parsesAmountMemoAndToken() {
        val raw = "pay drk:drk1abc?amount=1.5&memo=bHVuY2g&token=DRK thanks"
        val invoice = ChatInvoices.find(raw)
        assertNotNull(invoice)
        assertEquals("drk1abc", invoice.address)
        assertEquals("1.5", invoice.amount)
        assertEquals("lunch", invoice.memo)
        assertEquals("DRK", invoice.token)
    }

    /** Pay reads the first amount and always pays in DRK, so a card would name another payment. */
    @Test
    fun aLinkThatPayReadsDifferently_getsNoCard() {
        val queries = listOf("amount=1000&amount=1", "amount=1000&AMOUNT=1", "amount=5&token=JUNK")
        val links = queries.map { "drk:drk1abc?$it" }
        assertEquals(listOf(null, null, null), links.map(ChatInvoices::parse))
        assertEquals(listOf(false, false, false), links.map(::isOnlyChatPayment))
    }

    /** Pay refuses these amounts, so a card would have a button that does nothing. */
    @Test
    fun anAmountThatPayRefuses_getsNoCard() {
        listOf("abc", "-1", "0", "1e3", "21000001", "1.123456789").forEach {
            assertNull(ChatInvoices.parse("drk:drk1abc?amount=$it"), it)
        }
        assertEquals("7", ChatInvoices.parse("drk:drk1abc?amount=7.")?.amount)
    }

    @Test
    fun aMemo_isShownAsPayFillsItIn() {
        listOf("YT5+Yj8+", "YT5-Yj8-", "YT5%2BYj8%2B").forEach {
            assertEquals("a>~b?>", ChatInvoices.parse("drk:drk1abc?memo=$it")?.memo, it)
        }
        // Pay leaves out text that is not base64.
        val plain = ChatInvoices.parse("drk:drk1abc?memo=coffee")
        assertNotNull(plain)
        assertNull(plain.memo)
    }

    @Test
    fun receipt_roundTripsPhase() {
        val encoded =
            ChatReceiptCodec.encode(
                ChatReceipt(
                    id = "r1",
                    phase = ChatReceiptPhase.Pending,
                    amount = "0.5",
                    address = "drk1abc",
                    memo = "tip",
                    txId = null,
                ),
            )
        val parsed = ChatReceiptCodec.parse(encoded)
        assertNotNull(parsed)
        assertEquals(ChatReceiptPhase.Pending, parsed.phase)
        assertEquals("tip", parsed.memo)
        assertNull(parsed.txId)
    }

    @Test
    fun aReceiptTooLongForOneMessage_leavesOutTheMemo() {
        val receipt =
            ChatReceipt(
                id = "6f1c0f0e-5a3e-4c8e-9a51-3f2f1f0f7a11",
                phase = ChatReceiptPhase.Broadcasted,
                amount = "1.5",
                address = "fRGoBKrJuxKutPqQVGu6Mpp94uEREg6yDG9MZponXoJ1KzMGEeSAtjxm",
                memo = "x".repeat(255),
                txId = "a".repeat(64),
            )
        val encoded = ChatReceiptCodec.encode(receipt)
        assertTrue(encoded.length <= 512)
        assertEquals(receipt.copy(memo = null), ChatReceiptCodec.parse(encoded))
    }

    @Test
    fun notification_skipsSelfEchoAndReplay() {
        val now = 1_000_000L
        assertFalse(
            ChatNotificationPolicy.shouldAlert(
                isOutgoing = true,
                ownNick = "hawk",
                nick = "hawk",
                timestampMs = now,
                nowMs = now,
            ),
        )
        assertFalse(
            ChatNotificationPolicy.shouldAlert(
                isOutgoing = false,
                ownNick = "hawk",
                nick = "Hawk",
                timestampMs = now,
                nowMs = now,
            ),
        )
        assertFalse(
            ChatNotificationPolicy.shouldAlert(
                isOutgoing = false,
                ownNick = "hawk",
                nick = "alice",
                timestampMs = now - ChatNotificationPolicy.FRESH_MS - 1,
                nowMs = now,
            ),
        )
        assertTrue(
            ChatNotificationPolicy.shouldAlert(
                isOutgoing = false,
                ownNick = "hawk",
                nick = "alice",
                timestampMs = now - 1_000,
                nowMs = now,
            ),
        )
    }

    @Test
    fun linkGuard_onlyClearnetHttp() {
        assertTrue(ChatLinkGuard.isClearnetHttp("https://dark.fi/docs"))
        assertTrue(ChatLinkGuard.isClearnetHttp("http://example.com"))
        assertFalse(ChatLinkGuard.isClearnetHttp("fud://abc"))
    }

    @Test
    fun invite_roundTripAndSafetyNumberStable() {
        val contact =
            NighthawkContact(
                id = "alice",
                nickname = "alice",
                dmPublicKey = "pubkey",
                walletAddress = "drk1abc",
            )
        val uri = NighthawkContacts.inviteUri(contact)
        assertNotNull(uri)
        assertEquals("drk:drk1abc", uri)
        val parsed = NighthawkContacts.parseInvite(uri!!)
        assertNotNull(parsed)
        assertEquals("drk1abc", parsed!!.walletAddress)
        assertNull(NighthawkContacts.inviteUri(contact.copy(walletAddress = null)))
        assertEquals(
            NighthawkContacts.safetyNumber("pubkey", "drk1abc"),
            NighthawkContacts.safetyNumber("pubkey", "drk1abc"),
        )
    }

    @Test
    fun delivery_prefixes() {
        assertEquals(ChatDeliveryState.Queued, ChatDeliveryLabel.from("queued-1", true))
        assertEquals(ChatDeliveryState.Sending, ChatDeliveryLabel.from("local-1", true))
        assertEquals(ChatDeliveryState.Failed, ChatDeliveryLabel.from("failed-1", true))
        assertEquals(ChatDeliveryState.Relayed, ChatDeliveryLabel.from("evt", true))
        assertNull(ChatDeliveryLabel.from("evt", false))
        assertEquals(ChatDeliveryState.Relayed, ChatDeliveryLabel.from("nhmsg:0123456789abcdef", true))
        assertEquals(
            ChatDeliveryState.Delivered,
            ChatDeliveryLabel.from("nhmsg:0123456789abcdef", true, setOf("0123456789abcdef")),
        )
        assertNull(ChatDeliveryLabel.from("nhmsg:0123456789abcdef", false, setOf("0123456789abcdef")))
    }

    @Test
    fun aLoneLinkOrReceipt_isShownAsItsCardOnly() {
        val link = "drk:fRGoBKrJuxKutPqQVGu6Mpp94uEREg6yDG9MZponXoJ1KzMGEeSAtjxm?amount=2"
        val receipt = "${ChatReceiptCodec.PREFIX}|broadcasted|r-1|2|fRGo|-|-"
        assertEquals(listOf(true, true), listOf(link, " $receipt ").map(::isOnlyChatPayment))
        assertEquals(listOf(false, false), listOf("for the coffee $link", "hello").map(::isOnlyChatPayment))
    }
}

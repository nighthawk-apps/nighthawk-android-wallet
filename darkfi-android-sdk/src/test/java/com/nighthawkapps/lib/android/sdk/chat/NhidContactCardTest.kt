package com.nighthawkapps.lib.android.sdk.chat

import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircDmPubkeyParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NhidContactCardTest {
    private val sampleDmPubkey = "11111111111111111111111111111111"
    private val sampleNhidAlice = "nhid1alice9x8w7v6u5t4s3r2q1p0onmlkjihgfedcba"
    private val sampleNhidBob = "nhid1bob0z9y8x7w6v5u4t3s2r1q0ponmlkjihgfedcba"

    @Test
    fun formatContactCard_withoutRoot_sharesAnUnsignedLegacyContact() {
        val card =
            NhidBridge.formatContactCard(
                dmPublicKeyBase58 = sampleDmPubkey,
                nick = "Alice",
                dmEpoch = 2,
            )

        // Nothing to sign without an NHID root: never an unsigned nighthawk://card.
        assertTrue(card.startsWith("nighthawk://contact?"))
        assertFalse(card.contains("drk:", ignoreCase = true))
        // No ML-KEM key, so no ratchet advertised.
        assertFalse(card.contains("dr=1"))

        val parsed = NhidBridge.parseContactCard(card)
        assertNotNull(parsed)
        assertEquals("legacy_contact_uri", parsed.sourceKind)
        assertEquals(sampleDmPubkey, parsed.dmPublicKeyBase58)
        assertEquals("Alice", parsed.nick)
        assertFalse(parsed.signatureVerified)
        assertNull(parsed.pqPublicB64)
    }

    @Test
    fun unsignedContactUri_cannotClaimAnNhidEpochOrCapabilities() {
        val forged =
            "nighthawk://contact?k=$sampleDmPubkey&n=Bob&nhid=$sampleNhidBob&e=9&cap=dm,dr,pq,rtc-audio&dr=1"
        val parsed = NhidBridge.parseContactCard(forged)
        assertNotNull(parsed)
        assertEquals(sampleDmPubkey, parsed.dmPublicKeyBase58)
        assertEquals("Bob", parsed.nick)
        assertNull(parsed.nhId)
        assertNull(parsed.dmEpoch)
        assertEquals(listOf("dm"), parsed.capabilities)
        assertFalse(parsed.signatureVerified)
        assertNull(parsed.pqPublicB64)
    }

    @Test
    fun extractCardUri_findsThePostedSignedCard() {
        val uri = "nighthawk://card?v=2&id=$sampleNhidBob&k=$sampleDmPubkey&sig=AbC-_9"
        assertEquals(uri, NhidBridge.extractCardUri("my card: $uri."))
        assertNull(NhidBridge.extractCardUri("nighthawk://contact?k=$sampleDmPubkey"))
    }

    /** Signed cards (URI or JSON) are blackhawk's call alone; without it they never parse. */
    @Test
    fun signedCards_areRejectedWithoutTheNativeVerifier() {
        val unsignedCardUri = "nighthawk://card?id=$sampleNhidBob&k=$sampleDmPubkey&e=3&cap=dm&ts=1&n=Bob"
        assertNull(NhidBridge.parseContactCard(unsignedCardUri))
        val jsonCard = """{"id":"$sampleNhidBob","k":"$sampleDmPubkey","e":3,"cap":["dm"],"ts":1,"sig":"AA"}"""
        assertNull(NhidBridge.parseContactCard(jsonCard))
    }

    @Test
    fun parseContactCard_parsesLegacyFormatsAndInvoices() {
        val legacyContact =
            DarkircDmPubkeyParser.formatContactCard(sampleDmPubkey, nick = "Carol", ratchetCapable = true)
        val parsedContact = NhidBridge.parseContactCard(legacyContact)
        assertNotNull(parsedContact)
        assertEquals("legacy_contact_uri", parsedContact.sourceKind)
        assertEquals(sampleDmPubkey, parsedContact.dmPublicKeyBase58)
        assertEquals("Carol", parsedContact.nick)
        // Unsigned imports carry no ML-KEM key, so they are plain saltbox contacts.
        assertNull(parsedContact.pqPublicB64)

        val shareLine = DarkircDmPubkeyParser.formatShareLine(sampleDmPubkey)
        val parsedShare = NhidBridge.parseContactCard(shareLine)
        assertNotNull(parsedShare)
        assertEquals("share_line", parsedShare.sourceKind)
        assertEquals(sampleDmPubkey, parsedShare.dmPublicKeyBase58)
        assertNull(parsedShare.pqPublicB64)

        val parsedRaw = NhidBridge.parseContactCard(sampleDmPubkey)
        assertNotNull(parsedRaw)
        assertEquals("raw_dm_key", parsedRaw.sourceKind)
        assertEquals(sampleDmPubkey, parsedRaw.dmPublicKeyBase58)

        val parsedInvoice = NhidBridge.parseContactCard("drk:drk1exampleaddress123")
        assertNotNull(parsedInvoice)
        assertEquals("wallet_invoice", parsedInvoice.sourceKind)
        assertEquals("drk1exampleaddress123", parsedInvoice.walletAddress)
        assertNull(DarkircDmPubkeyParser.parseCard("drk:drk1exampleaddress123"))
    }

    @Test
    fun safetyNumberForNhids_isSymmetricAndFormatted() {
        val ab = NhidBridge.safetyNumberForNhids(sampleNhidAlice, sampleNhidBob)
        val ba = NhidBridge.safetyNumberForNhids(sampleNhidBob, sampleNhidAlice)
        assertEquals(ab, ba)

        val groups = ab.split(" ")
        assertEquals(10, groups.size)
        assertTrue(groups.all { it.length == 5 && it.all(Char::isDigit) })

        val ac = NhidBridge.safetyNumberForNhids(sampleNhidAlice, "nhid1charlie0000000000")
        assertNotEquals(ab, ac)
    }

    @Test
    fun deriveRootFromWalletMnemonic_returnsNullWhenFfiAbsent() {
        val words = List(22) { "abandon" }
        assertNull(NhidBridge.deriveRootFromWalletMnemonic(words))
    }

    @Test
    fun defaultCapabilities_includeAudioAndVideo() {
        assertTrue(NhidBridge.DEFAULT_CAPABILITIES.containsAll(listOf("dm", "dr", "pq", "rtc-audio", "rtc-video")))
    }

    /**
     * A signed card the native verifier rejects (here: an old v1 card without an ML-KEM key) must
     * not be accepted by any fallback, or it would become a verified non-post-quantum contact.
     */
    @Test
    fun nativeVerdictOnSignedCardsIsFinal() {
        val rustNhid = "nhid1qyupvxfsu2zhgqck7htzn9ast94qllh84capzje2uz9g53p4cy2vuj6z4w9"
        val rustDmPub = "Edhj23NJGsp7VhWuBWvhr28ALakgFoeyDvPFS4MsyHR6"
        val v1Sig = "5IMyKUNp3vwaXfVr-6-kMuP4L_6Nbp7d8a2CS8KQTNipbKk9ex-9cOH1lFuHN-Podv6C1Dw9T9kNSr7O2MW9DA"
        val v1Card =
            "nighthawk://card?id=$rustNhid&k=$rustDmPub&e=1&cap=dm,dr,rtc-audio,rtc-video" +
                "&ts=1700000000&sig=$v1Sig&n=Alice"
        val rejecting = FakeProvider(parsed = null)
        assertNull(NhidBridge.parseContactCard(v1Card, rejecting))
        assertNull(NhidBridge.parseContactCard("Hey! Add me ($v1Card) thanks", rejecting))

        val verified =
            NhidParsedCard(
                sourceKind = "card_uri",
                nhId = rustNhid,
                dmPublicKeyBase58 = rustDmPub,
                dmEpoch = 1,
                nick = "Alice",
                capabilities = listOf("dm", "dr", "pq"),
                walletAddress = null,
                timestampUnix = 1_700_000_000L,
                signatureVerified = true,
                pqPublicB64 = "q-key",
            )
        assertEquals(verified, NhidBridge.parseContactCard(v1Card, FakeProvider(parsed = verified)))
    }

    /**
     * On a phone blackhawk parses unsigned links too, and its legacy parser still reports `dr=1`
     * as a capability. Whatever the native parse of an unsigned input carries, only the DM key,
     * nickname and wallet address survive.
     */
    @Test
    fun nativeUnsignedParseKeepsOnlyTheDmKey() {
        val forged = "nighthawk://contact?k=$sampleDmPubkey&n=Bob&dr=1"
        val native =
            NhidParsedCard(
                sourceKind = "legacy_contact_uri",
                nhId = sampleNhidBob,
                dmPublicKeyBase58 = sampleDmPubkey,
                dmEpoch = 9,
                nick = "Bob",
                capabilities = listOf("dm", "dr"),
                walletAddress = null,
                timestampUnix = null,
                signatureVerified = false,
                pqPublicB64 = "q-key",
            )
        val parsed = NhidBridge.parseContactCard(forged, FakeProvider(parsed = native))
        assertNotNull(parsed)
        assertEquals(sampleDmPubkey, parsed.dmPublicKeyBase58)
        assertEquals("Bob", parsed.nick)
        assertNull(parsed.nhId)
        assertNull(parsed.dmEpoch)
        assertNull(parsed.pqPublicB64)
        assertEquals(listOf("dm"), parsed.capabilities)
        assertFalse(parsed.signatureVerified)

        val invoice =
            native.copy(
                sourceKind = "wallet_invoice",
                dmPublicKeyBase58 = "",
                nick = null,
                walletAddress = "drk-address",
            )
        val parsedInvoice = NhidBridge.parseContactCard("drk:drk-address", FakeProvider(parsed = invoice))
        assertNotNull(parsedInvoice)
        assertEquals("drk-address", parsedInvoice.walletAddress)
        assertEquals(emptyList(), parsedInvoice.capabilities)
        assertNull(parsedInvoice.nhId)
    }

    private class FakeProvider(
        private val parsed: NhidParsedCard?,
    ) : NhidBridge.Provider {
        override fun nhidRootFromWalletMnemonic(words: List<String>): ByteArray? = null

        override fun deriveNhIdentity(
            nhidRoot: ByteArray,
            personaIndex: Int,
            dmEpoch: Int,
        ): NhidDerivedIdentity? = null

        override fun formatContactCard(
            nhidRoot: ByteArray,
            nick: String?,
            capabilities: List<String>,
            personaIndex: Int,
            dmEpoch: Int,
            timestampUnix: Long,
        ): String? = null

        override fun parseContactCard(raw: String): NhidParsedCard? = parsed

        override fun safetyNumberForNhids(
            localNhid: String,
            peerNhid: String,
        ): String? = null
    }
}

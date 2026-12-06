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
    fun formatAndParseContactCard_roundTripsWithCapabilitiesAndNoDrkAddress() {
        val card =
            NhidBridge.formatContactCard(
                nhId = sampleNhidAlice,
                dmPublicKeyBase58 = sampleDmPubkey,
                nick = "Alice",
                dmEpoch = 2,
            )

        assertTrue(card.startsWith("nighthawk://card?"))
        assertFalse(card.contains("drk:", ignoreCase = true))
        assertFalse(card.contains("darkfi:", ignoreCase = true))
        assertTrue(card.contains("rtc-audio"))
        assertTrue(card.contains("rtc-video"))

        val parsed = NhidBridge.parseContactCard(card)
        assertNotNull(parsed)
        assertEquals("card_uri", parsed.sourceKind)
        assertEquals(sampleNhidAlice, parsed.nhId)
        assertEquals(sampleDmPubkey, parsed.dmPublicKeyBase58)
        assertEquals(2, parsed.dmEpoch)
        assertEquals("Alice", parsed.nick)
        assertTrue(parsed.capabilities.containsAll(listOf("dm", "dr", "rtc-audio", "rtc-video")))
        assertTrue(parsed.ratchetCapable)
        assertNull(parsed.walletAddress)

        val dmParsed = DarkircDmPubkeyParser.parseCard(card)
        assertNotNull(dmParsed)
        assertEquals(sampleNhidAlice, dmParsed.nhId)
        assertEquals(sampleDmPubkey, dmParsed.publicKeyBase58)
        assertEquals(2, dmParsed.dmEpoch)
        assertEquals("Alice", dmParsed.nick)
        assertTrue(dmParsed.capabilities.contains("rtc-audio"))
        assertTrue(dmParsed.capabilities.contains("rtc-video"))
    }

    @Test
    fun parseContactCard_parsesJsonCard() {
        val jsonCard =
            """
            {
              "id": "$sampleNhidBob",
              "dm": "$sampleDmPubkey",
              "epoch": 3,
              "nick": "Bob",
              "capabilities": ["dm", "dr", "rtc-audio", "rtc-video"]
            }
            """.trimIndent()

        val parsed = NhidBridge.parseContactCard(jsonCard)
        assertNotNull(parsed)
        assertEquals("json_card", parsed.sourceKind)
        assertEquals(sampleNhidBob, parsed.nhId)
        assertEquals(sampleDmPubkey, parsed.dmPublicKeyBase58)
        assertEquals(3, parsed.dmEpoch)
        assertEquals("Bob", parsed.nick)
        assertTrue(parsed.capabilities.containsAll(listOf("dm", "dr", "rtc-audio", "rtc-video")))
        assertTrue(parsed.ratchetCapable)

        val dmParsed = DarkircDmPubkeyParser.parseCard(jsonCard)
        assertNotNull(dmParsed)
        assertEquals(sampleNhidBob, dmParsed.nhId)
        assertEquals(sampleDmPubkey, dmParsed.publicKeyBase58)
    }

    @Test
    fun parseContactCard_parsesLegacyFormatsAndInvoices() {
        val legacyContact = DarkircDmPubkeyParser.formatContactCard(sampleDmPubkey, nick = "Carol", ratchetCapable = true)
        val parsedContact = NhidBridge.parseContactCard(legacyContact)
        assertNotNull(parsedContact)
        assertEquals("legacy_contact_uri", parsedContact.sourceKind)
        assertEquals(sampleDmPubkey, parsedContact.dmPublicKeyBase58)
        assertEquals("Carol", parsedContact.nick)
        assertTrue(parsedContact.ratchetCapable)

        val shareLine = DarkircDmPubkeyParser.formatShareLine(sampleDmPubkey)
        val parsedShare = NhidBridge.parseContactCard(shareLine)
        assertNotNull(parsedShare)
        assertEquals("share_line", parsedShare.sourceKind)
        assertEquals(sampleDmPubkey, parsedShare.dmPublicKeyBase58)
        assertFalse(parsedShare.ratchetCapable)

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
        assertTrue(NhidBridge.DEFAULT_CAPABILITIES.containsAll(listOf("dm", "dr", "rtc-audio", "rtc-video")))
    }

    @Test
    fun rustGoldenSignedContactCard_verifiesEd25519AndRejectsTampering() {
        val rustNhid = "nhid1qyupvxfsu2zhgqck7htzn9ast94qllh84capzje2uz9g53p4cy2vuj6z4w9"
        val rustDmPub = "Edhj23NJGsp7VhWuBWvhr28ALakgFoeyDvPFS4MsyHR6"
        val rustSig = "5IMyKUNp3vwaXfVr-6-kMuP4L_6Nbp7d8a2CS8KQTNipbKk9ex-9cOH1lFuHN-Podv6C1Dw9T9kNSr7O2MW9DA"
        val goldenUri =
            "nighthawk://card?id=$rustNhid&k=$rustDmPub&e=1&cap=dm,dr,rtc-audio,rtc-video&ts=1700000000&sig=$rustSig&n=Alice"

        val parsed = NhidBridge.parseContactCard(goldenUri)
        assertNotNull(parsed)
        assertEquals("card_uri", parsed.sourceKind)
        assertEquals(rustNhid, parsed.nhId)
        assertEquals(rustDmPub, parsed.dmPublicKeyBase58)
        assertEquals(1, parsed.dmEpoch)
        assertEquals("Alice", parsed.nick)
        assertEquals(1_700_000_000L, parsed.timestampUnix)
        assertTrue(parsed.signatureVerified)
        assertTrue(parsed.ratchetCapable)
        assertNull(NhidBridge.diagnoseCardError(goldenUri))

        // Embedded inside a chat sentence still verifies.
        val embedded = NhidBridge.parseContactCard("Hey! Add me ($goldenUri) thanks")
        assertNotNull(embedded)
        assertTrue(embedded.signatureVerified)

        // JSON mirror with Rust canonical short keys verifies.
        val goldenJson =
            """{"id":"$rustNhid","k":"$rustDmPub","e":1,"cap":["dm","dr","rtc-audio","rtc-video"],"ts":1700000000,"sig":"$rustSig","n":"Alice"}"""
        val parsedJson = NhidBridge.parseContactCard(goldenJson)
        assertNotNull(parsedJson)
        assertTrue(parsedJson.signatureVerified)

        // Tampering epoch, nick, capabilities, or signature MUST fail closed.
        val tamperedEpoch = goldenUri.replace("&e=1&", "&e=2&")
        assertNull(NhidBridge.parseContactCard(tamperedEpoch))
        assertNotNull(NhidBridge.diagnoseCardError(tamperedEpoch))

        val tamperedNick = goldenUri.replace("&n=Alice", "&n=Mallory")
        assertNull(NhidBridge.parseContactCard(tamperedNick))

        val tamperedCap = goldenUri.replace("rtc-video", "rtc-screen")
        assertNull(NhidBridge.parseContactCard(tamperedCap))

        val tamperedSig = goldenUri.replace(rustSig, "A" + rustSig.drop(1))
        assertNull(NhidBridge.parseContactCard(tamperedSig))
    }
}

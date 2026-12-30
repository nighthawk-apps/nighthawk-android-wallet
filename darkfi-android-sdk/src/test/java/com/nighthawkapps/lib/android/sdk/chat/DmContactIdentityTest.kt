package com.nighthawkapps.lib.android.sdk.chat

import com.nighthawkapps.lib.android.sdk.chat.dm.DmConversationMeta
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DmContactIdentityTest {
    private val bobKey = "BobDmKey1111111111111111111111111111111111"
    private val forgedKey = "MalloryKey22222222222222222222222222222222"
    private val bobNhid = "nhid1bob0z9y8x7w6v5u4t3s2r1q0ponmlkjihgfedcba"

    private val bob =
        NighthawkContact(
            id = "bob",
            nickname = "Bob",
            dmPublicKey = bobKey,
            walletAddress = null,
            nhId = bobNhid,
            dmEpoch = 3,
            capabilities = listOf("dm", "dr", "pq", "omr4"),
            signatureVerified = true,
        )

    private fun saving(
        key: String,
        nhId: String?,
        dmEpoch: Int?,
        capabilities: List<String>,
        signatureVerified: Boolean = false,
    ) = bob.copy(
        dmPublicKey = key,
        nhId = nhId,
        dmEpoch = dmEpoch,
        capabilities = capabilities,
        signatureVerified = signatureVerified,
    )

    private val bobConversation = DmConversationMeta(contactLabel = "Bob", peerPublicKeyBase58 = bobKey, nhId = bobNhid)

    @Test
    fun anUnsignedLinkSavedOverBobsNicknameDoesNotKeepBobsNhid() {
        // What an unsigned nighthawk://contact? link yields after parsing: a DM key and nothing else.
        val identity =
            resolveDmContactIdentity(
                saving = saving(key = forgedKey, nhId = null, dmEpoch = null, capabilities = listOf("dm")),
                existingContact = bob,
                existingMeta = bobConversation,
            )
        assertNull(identity.nhId)
        assertNull(identity.dmEpoch)
        assertNull(identity.conversationNhId)
        assertEquals(listOf("dm"), identity.capabilities)
    }

    @Test
    fun aNewKeyWithNoCapabilitiesDoesNotInheritBobsEither() {
        val identity =
            resolveDmContactIdentity(
                saving = saving(key = forgedKey, nhId = null, dmEpoch = null, capabilities = emptyList()),
                existingContact = bob,
                existingMeta = bobConversation,
            )
        assertEquals(emptyList(), identity.capabilities)
        assertNull(identity.nhId)
    }

    @Test
    fun resavingTheSameKeyKeepsTheVerifiedIdentity() {
        val identity =
            resolveDmContactIdentity(
                saving = saving(key = " $bobKey ", nhId = null, dmEpoch = null, capabilities = emptyList()),
                existingContact = bob.copy(dmPublicKey = "$bobKey "),
                existingMeta = bobConversation,
            )
        assertEquals(bobNhid, identity.nhId)
        assertEquals(3, identity.dmEpoch)
        assertEquals(listOf("dm", "dr", "pq", "omr4"), identity.capabilities)
        assertEquals(bobNhid, identity.conversationNhId)
    }

    @Test
    fun aVerifiedCardForTheNewKeyBringsItsOwnIdentity() {
        val newNhid = "nhid1carol000000000000000000000000000000000"
        val identity =
            resolveDmContactIdentity(
                saving =
                    saving(
                        key = forgedKey,
                        nhId = newNhid,
                        dmEpoch = 1,
                        capabilities = listOf("dm", "pq", "omr4"),
                        signatureVerified = true,
                    ),
                existingContact = bob,
                existingMeta = bobConversation,
            )
        assertEquals(newNhid, identity.nhId)
        assertEquals(1, identity.dmEpoch)
        assertEquals(newNhid, identity.conversationNhId)
        assertEquals(listOf("dm", "pq", "omr4"), identity.capabilities)
    }

    @Test
    fun unsignedImportCannotClaimOmr4OrPq() {
        val identity =
            resolveDmContactIdentity(
                saving =
                    saving(
                        key = forgedKey,
                        nhId = "nhid1forged",
                        dmEpoch = 1,
                        capabilities = listOf("dm", "pq", "omr4"),
                        signatureVerified = false,
                    ),
                existingContact = null,
                existingMeta = null,
            )
        assertEquals(listOf("dm"), identity.capabilities)
        assertEquals(false, identity.signatureVerified)
    }

    @Test
    fun aConversationWithNoStoredKeyDoesNotLendItsNhid() {
        val identity =
            resolveDmContactIdentity(
                saving = saving(key = bobKey, nhId = null, dmEpoch = null, capabilities = listOf("dm")),
                existingContact = null,
                existingMeta = bobConversation.copy(peerPublicKeyBase58 = null),
            )
        assertNull(identity.conversationNhId)
        assertNull(identity.nhId)
    }

    /** The add-contact form in chat settings changes a name's key without going through addDmContact. */
    @Test
    fun aKeyChangedFromSettingsDropsTheOldNhidFromTheContactAndTheConversation() {
        val contact = bob.rekeyedTo(" $forgedKey ")
        val conversation = bobConversation.rekeyedTo(forgedKey)
        assertEquals(forgedKey, contact?.dmPublicKey)
        assertNull(contact?.nhId)
        assertNull(contact?.dmEpoch)
        assertEquals(emptyList(), contact?.capabilities)
        assertEquals(false, contact?.signatureVerified)
        assertEquals(forgedKey, conversation?.peerPublicKeyBase58)
        assertNull(conversation?.nhId)
        assertEquals("Bob", conversation?.contactLabel)
    }

    @Test
    fun theSameKeySavedAgainChangesNothing() {
        assertNull(bob.rekeyedTo("$bobKey "))
        assertNull(bobConversation.rekeyedTo(bobKey))
        // A conversation that never stored a key cannot vouch for this one.
        val unknownKey = bobConversation.copy(peerPublicKeyBase58 = null).rekeyedTo(bobKey)
        assertEquals(bobKey, unknownKey?.peerPublicKeyBase58)
        assertNull(unknownKey?.nhId)
    }

    @Test
    fun unsignedSameKeyResavePreservesVerifiedCapabilities() {
        val identity =
            resolveDmContactIdentity(
                saving = saving(key = bobKey, nhId = null, dmEpoch = null, capabilities = listOf("dm")),
                existingContact = bob.copy(capabilities = listOf("dm", "dr", "pq")),
                existingMeta = bobConversation,
            )
        assertEquals(bob.nhId, identity.nhId)
        assertEquals(listOf("dm", "dr", "pq"), identity.capabilities)
    }
}

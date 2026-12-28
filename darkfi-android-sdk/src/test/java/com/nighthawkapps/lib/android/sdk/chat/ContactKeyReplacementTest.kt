package com.nighthawkapps.lib.android.sdk.chat

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircContactCryptoConfig
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircCryptoManager
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircCryptoStore
import com.nighthawkapps.lib.android.sdk.chat.dm.DmConversationStore
import com.nighthawkapps.lib.uniffi.blackhawk.ParsedContactCard
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

/** Who may replace the key of a saved contact, and what happens to the messages that wait for the old key. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ContactKeyReplacementTest {
    private val app: Application
        get() = RuntimeEnvironment.getApplication() as Application

    private val mySecret = key(9)
    private val bobNhid = "nhid1bob0z9y8x7w6v5u4t3s2r1q0ponmlkjihgfedcba"
    private val malloryNhid = "nhid1mallory9y8x7w6v5u4t3s2r1q0ponmlkjihgfed"

    private lateinit var queueFile: File
    private lateinit var secureFile: File
    private lateinit var queue: DarkfiChatOutgoingQueueStore

    @Before
    fun setUp() {
        secureFile = File(app.filesDir, "test_contact_key_${System.nanoTime()}.preferences_pb")
        DarkfiChatSecureStore.setDataStoreForTesting(PreferenceDataStoreFactory.create(produceFile = { secureFile }))
        NighthawkContactStore.invalidate()
        queueFile = File.createTempFile("darkfi-contact-key-", ".json")
        queue = DarkfiChatOutgoingQueueStore(queueFile)
    }

    @After
    fun tearDown() {
        DarkfiChatSecureStore.setDataStoreForTesting(null)
        NighthawkContactStore.invalidate()
        runCatching { queueFile.delete() }
        runCatching { secureFile.delete() }
    }

    @Test
    fun anUnsignedKeyDoesNotReplaceTheKeyOfAVerifiedContact() =
        runTest {
            val controller = newController()
            controller.save("Bob", key(1), bobNhid, epoch = 3).getOrThrow()
            queueMessage("Bob")

            assertTrue(controller.save("Bob", key(2)).isFailure)
            assertTrue(controller.save("bob", key(2)).isFailure)

            assertBobIsUnchanged(epoch = 3)
        }

    @Test
    fun aSignedCardOfAnotherPersonDoesNotTakeOverAVerifiedContact() =
        runTest {
            val controller = newController()
            controller.save("Bob", key(1), bobNhid, epoch = 3).getOrThrow()
            queueMessage("Bob")

            assertTrue(controller.save("Bob", key(2), malloryNhid, epoch = 9).isFailure)

            assertBobIsUnchanged(epoch = 3)
        }

    @Test
    fun anOldCardDoesNotBringBackAnOldKey() =
        runTest {
            val controller = newController()
            controller.save("Bob", key(1), bobNhid, epoch = 3).getOrThrow()
            queueMessage("Bob")

            assertTrue(controller.save("Bob", key(2), bobNhid, epoch = 2).isFailure)
            assertTrue(controller.save("Bob", key(2), bobNhid, epoch = 3).isFailure)
            assertTrue(controller.save("Bob", key(2), bobNhid, epoch = null).isFailure)
            // Under another name the old key would still show Bob's safety number.
            assertTrue(controller.save("Bobby", key(2), bobNhid, epoch = 2).isFailure)

            assertBobIsUnchanged(epoch = 3)
        }

    @Test
    fun aKeyBelongsToOneNighthawkId() =
        runTest {
            val controller = newController()
            controller.save("Bob", key(1), bobNhid, epoch = 3).getOrThrow()
            queueMessage("Bob")

            assertTrue(controller.save("Bob", key(1), malloryNhid, epoch = 9).isFailure)
            assertTrue(controller.save("Mallory", key(1), malloryNhid, epoch = 9).isFailure)

            assertBobIsUnchanged(epoch = 3)
        }

    @Test
    fun aNewerCardOfTheSamePersonReplacesTheKeyAndDropsWhatWaitedForTheOldOne() =
        runTest {
            val controller = newController()
            controller.save("Bob", key(1), bobNhid, epoch = 3).getOrThrow()
            controller.save("Carol", key(5)).getOrThrow()
            queueMessage("Bob")
            queueMessage("Carol")

            controller.save("Bob", key(2), bobNhid, epoch = 4).getOrThrow()

            val bob = NighthawkContactStore.findByNick(app, "Bob")
            assertEquals(listOf(key(2), bobNhid, 4), listOf(bob?.dmPublicKey, bob?.nhId, bob?.dmEpoch))
            assertEquals(bobNhid, DmConversationStore.find(app, "Bob", key(2))?.nhId)
            assertEquals(listOf("Carol"), queue.loadAll().map { it.channelNormalized })
        }

    /** The address came with the old key. A payment to it may not reach who owns the new one. */
    @Test
    fun aNewKeyKeepsTheWalletAddressOnlyForTheSameNighthawkId() =
        runTest {
            val controller = newController()
            controller.save("Bob", key(1), bobNhid, epoch = 3).getOrThrow()
            controller.save("Carol", key(5)).getOrThrow()
            for (name in listOf("Bob", "Carol")) {
                val contact = checkNotNull(NighthawkContactStore.findByNick(app, name))
                NighthawkContactStore.upsert(app, contact.copy(walletAddress = "address-of-$name"))
            }

            controller.save("Bob", key(2), bobNhid, epoch = 4).getOrThrow()
            controller.save("Carol", key(9)).getOrThrow()

            assertEquals("address-of-Bob", NighthawkContactStore.findByNick(app, "Bob")?.walletAddress)
            assertNull(NighthawkContactStore.findByNick(app, "Carol")?.walletAddress)
        }

    @Test
    fun savingTheSameKeyAgainKeepsTheIdentityAndTheWaitingMessages() =
        runTest {
            val controller = newController()
            controller.save("Bob", key(1), bobNhid, epoch = 3).getOrThrow()
            queueMessage("Bob")

            controller.save("Bob", key(1)).getOrThrow()

            assertBobIsUnchanged(epoch = 3)
        }

    @Test
    fun anUnverifiedContactMayGetANewKeyAndItsWaitingMessagesGo() =
        runTest {
            val controller = newController()
            controller.save("Bob", key(1)).getOrThrow()
            queueMessage("Bob")

            controller.save("Bob", key(2), bobNhid, epoch = 0).getOrThrow()

            val contact = DarkircCryptoStore.load(app).contacts.single()
            assertEquals(key(2), contact.dmChachaPublicBase58)
            assertEquals(bobNhid, NighthawkContactStore.findByNick(app, "Bob")?.nhId)
            assertTrue(queue.loadAll().isEmpty())
        }

    /** Blackhawk reports the epoch and the time as unsigned numbers, which Kotlin does not see as [Number]. */
    @Test
    fun theEpochOfASignedCardSurvivesTheNativeParse() {
        fun parsed(epoch: ULong?) =
            NhidBridge.ReflectionProvider().mapParsedCard(
                ParsedContactCard(
                    sourceKind = "card_uri",
                    nhid = bobNhid,
                    dmPublicB58 = key(1),
                    pqPublicB64 = "q-key",
                    dmEpoch = epoch,
                    nick = "Bob",
                    capabilities = listOf("dm", "dr", "pq"),
                    walletAddress = null,
                    timestampUnix = 1_700_000_000uL,
                    signatureVerified = true,
                ),
            )
        assertEquals(7, parsed(7uL)?.dmEpoch)
        assertEquals(1_700_000_000L, parsed(7uL)?.timestampUnix)
        assertNull(parsed(null)?.dmEpoch)
        assertNull(parsed(ULong.MAX_VALUE)?.dmEpoch)
    }

    private fun assertBobIsUnchanged(epoch: Int) {
        val keys = DarkircCryptoStore.load(app).contacts.single()
        assertEquals("Bob" to key(1), keys.nick to keys.dmChachaPublicBase58)
        val bob = NighthawkContactStore.load(app).single()
        val identity = listOf(bob.nickname, bob.dmPublicKey, bob.nhId, bob.dmEpoch)
        assertEquals(listOf("Bob", key(1), bobNhid, epoch), identity)
        val conversation = DmConversationStore.loadAll(app).single()
        assertEquals(key(1) to bobNhid, conversation.peerPublicKeyBase58 to conversation.nhId)
        assertEquals(listOf("Bob"), queue.loadAll().map { it.channelNormalized })
    }

    private suspend fun DarkfiChatController.save(
        label: String,
        publicKey: String,
        nhId: String? = null,
        epoch: Int? = null,
    ): Result<Unit> =
        addDmContact(
            contactLabel = label,
            theirPublicBase58 = publicKey,
            mySecretBase58 = mySecret,
            nhId = nhId,
            dmEpoch = epoch,
        )

    private fun queueMessage(channel: String) =
        queue.enqueue(
            PendingOutgoingChatRecord(
                channelNormalized = channel,
                textSanitized = "for the old key",
                queuedAtEpochMs = 1L,
            ),
        )

    private fun TestScope.newController() =
        DarkfiChatController(
            scope = backgroundScope,
            appContext = app,
            outgoingQueue = queue,
            nativeGateway = StoringGateway,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )

    /** Stores contacts as [DarkircCryptoManager.saveContact] does, without the native registration. */
    private object StoringGateway : DarkircNativeGateway {
        override fun status(): String = "not_running"

        override fun connectionPhase(): String = "stopped"

        override fun cancelReconnectWork(context: Context) = Unit

        override fun scheduleReconnectWork(context: Context) = Unit

        override fun saveContact(
            context: Context,
            config: DarkircContactCryptoConfig,
        ) {
            val previous = DarkircCryptoStore.load(context).contacts.firstOrNull { it.nick == config.nick }
            DarkircCryptoStore.upsertContact(context, DarkircCryptoManager.mergePreservedPqKey(previous, config))
            forgetIdentityOfPreviousKey(
                context = context,
                nick = config.nick,
                newKey = config.dmChachaPublicBase58,
                myDmSecret = config.myDmChachaSecretBase58,
            )
        }
    }

    private companion object {
        /** Base58 of 32 bytes with that value. */
        val KEYS =
            mapOf(
                1 to "4vJ9JU1bJJE96FWSJKvHsmmFADCg4gpZQff4P3bkLKi",
                2 to "8qbHbw2BbbTHBW1sbeqakYXVKRQM8Ne7pLK7m6CVfeR",
                5 to "LbUiWL3xVV8hTFYBVdbTNrpDo41NKS6o3LHHuDzjfcY",
                9 to "cGfHiC6Kgg3FpFZvgwGcswsCRtp4aBP2fzuXRQPizuN",
            )

        fun key(value: Int): String = KEYS.getValue(value)
    }
}

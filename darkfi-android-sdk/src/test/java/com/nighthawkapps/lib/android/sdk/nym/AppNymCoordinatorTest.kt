package com.nighthawkapps.lib.android.sdk.nym

import android.app.Application
import android.content.Context
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatConnectionBridge
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatPreferences
import com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork
import com.nighthawkapps.lib.android.sdk.net.SessionTransport
import com.nighthawkapps.lib.android.sdk.tor.TorBootstrapUiState
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiWalletCoordinator
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The native proxy is not loaded under Robolectric; these cover the preference-driven paths. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class AppNymCoordinatorTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()

    @Before
    fun clearPrefs() {
        app
            .getSharedPreferences("darkfi_chat_transport", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        SessionTransport.clear()
        // A reconnect that another test asked for would be replayed to the handler of this one.
        DarkfiChatConnectionBridge.detach()
    }

    @After
    fun clearSessionOverride() {
        SessionTransport.clear()
    }

    @Test
    fun warmStart_skippedWhenWalletUsesTor() {
        DarkfiChatPreferences(app).privacyNetwork = PrivacyNetwork.Tor
        AppNymCoordinator.warmStartIfEnabled(app)
        assertEquals(TorBootstrapUiState.Disabled, AppNymCoordinator.bootstrapState.value)
    }

    @Test
    fun ensureReady_returnsNullWhenWalletIsDirect() =
        runBlocking {
            DarkfiChatPreferences(app).privacyNetwork = PrivacyNetwork.Direct
            assertNull(AppNymCoordinator.ensureReady(app))
            assertEquals(TorBootstrapUiState.Disabled, AppNymCoordinator.bootstrapState.value)
        }

    @Test
    fun ensureReady_failsClosedWhenProxyCannotStart() =
        runBlocking {
            // Default network is Nym; without the native library the start call throws.
            assertNull(AppNymCoordinator.ensureReady(app))
            assertEquals(TorBootstrapUiState.Failed, AppNymCoordinator.bootstrapState.value)
            assertEquals(PrivacyNetwork.Nym, DarkfiChatPreferences(app).privacyNetwork)
        }

    /**
     * Chat must not stay on a direct connection while the network chosen instead of it comes up: it
     * hears of the choice at once, and again when the wait is over.
     */
    @Test
    fun chatLeavesTheOldNetworkBeforeTheNewOneIsUp() {
        val seen = mutableListOf<PrivacyNetwork>()
        val prefs = DarkfiChatPreferences(app)
        prefs.privacyNetwork = PrivacyNetwork.Direct
        AppNymCoordinator.warmStartIfEnabled(app)
        DarkfiChatConnectionBridge.attach { seen += prefs.privacyNetwork }
        try {
            runBlocking {
                AppNymCoordinator.applyPrivacyNetwork(
                    app,
                    PrivacyNetwork.Nym,
                    DarkfiWalletCoordinator(app, flowOf(null), useNativeSynchronizer = false),
                )
            }
        } finally {
            DarkfiChatConnectionBridge.detach()
        }
        assertEquals(listOf(PrivacyNetwork.Nym, PrivacyNetwork.Nym), seen)
    }

    @Test
    fun disableFromSplash_isSessionOnly() {
        DarkfiChatPreferences(app).privacyNetwork = PrivacyNetwork.Nym
        AppNymCoordinator.disableFromSplash(app)
        assertEquals(PrivacyNetwork.Nym, DarkfiChatPreferences(app).privacyNetwork)
        assertEquals(PrivacyNetwork.Direct, SessionTransport.effective(DarkfiChatPreferences(app)))
        assertEquals(TorBootstrapUiState.Disabled, AppNymCoordinator.bootstrapState.value)
    }

    @Test
    fun disableFromSplash_blockedWhenDirectConnectionDisabled() {
        val prefs = DarkfiChatPreferences(app)
        prefs.disableDirectConnection = true
        prefs.privacyNetwork = PrivacyNetwork.Direct
        assertEquals(PrivacyNetwork.Nym, prefs.privacyNetwork)
        AppNymCoordinator.disableFromSplash(app)
        assertEquals(PrivacyNetwork.Nym, SessionTransport.effective(prefs))
    }
}

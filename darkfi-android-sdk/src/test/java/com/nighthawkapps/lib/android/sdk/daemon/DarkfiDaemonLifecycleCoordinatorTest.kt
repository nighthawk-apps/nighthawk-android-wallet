package com.nighthawkapps.lib.android.sdk.daemon

import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatPreferences
import com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiEndpoint
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiNetwork
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSyncStatus
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiWalletCoordinator
import com.nighthawkapps.lib.android.sdk.wallet.FakeDarkfiSynchronizer
import com.nighthawkapps.lib.android.sdk.wallet.PersistableDarkfiWallet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DarkfiDaemonLifecycleCoordinatorTest {
    private val context = RuntimeEnvironment.getApplication()
    private val opened = CopyOnWriteArrayList<FakeDarkfiSynchronizer>()

    /**
     * A rescan forgets the balance and starts at the wallet birthday. Repeated while the wallet
     * syncs, it kept every sync that takes longer than one interval from ending.
     */
    @Test
    fun reconnectingNeverScansTheChainAgain() {
        DarkfiChatPreferences(context).apply {
            privacyNetwork = PrivacyNetwork.Direct
            runEmbeddedDarkirc = false
        }
        val wallet =
            PersistableDarkfiWallet(
                seedPhrase = List(22) { "abandon" },
                network = DarkfiNetwork.Testnet,
                endpoint = DarkfiEndpoint.defaultForNetwork(DarkfiNetwork.Testnet),
                birthdayHeight = null,
            )
        val wallets =
            DarkfiWalletCoordinator(context, MutableStateFlow(wallet), useNativeSynchronizer = false) { _, _, _ ->
                FakeDarkfiSynchronizer(syncStatus = DarkfiSyncStatus.SYNCING).also { opened += it }
            }
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Default)
        val coordinator = DarkfiDaemonLifecycleCoordinator(context, reconnectIntervalMs = 20L, scope) { wallets }
        try {
            await { opened.isNotEmpty() }
            coordinator.onForeground()
            await { opened.sumOf { it.refreshCalls } >= 3 }
            coordinator.retryWalletConnectionIfDisconnected(force = true)
            await { opened.size == 2 && opened[1].refreshCalls > 0 }
            coordinator.restartConnection()
            await { opened.size == 3 && opened[2].refreshCalls > 0 }
        } finally {
            // Another test in this process would hear of its reconnects.
            runBlocking { job.cancelAndJoin() }
        }

        assertEquals(0, opened.sumOf { it.rescanCalls })
    }

    private fun await(done: () -> Boolean) {
        repeat(500) {
            shadowOf(context.mainLooper).idle()
            if (done()) return
            Thread.sleep(10)
        }
        assertTrue("timed out", done())
    }
}

package com.nighthawkapps.lib.android.ui.screen.home.model

import com.nighthawkapps.lib.android.sdk.wallet.DarkfiEndpoint
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiEndpointNetworkGuard
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiNetwork
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSyncStatus
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiWalletError
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.fixture.WalletSnapshotFixture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class WalletErrorUiTest {
    private val context = RuntimeEnvironment.getApplication()
    private val connection = "Disconnected"
    private val unknown = "Unknown cause"

    /** A lightwalletd host or URL in the cause must not appear on the status line. */
    @Test
    fun userFacingDetail_hidesLightwalletdHostAndUrl() {
        val error =
            DarkfiWalletError.Processor(
                IllegalStateException("lightwalletd unreachable at tcp://lwd.example:9067"),
            )
        val detail = WalletErrorUi.userFacingDetail(error, connection, unknown)
        assertEquals(connection, detail)
        assertFalse(detail.contains("lwd.example"))
        assertFalse(detail.contains("tcp://"))
        assertFalse(detail.contains("9067"))
    }

    /** Stack-trace snippets must never become the wallet error line. */
    @Test
    fun userFacingDetail_neverUsesStackTraceSnippet() {
        val thrown = RuntimeException()
        val error = DarkfiWalletError.Critical(thrown)
        val snippet = error.stackTraceSnippet().orEmpty()
        assertTrue(snippet.isNotBlank())
        val detail = WalletErrorUi.userFacingDetail(error, connection, unknown)
        assertEquals(unknown, detail)
        assertFalse(detail.contains("RuntimeException"))
        assertFalse(detail.contains("WalletErrorUiTest"))
    }

    /** IPv4 endpoints in exception text stay off the UI. */
    @Test
    fun userFacingDetail_hidesIpv4Endpoint() {
        val error =
            DarkfiWalletError.Setup(
                IllegalStateException("Failed to connect to 203.0.113.9:9067"),
            )
        val detail = WalletErrorUi.userFacingDetail(error, connection, unknown)
        assertEquals(connection, detail)
        assertFalse(detail.contains("203.0.113.9"))
    }

    /** A short cause with no host or stack can still be shown. */
    @Test
    fun userFacingDetail_keepsASafeCause() {
        val error = DarkfiWalletError.Submission(IllegalStateException("Broadcast rejected"))
        assertEquals(
            "Broadcast rejected",
            WalletErrorUi.userFacingDetail(error, connection, unknown),
        )
    }

    /**
     * Port-mismatch text names lightwalletd and the expected ports, but no host.
     * The unfixed looksSensitive treated lightwalletd as a secret and returned Disconnected.
     */
    @Test
    fun userFacingDetail_keepsPortMismatchMessage() {
        val mismatch =
            DarkfiEndpointNetworkGuard.validate(
                DarkfiNetwork.Mainnet,
                DarkfiEndpoint(host = "127.0.0.1", port = 9999, isTls = false),
            ) as DarkfiEndpointNetworkGuard.Result.Mismatch
        val message = DarkfiEndpointNetworkGuard.mismatchMessage(mismatch)
        assertTrue(message.contains("lightwalletd"))
        assertFalse(WalletErrorUi.looksSensitive(message))
        val error = DarkfiWalletError.Processor(IllegalStateException(message))
        assertEquals(message, WalletErrorUi.userFacingDetail(error, connection, unknown))
    }

    /**
     * Proto-mismatch text names lightwalletd and proto versions, but no host or URL.
     * It must stay on the status line instead of becoming Disconnected.
     */
    @Test
    fun userFacingDetail_keepsProtoMismatchMessage() {
        val message =
            "lightwalletd proto 4.0.0 does not match this wallet (3.0.0); " +
                "update the server or the app before syncing"
        assertFalse(WalletErrorUi.looksSensitive(message))
        val error = DarkfiWalletError.Processor(IllegalStateException(message))
        assertEquals(message, WalletErrorUi.userFacingDetail(error, connection, unknown))
    }

    /** The product word lightwalletd alone is not a host, URL, or stack frame. */
    @Test
    fun looksSensitive_plainLightwalletdWordIsSafe() {
        assertFalse(WalletErrorUi.looksSensitive("pick a lightwalletd endpoint"))
        assertFalse(WalletErrorUi.looksSensitive("Connecting to lightwallet server"))
    }

    /** File paths in exception text stay off the UI and are not labeled Disconnected. */
    @Test
    fun userFacingDetail_hidesFilePath() {
        val error =
            DarkfiWalletError.Setup(
                IllegalStateException("wallet db missing at /data/user/0/com.nighthawkapps/files/wallet.db"),
            )
        val detail = WalletErrorUi.userFacingDetail(error, connection, unknown)
        assertEquals(unknown, detail)
        assertFalse(detail.contains("/data/user/0"))
        assertFalse(detail.contains("Disconnected"))
        assertFalse(detail.contains("wallet.db"))
    }

    /** Compressed and bracketed IPv6 endpoints stay off the UI, with or without a port. */
    @Test
    fun userFacingDetail_hidesCompressedAndBracketedIpv6() {
        val causes =
            listOf(
                "Failed to connect to [2001:db8::1]:9067",
                "Failed to connect to [2001:db8::1]",
                "Failed to connect to 2001:db8::1",
                "peer [::1]:9067 timed out",
            )
        for (cause in causes) {
            val error = DarkfiWalletError.Processor(IllegalStateException(cause))
            val detail = WalletErrorUi.userFacingDetail(error, connection, unknown)
            assertEquals(cause, connection, detail)
            assertFalse(detail.contains("2001:db8"))
            assertFalse(detail.contains("::1"))
            assertTrue(WalletErrorUi.looksSensitive(cause))
        }
    }

    /** A bare lightwalletd hostname with no scheme or port stays off the UI. */
    @Test
    fun userFacingDetail_hidesBareHostname() {
        val cause = "Unable to resolve host testnet.lightwalletd.com"
        val error = DarkfiWalletError.Processor(IllegalStateException(cause))
        val detail = WalletErrorUi.userFacingDetail(error, connection, unknown)
        assertEquals(connection, detail)
        assertFalse(detail.contains("testnet.lightwalletd.com"))
        assertTrue(WalletErrorUi.looksSensitive("testnet.lightwalletd.com"))
        assertTrue(WalletErrorUi.looksSensitive(cause))
    }

    /** Home status must not call a missing wallet file Disconnected. */
    @Test
    fun walletDisplayValues_statusTextDoesNotCallFilePathDisconnected() {
        val pathError =
            DarkfiWalletError.Setup(
                IllegalStateException("wallet db missing at /data/user/0/com.nighthawkapps/files/wallet.db"),
            )
        val values =
            WalletDisplayValues.getNextValues(
                context,
                WalletSnapshotFixture.new(
                    status = DarkfiSyncStatus.ERROR,
                    walletError = pathError,
                ),
                updateAvailable = false,
            )
        assertFalse(values.statusText.contains("/data/user/0"))
        assertFalse(values.statusText.contains(context.getString(R.string.home_status_error_connection)))
        assertTrue(values.statusText.contains(context.getString(R.string.home_status_error_unknown)))
    }

    /** Home status must show the real port-mismatch sentence, not Disconnected. */
    @Test
    fun walletDisplayValues_statusTextKeepsPortMismatch() {
        val mismatch =
            DarkfiEndpointNetworkGuard.validate(
                DarkfiNetwork.Testnet,
                DarkfiEndpoint(host = "127.0.0.1", port = 9999, isTls = false),
            ) as DarkfiEndpointNetworkGuard.Result.Mismatch
        val message = DarkfiEndpointNetworkGuard.mismatchMessage(mismatch)
        val values =
            WalletDisplayValues.getNextValues(
                context,
                WalletSnapshotFixture.new(
                    status = DarkfiSyncStatus.ERROR,
                    walletError = DarkfiWalletError.Processor(IllegalStateException(message)),
                ),
                updateAvailable = false,
            )
        assertTrue(values.statusText.contains("port 9999"))
        assertTrue(values.statusText.contains("lightwalletd"))
        assertFalse(values.statusText.contains(context.getString(R.string.home_status_error_connection)))
    }

    /**
     * [WalletDisplayValues.getNextValues] is the home/wallet status line. It must not
     * print the raw host that the unfixed code copied from [DarkfiWalletError.causeMessage].
     */
    @Test
    fun walletDisplayValues_statusTextHidesHostAndStack() {
        val hostError =
            DarkfiWalletError.Processor(
                IllegalStateException("lightwalletd unreachable at tcp+tls://wallet.example:9067"),
            )
        val hostValues =
            WalletDisplayValues.getNextValues(
                context,
                WalletSnapshotFixture.new(
                    status = DarkfiSyncStatus.ERROR,
                    walletError = hostError,
                ),
                updateAvailable = false,
            )
        assertFalse(hostValues.statusText.contains("wallet.example"))
        assertFalse(hostValues.statusText.contains("tcp+tls://"))
        assertTrue(
            hostValues.statusText.contains(context.getString(R.string.home_status_error_connection)),
        )

        val stackError = DarkfiWalletError.Critical(RuntimeException())
        val stackValues =
            WalletDisplayValues.getNextValues(
                context,
                WalletSnapshotFixture.new(
                    status = DarkfiSyncStatus.ERROR,
                    walletError = stackError,
                ),
                updateAvailable = false,
            )
        val snippet = stackError.stackTraceSnippet().orEmpty()
        assertTrue(snippet.isNotBlank())
        assertFalse(stackValues.statusText.contains("RuntimeException"))
        assertTrue(
            stackValues.statusText.contains(context.getString(R.string.home_status_error_unknown)),
        )
    }

    /** The status-line source must not fall back to a stack-trace snippet. */
    @Test
    fun walletDisplayValues_sourceNeverReadsStackTraceSnippet() {
        val source =
            listOf(File("src/main"), File("ui-lib/src/main"))
                .first(File::isDirectory)
                .resolve(
                    "java/com/nighthawkapps/lib/android/ui/screen/home/model/WalletDisplayValues.kt",
                ).readText()
        assertFalse(source.contains("stackTraceSnippet"))
        assertFalse(source.contains("causeMessage()"))
        assertTrue(source.contains("WalletErrorUi.userFacingDetail"))
    }
}

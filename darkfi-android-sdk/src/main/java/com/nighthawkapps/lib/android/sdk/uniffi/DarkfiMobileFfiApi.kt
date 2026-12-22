package com.nighthawkapps.lib.android.sdk.uniffi

import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatIdentity
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatPreferences
import com.nighthawkapps.lib.android.sdk.net.LightwalletTlsPin
import com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork
import com.nighthawkapps.lib.android.sdk.net.SessionTransport
import com.nighthawkapps.lib.android.sdk.net.TorDarkfidEndpoint
import com.nighthawkapps.lib.android.sdk.net.TransportNative
import com.nighthawkapps.lib.android.sdk.nym.PlatformTls
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiNetwork
import com.nighthawkapps.lib.android.sdk.wallet.DrkWalletPassStore
import com.nighthawkapps.lib.android.sdk.wallet.DrkWalletPaths
import com.nighthawkapps.lib.android.sdk.wallet.PersistableDarkfiWallet
import com.nighthawkapps.lib.uniffi.blackhawk.DarkfiWalletHandle
import com.nighthawkapps.lib.uniffi.blackhawk.DarkfiWalletNativeException
import com.nighthawkapps.lib.uniffi.blackhawk.DrkBootstrapConfig
import java.io.File
import com.nighthawkapps.lib.uniffi.blackhawk.bridgePing as ffiBridgePing
import com.nighthawkapps.lib.uniffi.blackhawk.bridgeVersion as ffiBridgeVersion
import com.nighthawkapps.lib.uniffi.blackhawk.lightwalletChainTip as ffiLightwalletChainTip

private const val WALLET_OPEN_ATTEMPTS = 3
private const val WALLET_OPEN_BACKOFF_MS = 200L

/** Outcome when probing UniFFI + `libblackhawk` at runtime (JNA load). */
sealed interface DarkfiNativeProbe {
    /** Library loaded and a trivial FFI round-trip succeeded. */
    data object Ok : DarkfiNativeProbe

    /** `UnsatisfiedLinkError` — no `.so` in `jniLibs` or ABI mismatch. */
    data object MissingLibrary : DarkfiNativeProbe

    /** Linking worked but FFI failed (checksum / contract / unexpected error). */
    data class Broken(
        val throwable: Throwable
    ) : DarkfiNativeProbe

    companion object {
        fun run(): DarkfiNativeProbe =
            try {
                if (ffiBridgePing() == "pong") Ok else Broken(IllegalStateException("unexpected ping response"))
            } catch (e: NoClassDefFoundError) {
                Broken(e)
            } catch (ignored: UnsatisfiedLinkError) {
                // A missing .so for this ABI is an expected state, reported as MissingLibrary.
                MissingLibrary
            } catch (e: Throwable) {
                Broken(e)
            }
    }
}

/**
 * Kotlin façade over `com.nighthawkapps.lib.uniffi.blackhawk` (generated UniFFI).
 * Application code should depend on this object instead of generated types.
 *
 * Bootstrap fields for future **`Drk::new`** wiring are carried in [PersistableDarkfiWallet] until the
 * Rust crate links `bin/drk` (network, mnemonic, `darkfid` endpoint URL).
 */
object DarkfiMobileFfiApi {
    /** Serializes `Drk::new` so two callers cannot hold the same Fjall cache lock. */
    private val openLock = Any()

    /**
     * One native session per process. A second `Drk::new` hits `FjallError: Locked`,
     * and wiping then deletes the database the first session still has open.
     * [releaseWallet] drops it only after the last synchronizer closes.
     */
    private var liveHandle: DarkfiWalletHandle? = null
    private var liveUsers: Int = 0

    /** Semver of the Rust `darkfi-mobile-ffi` crate, or null if the native library is unavailable. */
    fun nativeCrateSemver(): String? = runCatching { ffiBridgeVersion() }.getOrNull()

    /**
     * Builds the UniFFI bootstrap record for upstream **`Drk::new`** without opening a session.
     * Useful for diagnostics and unit tests (no native library required).
     */
    fun buildBootstrapConfig(
        context: android.content.Context,
        wallet: PersistableDarkfiWallet,
    ): DrkBootstrapConfig {
        DrkWalletPaths.ensureDirectories(context)
        val prefs = DarkfiChatPreferences(context.applicationContext)
        val network = SessionTransport.effective(prefs)
        return DrkBootstrapConfig(
            network =
                when (wallet.network) {
                    DarkfiNetwork.Mainnet -> "mainnet"
                    DarkfiNetwork.Testnet -> "testnet"
                },
            mnemonic = wallet.seedPhrase,
            walletDbPath = DrkWalletPaths.walletDb(context).absolutePath,
            cachePath = DrkWalletPaths.cacheDir(context).absolutePath,
            walletPass = DrkWalletPassStore.getOrCreate(context),
            lightwalletServerUrl = TorDarkfidEndpoint.displayUrlForWallet(context, wallet.endpoint),
            birthdayHeight = wallet.birthdayHeight ?: -1L, // null → full history; 0 → tip seed
            lightwalletTlsPinSha256 = LightwalletTlsPin.pinBytesOrNull(context),
            useTor = network == PrivacyNetwork.Tor,
            torSocksPort = prefs.socksPort.toUShort(),
            useNym = network == PrivacyNetwork.Nym,
            nymSocksPort = prefs.nymSocksPort.toUShort(),
            darkfidRpcUrl = null, // LWD-only; never hardcode a darkfid testnet port
            strictOmrOnly = prefs.strictOmrOnly,
        )
    }

    /**
     * Current lightwalletd chain tip for [wallet]'s endpoint, before any wallet session exists.
     *
     * Uses the same route (Nym, Tor, or direct), TLS pin, and SOCKS ports as [openWallet].
     * Blocks until the route is up, so call it off the main thread.
     *
     * @throws DarkfiWalletNativeException when the route or server is unreachable.
     */
    fun lightwalletChainTip(
        context: android.content.Context,
        wallet: PersistableDarkfiWallet,
    ): Long {
        val app = context.applicationContext
        DrkWalletPaths.ensureDirectories(app)
        val prefs = DarkfiChatPreferences(app)
        TransportNative.setDirectDisabled(prefs.disableDirectConnection)
        val network = SessionTransport.effective(prefs)
        if (network == PrivacyNetwork.Nym) {
            PlatformTls.ensureInitialized(app)
        }
        return ffiLightwalletChainTip(
            lightwalletServerUrl = TorDarkfidEndpoint.displayUrlForWallet(app, wallet.endpoint),
            lightwalletTlsPinSha256 = LightwalletTlsPin.pinBytesOrNull(app),
            useTor = network == PrivacyNetwork.Tor,
            torSocksPort = prefs.socksPort.toUShort(),
            useNym = network == PrivacyNetwork.Nym,
            nymSocksPort = prefs.nymSocksPort.toUShort(),
            cachePath = DrkWalletPaths.cacheDir(app).absolutePath,
        ).toLong()
    }

    /**
     * Opens a native wallet session from persisted bootstrap fields (mirrors upstream **`Drk::new`**).
     *
     * When the local files cannot be opened (passphrase rotation, schema upgrade, damage) it
     * recovers as [openWithRecovery] describes.
     *
     * @throws DarkfiWalletNativeException when bootstrap validation fails or the library is broken.
     */
    fun openWallet(
        context: android.content.Context,
        wallet: PersistableDarkfiWallet,
    ): DarkfiWalletHandle {
        val app = context.applicationContext
        synchronized(openLock) {
            val existing = liveHandle
            if (existing != null && !existing.uniffiIsDestroyed) {
                liveUsers += 1
                runCatching {
                    val chatIdentity = DarkfiChatIdentity(app)
                    if (!chatIdentity.isWalletBacked() || !chatIdentity.hasIdentity()) {
                        chatIdentity.syncFromWalletMnemonic(wallet.seedPhrase)
                    }
                }
                return existing
            }
            liveHandle = null
            liveUsers = 0

            return openWithRecovery(app) {
                val prefs = DarkfiChatPreferences(app)
                TransportNative.setDirectDisabled(prefs.disableDirectConnection)
                val config = buildBootstrapConfig(app, wallet)
                if (config.useNym) {
                    PlatformTls.ensureInitialized(app)
                }
                val handle = DarkfiWalletHandle(config)
                liveHandle = handle
                liveUsers = 1
                runCatching { DarkfiChatIdentity(app).syncFromWalletMnemonic(wallet.seedPhrase) }
                handle
            }
        }
    }

    /**
     * Runs [open], up to [WALLET_OPEN_ATTEMPTS] times. Only the last try starts without the old
     * wallet DB, and if that fails too the old DB goes back where it was.
     */
    internal fun <T> openWithRecovery(
        context: android.content.Context,
        open: () -> T,
    ): T {
        var last: DarkfiWalletNativeException.NativeDrkUnavailable? = null
        var aside: File? = null
        for (attempt in 0 until WALLET_OPEN_ATTEMPTS) {
            try {
                return open()
            } catch (e: DarkfiWalletNativeException.NativeDrkUnavailable) {
                last = e
            }
            val step = openRecoveryFor(last.message, attempt)
            android.util.Log.w("DarkfiMobileFfiApi", "native wallet open failed; next: $step")
            when (step) {
                OpenRecovery.GiveUp -> {
                    break
                }

                OpenRecovery.Retry -> {}

                OpenRecovery.ClearCache -> {
                    DrkWalletPaths.clearCache(context)
                }

                OpenRecovery.SetWalletAside -> {
                    aside = DrkWalletPaths.setWalletDbAside(context)
                    DrkWalletPaths.clearCache(context)
                }
            }
            // Fjall Drop / exclusive lock can lag behind UniFFI destroy().
            try {
                Thread.sleep(WALLET_OPEN_BACKOFF_MS * (attempt + 1))
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        aside?.let { DrkWalletPaths.restoreWalletDb(context, it) }
        throw last ?: DarkfiWalletNativeException.NativeDrkUnavailable("native wallet open failed")
    }

    /**
     * Drops one user of the process-wide session. The native handle is destroyed
     * only when the last synchronizer closes, so a reload cannot hand out a dead object.
     */
    fun releaseWallet(handle: DarkfiWalletHandle) {
        synchronized(openLock) {
            if (liveHandle !== handle) {
                if (!handle.uniffiIsDestroyed) {
                    handle.close()
                }
                return
            }
            liveUsers = (liveUsers - 1).coerceAtLeast(0)
            if (liveUsers > 0) {
                return
            }
            liveHandle = null
            liveUsers = 0
            if (!handle.uniffiIsDestroyed) {
                handle.close()
            }
        }
    }

    internal enum class OpenRecovery { GiveUp, Retry, ClearCache, SetWalletAside }

    /**
     * What to do after open attempt [attempt] (from 0) failed with [message]. An unreachable
     * server or a lock says nothing about the files. A Fjall error is about the cache alone. For
     * the rest the message does not tell a full disk from a damaged DB, so the wallet DB stays
     * until just before the last try.
     */
    internal fun openRecoveryFor(
        message: String?,
        attempt: Int,
    ): OpenRecovery {
        val lower = message?.lowercase().orEmpty()
        val filesAreFine =
            isTransientNetworkOpenFailure(message) ||
                lower.contains("lock") ||
                lower.contains("resource temporarily unavailable")
        return when {
            attempt >= WALLET_OPEN_ATTEMPTS - 1 -> OpenRecovery.GiveUp
            filesAreFine -> OpenRecovery.Retry
            !isRecoverableWalletOpenFailure(message) -> OpenRecovery.GiveUp
            lower.contains("fjall") -> OpenRecovery.ClearCache
            attempt < WALLET_OPEN_ATTEMPTS - 2 -> OpenRecovery.Retry
            else -> OpenRecovery.SetWalletAside
        }
    }

    /**
     * True when [message] from `Drk::new` / `WalletDb` is worth retrying.
     * [openRecoveryFor] decides what happens to the local files.
     */
    internal fun isRecoverableWalletOpenFailure(message: String?): Boolean {
        val lower = message?.lowercase() ?: return false
        return lower.contains("could not acquire lock") ||
            lower.contains("resource temporarily unavailable") ||
            lower.contains("walletdb") ||
            lower.contains("pragma") ||
            lower.contains("file is not a database") ||
            lower.contains("sqlite") ||
            lower.contains("sqlcipher") ||
            lower.contains("turso") ||
            lower.contains("fjall") ||
            lower.contains("initialize_wallet") ||
            lower.contains("databaseerror") ||
            lower.contains("queryexecution")
    }

    /** Transient network/bootstrap errors: retry and leave the disk alone. */
    internal fun isTransientNetworkOpenFailure(message: String?): Boolean {
        val lower = message?.lowercase() ?: return false
        return lower.contains("connectionfailed") ||
            lower.contains("initializationfailed") ||
            lower.contains("transport error") ||
            lower.contains("timed out") ||
            lower.contains("nym") ||
            lower.contains("socks")
    }

    /**
     * Maps persisted wallet JSON to the bootstrap shape expected by upstream **`Drk::new`**
     * (network label, mnemonic words, lightwallet server URL).
     */
    fun drkBootstrapSummary(wallet: PersistableDarkfiWallet): DrkBootstrapSummary =
        DrkBootstrapSummary(
            network =
                when (wallet.network) {
                    DarkfiNetwork.Mainnet -> "mainnet"
                    DarkfiNetwork.Testnet -> "testnet"
                },
            mnemonicWordCount = wallet.seedPhrase.size,
            lightwalletServerUrl = wallet.endpoint.toDisplayString(),
        )
}

/** Non-secret summary for diagnostics / future UniFFI record (no seed words in logs). */
data class DrkBootstrapSummary(
    val network: String,
    val mnemonicWordCount: Int,
    val lightwalletServerUrl: String,
)

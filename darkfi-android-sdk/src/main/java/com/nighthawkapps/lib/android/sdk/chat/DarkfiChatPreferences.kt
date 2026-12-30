package com.nighthawkapps.lib.android.sdk.chat

import android.content.Context
import android.content.SharedPreferences
import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircRuntimeSettings
import com.nighthawkapps.lib.android.sdk.net.PrivacyNetwork
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Outbound transport: Tor SOCKS for wallet HTTP clients (e.g. price APIs) and for DarkIRC when
 * the IRC host is not loopback. Same preference store as chat settings.
 *
 * Modeled after common Android “route app through local proxy” patterns (e.g. Guardian NetCipher);
 * Nym’s `nym-vpn-android` uses a `VpnService` tunnel instead of a local SOCKS listener.
 */
class DarkfiChatPreferences(
    context: Context
) {
    private val app = context.applicationContext
    private val sp = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        if (sp.contains(LEGACY_KEY_STRICT_OMR_ONLY)) {
            sp.edit().remove(LEGACY_KEY_STRICT_OMR_ONLY).apply()
        }
    }

    /**
     * Whether Tor is the app network. Derived from [privacyNetwork]: enabling selects Tor, and
     * disabling while Tor is selected falls back to [PrivacyNetwork.Direct].
     */
    var routeOutboundThroughTor: Boolean
        get() = privacyNetwork == PrivacyNetwork.Tor
        set(value) {
            if (value) {
                privacyNetwork = PrivacyNetwork.Tor
            } else if (privacyNetwork == PrivacyNetwork.Tor) {
                privacyNetwork = if (disableDirectConnection) PrivacyNetwork.Nym else PrivacyNetwork.Direct
            }
        }

    /**
     * Network for the whole app: wallet (lightwalletd, darkfid JSON-RPC, clearnet HTTP), DarkIRC
     * chat P2P, and embedded darkfid P2P. Nym by default.
     */
    var privacyNetwork: PrivacyNetwork
        get() {
            val stored = PrivacyNetwork.fromPref(sp.getString(KEY_PRIVACY_NETWORK, null))
            return if (disableDirectConnection && stored == PrivacyNetwork.Direct) PrivacyNetwork.Nym else stored
        }
        set(value) {
            val target = if (disableDirectConnection && value == PrivacyNetwork.Direct) PrivacyNetwork.Nym else value
            sp.edit().putString(KEY_PRIVACY_NETWORK, target.prefValue).apply()
        }

    /**
     * When true, Direct (clearnet) connections are permanently disallowed across wallet & chat.
     * Default false.
     */
    var disableDirectConnection: Boolean
        get() = sp.getBoolean(KEY_DISABLE_DIRECT_CONNECTION, false)
        set(value) {
            sp.edit().putBoolean(KEY_DISABLE_DIRECT_CONNECTION, value).apply()
            if (value && PrivacyNetwork.fromPref(sp.getString(KEY_PRIVACY_NETWORK, null)) == PrivacyNetwork.Direct) {
                sp.edit().putString(KEY_PRIVACY_NETWORK, PrivacyNetwork.Nym.prefValue).apply()
            }
        }

    fun observeDisableDirectConnection(): Flow<Boolean> =
        callbackFlow {
            trySend(disableDirectConnection)
            val listener =
                SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                    if (key == null || key == KEY_DISABLE_DIRECT_CONNECTION) {
                        trySend(disableDirectConnection)
                    }
                }
            sp.registerOnSharedPreferenceChangeListener(listener)
            awaitClose { sp.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    var nymSocksPort: Int
        get() =
            sp.getInt(KEY_NYM_SOCKS_PORT, PrivacyNetwork.DEFAULT_NYM_SOCKS_PORT).takeIf { it in 1..65535 }
                ?: PrivacyNetwork.DEFAULT_NYM_SOCKS_PORT
        set(value) {
            sp.edit().putInt(KEY_NYM_SOCKS_PORT, value.coerceIn(1, 65535)).apply()
        }

    /**
     * When true, wallet sync uses UnifOMR v4 (experimental, opt-in).
     * Default false: padded trial decryption finds every payment.
     * Any legacy `darkfi_strict_omr_only` preference is removed without migration.
     */
    var unifomrV4Enabled: Boolean
        get() {
            if (sp.contains(LEGACY_KEY_STRICT_OMR_ONLY)) {
                sp.edit().remove(LEGACY_KEY_STRICT_OMR_ONLY).apply()
            }
            return sp.getBoolean(KEY_UNIFOMR_V4, false)
        }
        set(value) {
            sp
                .edit()
                .remove(LEGACY_KEY_STRICT_OMR_ONLY)
                .putBoolean(KEY_UNIFOMR_V4, value)
                .apply()
        }

    fun observeUnifomrV4Enabled(): Flow<Boolean> =
        callbackFlow {
            trySend(unifomrV4Enabled)
            val listener =
                SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                    if (key == null || key == KEY_UNIFOMR_V4) {
                        trySend(unifomrV4Enabled)
                    }
                }
            sp.registerOnSharedPreferenceChangeListener(listener)
            awaitClose { sp.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    /** Synonym for [routeOutboundThroughTor] (historic “chat toggle” wording). */
    var useTorForChat: Boolean
        get() = routeOutboundThroughTor
        set(value) {
            routeOutboundThroughTor = value
        }

    var ircServerHost: String
        get() = sp.getString(KEY_IRC_HOST, DEFAULT_HOST) ?: DEFAULT_HOST
        set(value) {
            sp.edit().putString(KEY_IRC_HOST, value.ifBlank { DEFAULT_HOST }).apply()
        }

    var ircServerPort: Int
        get() =
            sp.getInt(KEY_IRC_PORT, DEFAULT_PORT).takeIf { it in 1..65535 }
                ?: DEFAULT_PORT
        set(value) {
            sp.edit().putInt(KEY_IRC_PORT, value.coerceIn(1, 65535)).apply()
        }

    var ircPassword: String?
        get() =
            DarkfiChatSecureStore
                .getString(app, DarkfiChatSecureStore.KEY_IRC_PASSWORD)
                ?.takeIf { it.isNotBlank() }
        set(value) {
            if (value.isNullOrBlank()) {
                DarkfiChatSecureStore.remove(app, DarkfiChatSecureStore.KEY_IRC_PASSWORD)
            } else {
                DarkfiChatSecureStore.putString(app, DarkfiChatSecureStore.KEY_IRC_PASSWORD, value)
            }
        }

    /**
     * SOCKS5 address when Tor routing applies (defaults match in-process Arti).
     */
    var socksHost: String
        get() =
            sp.getString(KEY_SOCKS_HOST, TorIntegrationHelper.DEFAULT_SOCKS_HOST)
                ?: TorIntegrationHelper.DEFAULT_SOCKS_HOST
        set(value) {
            val cleaned = value.trim().ifBlank { TorIntegrationHelper.DEFAULT_SOCKS_HOST }
            sp.edit().putString(KEY_SOCKS_HOST, cleaned).apply()
        }

    var socksPort: Int
        get() =
            sp.getInt(KEY_SOCKS_PORT, TorIntegrationHelper.DEFAULT_SOCKS_PORT).takeIf { it in 1..65535 }
                ?: TorIntegrationHelper.DEFAULT_SOCKS_PORT
        set(value) {
            sp.edit().putInt(KEY_SOCKS_PORT, value.coerceIn(1, 65535)).apply()
        }

    /**
     * When true (default), the app runs in-process Arti for SOCKS. When false, only
     * an external SOCKS at [socksHost]:[socksPort] is used (you must run Tor or another SOCKS proxy yourself).
     * Embedded Tor is on unless the user turns it off.
     */
    var useEmbeddedTor: Boolean
        get() = sp.getBoolean(KEY_EMBEDDED_TOR, true)
        set(value) {
            sp.edit().putBoolean(KEY_EMBEDDED_TOR, value).apply()
        }

    /** Where Tor listens. The built-in one is always on this device, also after the user had a proxy elsewhere. */
    val torProxyHost: String
        get() = if (useEmbeddedTor) TorIntegrationHelper.DEFAULT_SOCKS_HOST else socksHost

    /**
     * When true (default), start packaged **darkirc** so the IRC client can reach `127.0.0.1:6667`
     * without a desktop (foreground service).
     */
    var runEmbeddedDarkirc: Boolean
        get() = sp.getBoolean(KEY_EMBEDDED_DARKIRC, true)
        set(value) {
            sp.edit().putBoolean(KEY_EMBEDDED_DARKIRC, value).apply()
        }

    /**
     * How many DAG hours of message history to sync (upstream `dags_count`, 1–24).
     */
    var darkircDagsCount: Int
        get() =
            sp.getInt(KEY_DARKIRC_DAGS_COUNT, DarkfiChatDefaults.DEFAULT_DAGS_COUNT).coerceIn(
                DarkfiChatDefaults.MIN_DAGS_COUNT,
                DarkfiChatDefaults.MAX_DAGS_COUNT,
            )
        set(value) {
            sp
                .edit()
                .putInt(
                    KEY_DARKIRC_DAGS_COUNT,
                    value.coerceIn(DarkfiChatDefaults.MIN_DAGS_COUNT, DarkfiChatDefaults.MAX_DAGS_COUNT),
                ).apply()
        }

    /**
     * Upstream `fast_mod`: skip full history fetch for faster DAG sync (header-only mode).
     */
    var darkircFastMode: Boolean
        get() = sp.getBoolean(KEY_DARKIRC_FAST_MODE, false)
        set(value) {
            sp.edit().putBoolean(KEY_DARKIRC_FAST_MODE, value).apply()
        }

    /** Event-graph debug replay (upstream `replay_mode`); off by default on mobile. */
    var darkircReplayMode: Boolean
        get() = sp.getBoolean(KEY_DARKIRC_REPLAY_MODE, false)
        set(value) {
            sp.edit().putBoolean(KEY_DARKIRC_REPLAY_MODE, value).apply()
        }

    /**
     * When true, tap-to-queue `fud://` offers is allowed. Offers never auto-download
     * and require Tor or mesh (never clearnet). Default off.
     */
    var allowFudTransfers: Boolean
        get() = sp.getBoolean(KEY_FUD_TRANSFERS, false)
        set(value) {
            sp.edit().putBoolean(KEY_FUD_TRANSFERS, value).apply()
        }

    /**
     * Configured ICE/TURN server URIs (`turns:` / `turn:`) for 1:1 calls.
     * Stored in [DarkfiChatSecureStore] (Tink AEAD DataStore) because TURN URIs carry
     * `user:password` credentials; Google STUN/TURN hosts are stripped by [buildCallIceConfig].
     */
    var rtcIceServers: List<String>
        get() {
            val secure = DarkfiChatSecureStore.getString(app, DarkfiChatSecureStore.KEY_RTC_ICE_SERVERS)
            val raw =
                if (secure != null) {
                    if (sp.contains(KEY_RTC_ICE_SERVERS)) {
                        sp.edit().remove(KEY_RTC_ICE_SERVERS).apply()
                    }
                    secure
                } else {
                    migrateLegacyRtcIceServers()
                }
            return parseIceServers(raw)
        }
        set(value) {
            val normalized = value.map { it.trim() }.filter { it.isNotEmpty() }
            // Same lock as the migration, which could otherwise write the old servers over these.
            synchronized(rtcIceServersMigrationLock) {
                if (normalized.isEmpty()) {
                    DarkfiChatSecureStore.remove(app, DarkfiChatSecureStore.KEY_RTC_ICE_SERVERS)
                } else {
                    DarkfiChatSecureStore.putString(
                        app,
                        DarkfiChatSecureStore.KEY_RTC_ICE_SERVERS,
                        normalized.joinToString("\n"),
                    )
                }
                if (sp.contains(KEY_RTC_ICE_SERVERS)) {
                    sp.edit().remove(KEY_RTC_ICE_SERVERS).apply()
                }
            }
        }

    /**
     * Moves TURN servers saved in plaintext by an older version into the encrypted store. Blocks
     * on disk, so call it off the main thread. Does nothing when there is nothing to move.
     */
    fun migratePlaintextRtcIceServers() {
        if (sp.contains(KEY_RTC_ICE_SERVERS)) {
            migrateLegacyRtcIceServers()
        }
    }

    private fun migrateLegacyRtcIceServers(): String =
        synchronized(rtcIceServersMigrationLock) {
            val existing = DarkfiChatSecureStore.getString(app, DarkfiChatSecureStore.KEY_RTC_ICE_SERVERS)
            val result =
                if (existing != null) {
                    existing
                } else if (sp.contains(KEY_RTC_ICE_SERVERS)) {
                    val normalized =
                        parseIceServers(sp.getString(KEY_RTC_ICE_SERVERS, "").orEmpty()).joinToString("\n")
                    if (normalized.isNotEmpty()) {
                        DarkfiChatSecureStore.putString(app, DarkfiChatSecureStore.KEY_RTC_ICE_SERVERS, normalized)
                    }
                    normalized
                } else {
                    ""
                }
            if (sp.contains(KEY_RTC_ICE_SERVERS)) {
                sp.edit().remove(KEY_RTC_ICE_SERVERS).apply()
            }
            result
        }

    private fun parseIceServers(raw: String): List<String> =
        raw
            .split('\n', ',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    /**
     * Opt-in direct P2P media candidates for calls (default false = TURN relay only).
     * Always overridden to relay-only when [disableDirectConnection] is true.
     */
    var rtcAllowDirectP2p: Boolean
        get() = !disableDirectConnection && sp.getBoolean(KEY_RTC_ALLOW_DIRECT_P2P, false)
        set(value) {
            sp.edit().putBoolean(KEY_RTC_ALLOW_DIRECT_P2P, value).apply()
        }

    /**
     * Opt-in: reach the call's TURN relay over TCP/TLS through the Nym or Tor SOCKS proxy, so
     * the relay never sees this device's IP. Needs a `turns:` server and adds latency (most on
     * Nym). Default false. [disableDirectConnection] implies it.
     */
    var rtcRelayOverPrivacyNetwork: Boolean
        get() = sp.getBoolean(KEY_RTC_RELAY_OVER_PRIVACY_NETWORK, false)
        set(value) {
            sp.edit().putBoolean(KEY_RTC_RELAY_OVER_PRIVACY_NETWORK, value).apply()
        }

    /**
     * How the call relay is reached. With relay-over-privacy on, a Tor proxy the call engine
     * cannot dial blocks the call instead of falling back to plain UDP TURN.
     */
    fun callRelayRoute(): com.nighthawkapps.lib.android.sdk.chat.call.CallRelayRoute =
        com.nighthawkapps.lib.android.sdk.chat.call.callRelayRoute(
            relayOverPrivacyNetwork = rtcRelayOverPrivacyNetwork,
            disableDirectConnection = disableDirectConnection,
            network =
                com.nighthawkapps.lib.android.sdk.net.SessionTransport
                    .effective(this),
            tor =
                com.nighthawkapps.lib.android.sdk.chat.call.TorProxySettings(
                    embedded = useEmbeddedTor,
                    host = socksHost,
                    port = socksPort,
                ),
            nymSocksPort =
                com.nighthawkapps.lib.android.sdk.net.TransportNative
                    .nymDialPort(nymSocksPort),
        )

    fun buildCallIceConfig(): com.nighthawkapps.lib.android.sdk.chat.call.NhCallIceConfig {
        val route = callRelayRoute()
        val policy =
            if (rtcAllowDirectP2p && !disableDirectConnection) {
                com.nighthawkapps.lib.android.sdk.chat.call.NhCallIceConfig.IcePolicy.AllowDirectWithWarning
            } else {
                com.nighthawkapps.lib.android.sdk.chat.call.NhCallIceConfig.IcePolicy.TurnRelayOnly
            }
        val socksRoute = route as? com.nighthawkapps.lib.android.sdk.chat.call.CallRelayRoute.Socks
        return com.nighthawkapps.lib.android.sdk.chat.call.NhCallIceConfig(
            icePolicy = policy,
            iceServers = rtcIceServers,
            disableDirectConnection = disableDirectConnection,
            relaySocksPort = socksRoute?.port,
            relaySocksUseInProcessAuth = socksRoute?.useInProcessAuth ?: false,
            relayUnreachable = route == com.nighthawkapps.lib.android.sdk.chat.call.CallRelayRoute.Blocked,
        )
    }

    fun darkircRuntimeSettings(): DarkircRuntimeSettings =
        DarkircRuntimeSettings(
            dagsCount = darkircDagsCount,
            fastMode = darkircFastMode,
            replayMode = darkircReplayMode,
            ircServerPassword = ircPassword,
        ).normalized()

    /**
     * Persisted IRC nickname (generated once via [ensureIrcNickname] when blank).
     */
    var ircNickname: String
        get() = sp.getString(KEY_IRC_NICK, "")!!.trim()
        set(value) {
            sp.edit().putString(KEY_IRC_NICK, value.trim()).apply()
        }

    fun ensureIrcNickname(): String {
        var nick = ircNickname
        if (nick.isBlank()) {
            nick = "hawk${(100..999).random()}"
            ircNickname = nick
        }
        return sanitizeNickname(nick)
    }

    companion object {
        private const val PREFS_NAME = "darkfi_chat_transport"
        private const val KEY_PRIVACY_NETWORK = "darkfi_wallet_privacy_network"
        private const val KEY_NYM_SOCKS_PORT = "darkfi_nym_socks_port"
        private const val KEY_UNIFOMR_V4 = "darkfi_unifomr_v4"
        private const val LEGACY_KEY_STRICT_OMR_ONLY = "darkfi_strict_omr_only"
        private const val KEY_DISABLE_DIRECT_CONNECTION = "darkfi_disable_direct_connection"
        private const val KEY_IRC_HOST = "darkfi_irc_host"
        private const val KEY_IRC_PORT = "darkfi_irc_port"
        private const val KEY_IRC_NICK = "darkfi_irc_nickname"
        private const val KEY_SOCKS_HOST = "darkfi_socks_host"
        private const val KEY_SOCKS_PORT = "darkfi_socks_port"
        private const val KEY_EMBEDDED_TOR = "darkfi_use_embedded_tor_android"
        private const val KEY_EMBEDDED_DARKIRC = "darkfi_run_embedded_darkirc"
        private const val KEY_DARKIRC_DAGS_COUNT = "darkfi_darkirc_dags_count"
        private const val KEY_DARKIRC_FAST_MODE = "darkfi_darkirc_fast_mod"
        private const val KEY_DARKIRC_REPLAY_MODE = "darkfi_darkirc_replay_mode"
        private const val KEY_FUD_TRANSFERS = "darkfi_allow_fud_transfers"
        private const val KEY_RTC_ICE_SERVERS = "darkfi_rtc_ice_servers"
        private val rtcIceServersMigrationLock = Any()
        private const val KEY_RTC_ALLOW_DIRECT_P2P = "darkfi_rtc_allow_direct_p2p"
        private const val KEY_RTC_RELAY_OVER_PRIVACY_NETWORK = "darkfi_rtc_relay_over_privacy_network"

        private const val DEFAULT_HOST = "127.0.0.1"
        private const val DEFAULT_PORT = 6667

        fun sanitizeNickname(raw: String): String {
            val cleaned =
                raw.filter { it.isLetterOrDigit() || it == '_' }.take(DarkircLimits.MAX_NICK_LEN)
            return cleaned.ifBlank { "hawk${(100..999).random()}" }
        }
    }
}

package com.nighthawkapps.lib.android.sdk.net

import com.nighthawkapps.lib.uniffi.blackhawk.transportClearSessionOverride
import com.nighthawkapps.lib.uniffi.blackhawk.transportContinueWithoutNym
import com.nighthawkapps.lib.uniffi.blackhawk.transportIsDirectDisabled
import com.nighthawkapps.lib.uniffi.blackhawk.transportOnBackground
import com.nighthawkapps.lib.uniffi.blackhawk.transportOnForeground
import com.nighthawkapps.lib.uniffi.blackhawk.transportOnNetworkChanged
import com.nighthawkapps.lib.uniffi.blackhawk.transportSetDirectDisabled
import com.nighthawkapps.lib.uniffi.blackhawk.transportSetMeshEnabled
import com.nighthawkapps.lib.uniffi.blackhawk.transportSnapshotJson
import com.nighthawkapps.lib.uniffi.blackhawk.transportSocksAuthJson
import com.sun.jna.Library
import com.sun.jna.Native
import org.json.JSONObject

/**
 * C ABI `nh_transport_apply` (not yet in `.udl`). Loaded lazily so JVM unit
 * tests without `.so` do not fail. All other transport hooks use UniFFI.
 */
@Suppress("FunctionNaming")
internal interface NhTransportLib : Library {
    fun nh_transport_apply(
        kind: Int,
        nymPort: Int,
        torPort: Int,
    ): Int
}

data class SocksAuthCredentials(
    val username: String,
    val password: String,
) {
    override fun toString(): String = "SocksAuthCredentials(<redacted>)"
}

object TransportNative {
    private val lock = Any()

    @Volatile
    private var tried = false

    @Volatile
    private var libHandle: NhTransportLib? = null

    private fun lib(): NhTransportLib? {
        synchronized(lock) {
            if (tried) return libHandle
            tried = true
            libHandle =
                try {
                    Native.load("blackhawk", NhTransportLib::class.java)
                } catch (_: Throwable) {
                    null
                }
            return libHandle
        }
    }

    /** Drops the Nym tunnel. Only for a move to another network, see [NetworkMoves]. */
    fun onNetworkChanged() {
        runCatching { transportOnNetworkChanged() }
    }

    fun onBackground() {
        runCatching { transportOnBackground() }
    }

    fun onForeground() {
        runCatching { transportOnForeground() }
    }

    fun setMesh(on: Boolean) {
        runCatching { transportSetMeshEnabled(on) }
    }

    fun continueWithoutNym() {
        runCatching { transportContinueWithoutNym() }
    }

    fun clearSessionOverride() {
        runCatching { transportClearSessionOverride() }
    }

    fun setDirectDisabled(disabled: Boolean) {
        runCatching { transportSetDirectDisabled(disabled) }
    }

    fun isDirectDisabled(): Boolean = runCatching { transportIsDirectDisabled() }.getOrDefault(false)

    fun snapshotJson(): String? = runCatching { transportSnapshotJson() }.getOrNull()

    /**
     * The port to dial for a Nym proxy that was asked to listen on [configured]. Rust takes a free
     * port when another app holds that one, and the other app must not get our traffic.
     *
     * The wallet and DarkIRC do not need this. Rust looks the port up for them.
     */
    fun nymDialPort(configured: Int): Int = nymDialPort(configured, snapshotJson())

    internal fun nymDialPort(
        configured: Int,
        snapshotJson: String?,
    ): Int =
        runCatching { JSONObject(snapshotJson.orEmpty()) }
            .getOrNull()
            ?.takeIf { it.optString("kind") == "nym" }
            ?.optInt("socksPort")
            ?.takeIf { it > 0 }
            ?: configured

    fun socksAuth(): SocksAuthCredentials? =
        runCatching {
            val raw = transportSocksAuthJson()
            val obj = JSONObject(raw)
            val user = obj.optString("username").takeIf { it.isNotBlank() } ?: return@runCatching null
            val pass = obj.optString("password").takeIf { it.isNotBlank() } ?: return@runCatching null
            SocksAuthCredentials(username = user, password = pass)
        }.getOrNull()

    /** `kind`: 0 Nym, 1 Tor, 2 Direct. */
    fun apply(
        kind: Int,
        nymPort: Int,
        torPort: Int,
    ) {
        runCatching { lib()?.nh_transport_apply(kind, nymPort, torPort) }
    }
}

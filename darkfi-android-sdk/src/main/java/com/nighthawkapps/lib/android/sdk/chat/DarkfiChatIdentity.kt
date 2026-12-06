package com.nighthawkapps.lib.android.sdk.chat

import android.content.Context
import java.security.SecureRandom
import java.util.Base64

/**
 * Scheme B Nighthawk Identity (`nhid_root`) cache backed by [DarkfiChatSecureStore].
 *
 * When native Rust FFI provides `nhid_root` derivation, the root is derived from the wallet
 * recovery phrase ([syncFromWalletMnemonic]) or generated locally as an unbacked identity
 * ([ensureLocalUnbackedIdentity]). No separate 12-word chat mnemonic is generated or stored.
 */
class DarkfiChatIdentity(
    appContext: Context,
) {
    private val app = appContext.applicationContext

    fun hasIdentity(): Boolean =
        !nhid().isNullOrBlank() || nhidRootBytes() != null

    fun nhid(): String? =
        DarkfiChatSecureStore.getString(app, DarkfiChatSecureStore.KEY_NHID_DISPLAY)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    fun dmEpoch(): Int =
        DarkfiChatSecureStore.getString(app, DarkfiChatSecureStore.KEY_NHID_DM_EPOCH)
            ?.trim()
            ?.toIntOrNull()
            ?: 0

    fun isWalletBacked(): Boolean =
        DarkfiChatSecureStore.getString(app, DarkfiChatSecureStore.KEY_NHID_WALLET_BACKED)
            ?.equals("true", ignoreCase = true) == true

    fun nhidRootBytes(): ByteArray? {
        val raw =
            DarkfiChatSecureStore.getString(app, DarkfiChatSecureStore.KEY_NHID_ROOT_B64)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: return null
        return runCatching { Base64.getDecoder().decode(raw) }
            .getOrNull()
            ?.takeIf { it.size == NHID_ROOT_LEN }
    }

    fun syncFromWalletMnemonic(words: List<String>): Boolean {
        val root = NhidBridge.deriveRootFromWalletMnemonic(words) ?: return false
        val epoch = dmEpoch()
        val derived = NhidBridge.deriveIdentity(root, personaIndex = 0, dmEpoch = epoch)
        storeIdentity(
            nhidRoot = root,
            nhid = derived?.nhid ?: nhid(),
            dmEpoch = derived?.dmEpoch ?: epoch,
            walletBacked = true,
        )
        return true
    }

    fun ensureLocalUnbackedIdentity(): Boolean {
        if (hasIdentity()) return true
        val existingRoot = nhidRootBytes()
        if (existingRoot != null) {
            val epoch = dmEpoch()
            val derived = NhidBridge.deriveIdentity(existingRoot, personaIndex = 0, dmEpoch = epoch)
            if (derived != null) {
                storeIdentity(
                    nhidRoot = existingRoot,
                    nhid = derived.nhid,
                    dmEpoch = derived.dmEpoch,
                    walletBacked = isWalletBacked(),
                )
                return true
            }
        }
        val randomRoot = ByteArray(NHID_ROOT_LEN).also { SecureRandom().nextBytes(it) }
        val derived = NhidBridge.deriveIdentity(randomRoot, personaIndex = 0, dmEpoch = 0) ?: return false
        storeIdentity(
            nhidRoot = randomRoot,
            nhid = derived.nhid,
            dmEpoch = derived.dmEpoch,
            walletBacked = false,
        )
        return true
    }

    fun storeIdentity(
        nhidRoot: ByteArray?,
        nhid: String?,
        dmEpoch: Int = 0,
        walletBacked: Boolean = false,
    ) {
        if (nhidRoot != null && nhidRoot.isNotEmpty()) {
            val b64 = Base64.getEncoder().encodeToString(nhidRoot)
            DarkfiChatSecureStore.putString(app, DarkfiChatSecureStore.KEY_NHID_ROOT_B64, b64)
        } else {
            DarkfiChatSecureStore.remove(app, DarkfiChatSecureStore.KEY_NHID_ROOT_B64)
        }
        val cleanNhid = nhid?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanNhid != null) {
            DarkfiChatSecureStore.putString(app, DarkfiChatSecureStore.KEY_NHID_DISPLAY, cleanNhid)
        } else {
            DarkfiChatSecureStore.remove(app, DarkfiChatSecureStore.KEY_NHID_DISPLAY)
        }
        DarkfiChatSecureStore.putString(app, DarkfiChatSecureStore.KEY_NHID_DM_EPOCH, dmEpoch.toString())
        DarkfiChatSecureStore.putString(app, DarkfiChatSecureStore.KEY_NHID_WALLET_BACKED, walletBacked.toString())
    }

    fun exportContactCard(
        nick: String?,
        dmPublicKeyFallback: String? = null,
    ): String? {
        val root = nhidRootBytes()
        val displayNhid = nhid()
        val fallbackDm = dmPublicKeyFallback?.trim()?.takeIf { it.isNotEmpty() }
        if (root == null && displayNhid == null && fallbackDm == null) {
            return null
        }
        return NhidBridge.formatContactCard(
            nhidRoot = root,
            nhId = displayNhid,
            dmPublicKeyBase58 = fallbackDm,
            nick = nick,
            capabilities = NhidBridge.DEFAULT_CAPABILITIES,
            personaIndex = 0,
            dmEpoch = dmEpoch(),
        )
    }

    fun clear() {
        DarkfiChatSecureStore.remove(
            app,
            DarkfiChatSecureStore.KEY_NHID_ROOT_B64,
            DarkfiChatSecureStore.KEY_NHID_DISPLAY,
            DarkfiChatSecureStore.KEY_NHID_DM_EPOCH,
            DarkfiChatSecureStore.KEY_NHID_WALLET_BACKED,
            DarkfiChatSecureStore.KEY_SECRET_PHRASE,
            DarkfiChatSecureStore.KEY_PUBLIC_ID,
        )
    }

    companion object {
        private const val NHID_ROOT_LEN = 32
    }
}

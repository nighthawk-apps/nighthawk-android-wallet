package com.nighthawkapps.lib.android.sdk.chat.darkirc

import kotlinx.serialization.Serializable

/** Upstream `[channel."#name"]` encryption block (ChaChaBox shared secret). */
@Serializable
data class DarkircChannelCryptoConfig(
    val channel: String,
    val secretBase58: String? = null,
    val topic: String? = null,
) {
    init {
        require(channel.startsWith("#")) { "channel must start with #" }
        secretBase58?.let { require(DarkircBs58.isValidSecret32(it)) { "invalid channel secret" } }
    }
}

/**
 * Upstream `[contact."nick"]` DM encryption (pairwise ChaChaBox keys). [pqPublicB64] is the ML-KEM-768
 * key from a Nighthawk contact's signed card: present means post-quantum Double Ratchet DMs, absent
 * a stock DarkIRC contact with plain saltbox DMs.
 */
@Serializable
data class DarkircContactCryptoConfig(
    val nick: String,
    val dmChachaPublicBase58: String,
    val myDmChachaSecretBase58: String,
    val pqPublicB64: String? = null,
) {
    init {
        require(nick.isNotBlank()) { "contact nick required" }
        require(DarkircBs58.isValidSecret32(dmChachaPublicBase58)) { "invalid dm_chacha_public" }
        require(DarkircBs58.isValidSecret32(myDmChachaSecretBase58)) { "invalid my_dm_chacha_secret" }
    }
}

/** Full crypto overlay merged into generated `darkirc_config.toml`. */
@Serializable
data class DarkircCryptoBundle(
    val channels: List<DarkircChannelCryptoConfig> = emptyList(),
    val contacts: List<DarkircContactCryptoConfig> = emptyList(),
)

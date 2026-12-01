package com.nighthawkapps.lib.android.sdk.wallet

import org.json.JSONObject

data class DarkfiEndpoint(
    val host: String,
    val port: Int,
    val isTls: Boolean,
) {
    /**
     * Lightwalletd gRPC endpoint string (parsed by Rust `normalize_lightwallet_url`).
     */
    fun toDisplayString(): String = if (isTls) "tcp+tls://$host:$port" else "tcp://$host:$port"

    companion object {
        /** Standalone `darkfi-lightwalletd` gRPC listen port. */
        const val LIGHTWALLET_GRPC_PORT: Int = 9067

        /** Upstream `darkfid` JSON-RPC (embedded node / management only — not the wallet sync URL). */
        const val DARKFID_JSON_RPC_PORT_MAINNET: Int = 8345

        /** Upstream `darkfid` JSON-RPC (embedded node / management only — not the wallet sync URL). */
        const val DARKFID_JSON_RPC_PORT_TESTNET: Int = 18345

        /** `drk_config.toml` → `[network_config."localnet"].endpoint`. */
        const val DARKFID_JSON_RPC_PORT_LOCALNET: Int = 28345

        /** `darkfid_config.toml` → `[network_config."mainnet"].management_rpc`. */
        const val DARKFID_MANAGEMENT_RPC_PORT_MAINNET: Int = 8346

        /** `darkfid_config.toml` → `[network_config."testnet"].management_rpc`. */
        const val DARKFID_MANAGEMENT_RPC_PORT_TESTNET: Int = 18346

        /** `darkfid_config.toml` → `[network_config."localnet"].management_rpc`. */
        const val DARKFID_MANAGEMENT_RPC_PORT_LOCALNET: Int = 28346

        /** Public Nighthawk testnet lightwalletd (Cloudflare Tunnel → Mac Studio). */
        const val PUBLIC_TESTNET_LWD_HOST: String = "testnet.lightwalletd.com"

        /** Retired Mac Studio ngrok host. Saved wallets migrate to [PUBLIC_TESTNET_LWD_HOST]. */
        private const val RETIRED_NGROK_LWD_HOST: String = "epidermis-sandbox-marshland.ngrok-free.dev"

        /** @deprecated Use [PUBLIC_TESTNET_LWD_HOST]. */
        @Deprecated("Renamed to PUBLIC_TESTNET_LWD_HOST", ReplaceWith("PUBLIC_TESTNET_LWD_HOST"))
        const val STUDIO_TESTNET_LWD_HOST: String = PUBLIC_TESTNET_LWD_HOST

        /**
         * Testnet defaults to the Mac Studio lightwalletd over TLS (with pinned cert).
         * Mainnet keeps an explicit local endpoint until a dedicated mainnet LWD is configured.
         * Network match is enforced at sync via chain_name.
         */
        fun defaultForNetwork(network: DarkfiNetwork): DarkfiEndpoint =
            when (network) {
                DarkfiNetwork.Testnet -> {
                    DarkfiEndpoint(
                        host = STUDIO_TESTNET_LWD_HOST,
                        port = 443,
                        isTls = true,
                    )
                }

                DarkfiNetwork.Mainnet -> {
                    DarkfiEndpoint(
                        host = "127.0.0.1",
                        port = LIGHTWALLET_GRPC_PORT,
                        isTls = false,
                    )
                }
            }

        fun fromJson(obj: JSONObject): DarkfiEndpoint {
            val host = obj.getString("host").trim()
            if (host.equals(RETIRED_NGROK_LWD_HOST, ignoreCase = true)) {
                return DarkfiEndpoint(
                    host = PUBLIC_TESTNET_LWD_HOST,
                    port = 443,
                    isTls = true,
                )
            }
            return DarkfiEndpoint(
                host = host,
                port = obj.getInt("port"),
                isTls = obj.getBoolean("tls"),
            )
        }
    }
}

fun DarkfiEndpoint.toJson(): JSONObject =
    JSONObject().apply {
        put("host", host)
        put("port", port)
        put("tls", isTls)
    }

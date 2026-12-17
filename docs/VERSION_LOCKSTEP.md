# Nighthawk DarkFi Ecosystem Version Lockstep

Local working-tree alignment across Nighthawk DarkFi clients and services (2026-12-05).

## Component Versions & Pins

| Component | Repository | App / Crate Version | DarkFi Pin | Arti | UniFFI | Network Default | Lightwalletd Default (Testnet) |
|-----------|-----------|---------------------|------------|------|--------|-----------------|--------------------------------|
| **Android** | `nighthawk-android-wallet` | `3.3.02` (`30300802`) | `4567ceb9b` (`nighthawk24/darkfi` `nighthawk-testnet`) | `0.49.0` | `0.32.2` | **Nym** (`nym-smolmix` `5f0dba82`) | `https://testnet.lightwalletd.com:443` |
| **iOS** | `nighthawk-ios-wallet` | `3.3.02` (`30300802`) | `4567ceb9b` | `0.49.0` | `0.32.2` | **Nym** (`nym-smolmix` `5f0dba82`) | `https://testnet.lightwalletd.com` |
| **Desktop** | `nighthawk-desktop` | `3.3.2` | `4567ceb9b` (via `blackhawk`) | `0.49.0` | `0.32.2` | **Tor** (`use_tor = true`) | `https://testnet.lightwalletd.com` |
| **Moonshine CLI** | `moonshine` | `3.3.2` | `4567ceb9b` | `0.49.0` | n/a | **Tor** (`use_tor = true`) | `https://testnet.lightwalletd.com` |
| **darkfi-lightwalletd** | `darkfi-lightwalletd` | `0.3.22` (gRPC proto `3.0.0`) | `4567ceb9b` | n/a | n/a | RPC to `darkfid` | Serves Mac Studio Cloudflare Tunnel endpoint (`:9067` local) |
| **blackhawk** | `nighthawk-apps/blackhawk` | `0.4.7` | `4567ceb9b` (`third_party/darkfi`) | `0.49.0` | `0.32.2` | Wallet-only default; `darkirc` & `nym` opt-in features | Mempool confirmation via `GetTransaction` before `Broadcasted` |

## Rotated Testnet TLS Pin (Mac Studio)

- **Endpoint**: `https://testnet.lightwalletd.com` (`:443` on Android)
- **Leaf TLS SHA-256 Pin**: `929013608829dd48731021e49e08c09dfe8dbfed1d9022a14d4548799b6b2ff2` (Cloudflare edge; previous ngrok pin `d8163009…` retained for overlap)

## Ecosystem Alignment Decisions

1. **Network defaults**: Android and iOS default to **Nym** mixnet; Desktop and Moonshine default to **Tor**.
2. **Start screen & navigation**: All apps open on the **Chat** tab. Mobile bottom nav: **Chat → Wallet → DEX → DAO → Settings**.
3. **Android ABIs & NDK**: 64-bit only (`arm64-v8a`, `x86_64`), NDK **`30.0.16248370`**, `cargo-ndk@4.1.2`.
4. **Zero spyware / telemetry**: No Firebase, Crashlytics, or third-party analytics SDKs in Android, iOS, Desktop, or CI.
5. **Send confirmation**: Clients report **Broadcasted** only after verifying the transaction in lightwalletd's mempool via `GetTransaction`.
6. **Addresses**: Wallet/DAO use DarkFi addresses (`drk:` invoices). There is no separate Nighthawk address format.
7. **Trial decryption default**: Experimental UnifOMR is off unless explicitly enabled.
8. **CI gates**: Android `./gradlew checkProperties :darkfi-android-sdk:testDebugUnitTest :ui-lib:testDebugUnitTest`; iOS `stealthTests`; Desktop TypeScript + `cargo test`.

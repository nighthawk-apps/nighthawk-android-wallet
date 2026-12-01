# Nighthawk Wallet (DarkFi Edition) — Android

<p align="center">
  <img src="docs/images/android-phone.png" alt="Nighthawk Android — phone (portrait)" height="420">
  &nbsp;&nbsp;
  <img src="docs/images/android-fold.png" alt="Nighthawk Android — fold (inner display)" height="420">
</p>

Privacy-preserving wallet (work-in-progress) by [Nighthawk Apps](https://nighthawkapps.com). This tree ships as a **new Android application id** on the DarkFi network (DRK). The app integrates a native DarkFi wallet API via **UniFFI** (`../blackhawk` → generated Kotlin + `DarkfiMobileFfiApi`) for chain sync, broadcast, and chat.

**3.2.02** (`WALLET_VERSION_CODE=30200802`). Standalone MIT [`blackhawk`](https://github.com/nighthawk-apps/blackhawk) (`0.4.1`, proto `2.2.0`) FFI core, wallet-level Double Ratchet DarkIRC DMs (`NHDR1:`), persistent Disable Direct Connection setting, and lightweight `FlowSyncWave` progress. Default sync uses compact-block trial decryption (`omit_omr_clues` + `1024`-block aligned buckets); opt-in UnifOMR v2 adds `~30 MiB` seeded raw-NTT keys, `40 KiB` digests, and 2-RPC streaming Batch PIR. DarkFi pin `b87318e80`, Arti 0.48, UniFFI 0.32.2 (`blackhawk` 0.4.1), nym-smolmix `5f0dba82`. Aligns with iOS 3.2.02, Desktop 3.2.2, Moonshine 3.2.2, and lightwalletd 0.3.16 (see [docs/VERSION_LOCKSTEP.md](docs/VERSION_LOCKSTEP.md)).

## Executive Summary: Why Nighthawk Leads in Privacy

Nighthawk is engineered as a full-stack private money and communications client with zero transparent escape hatches:

- **Shielded-only ZK base layer (DarkFi Halo2):** Every transfer, custom token mint/send, and DAO governance action is shielded inside Halo2 zero-knowledge proofs against the global Merkle tree. Unlike Zcash, there are no transparent `t-addr` pools, no multi-pool value splits, and no TEX-style forced deshielding; unlike Monero (pre-FCMP++), anonymity sets are not limited to finite decoy ring signatures; unlike Namada/Penumbra/Pirate Chain, full-stack privacy extends seamlessly from shielded assets and DAOs into native P2P chat.
- **Network-layer privacy on by default:** Android and iOS route wallet sync, broadcast, DarkIRC chat, and even SPKI-pinned fiat quotes over the **Nym mixnet** by default, with atomic switching to embedded **Arti (Tor)** (Desktop and Moonshine default to Tor). Direct clearnet fallback is blocked for fiat quotes, telemetry/analytics SDKs are absent, release builds silence OS logcat/unified logs, and **Settings → Advanced** provides a persistent **Disable Direct Connection** lock.
- **Private light-client sync:** Production sync uses padded trial decryption over Nym/Tor. Opt-in **UnifOMR (Param2, ePrint 2026/910) + batch PIR** uses power-of-2 padded digest windows, decoy clue directories with ≥250 ms timing padding, and fail-closed full-window streaming on PIR errors so light servers never learn which heights matched.
- **Integrated encrypted P2P chat & BLE mesh:** DarkIRC runs in-process over Nym or `.onion` Tor seeds with upstream-compatible `ChaChaBox` DM envelopes, upgraded automatically for Nighthawk contacts with a **wallet-level Double Ratchet** (`NHDR1:`) for per-message forward secrecy, plus offline BLE EventGraph mesh gossip with optional peer static-key pinning.

## Contents

- [Download](#download)
- [Quick start](#quick-start)
- [Prerequisites](#prerequisites)
- [Build](#build)
- [Chat (DarkIRC)](#chat-darkirc--eventgraph)
- [Nighthawk Mesh](#nighthawk-mesh-encrypted-eventgraph-hop)
- [Architecture](#architecture)
- [Privacy & security](#privacy--security)
- [Verification](#verification)
- [Known issues](#known-issues)
- [Contributing & support](#contributing--support)
- [Disclaimers](#disclaimers)

---

## Download

Store listings are **not finalized** for `com.nighthawkwallet.android`. Placeholder targets until publishing completes:

- **F-Droid:** DarkFi **testnet** package `com.nighthawkwallet.android.testnet` / flavor `darkfitestnet` (see [docs/fdroid.md](docs/fdroid.md); listing pending fdroiddata merge). **3.2.02** (`WALLET_VERSION_CODE=30200802`). Local unsigned APK: `FDROID_BUILD=1 bundle exec fastlane fdroid`.
- **Google Play:** `https://PLACEHOLDER_PLAY_STORE_LISTING_URL`

Replace these URLs when production listings exist—do not invent live links prematurely.

---

## Quick start

From the repository root (first-time or after vendored DarkFi / native code changes):

```bash
# 0) JDK 17 (e.g. Homebrew OpenJDK 17 on macOS)
brew install openjdk@17
export JAVA_HOME="/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"
export PATH="$JAVA_HOME/bin:$PATH"

# 1) Pin upstream DarkFi (nighthawk24/darkfi — git.dark.fi returns HTTP 504
#    and does not have this pin). Cargo then fetches:
#    kvdb-overlay  https://gitlab.com/nighthawk24/kvdb-overlay  (accd2689)
#    RandomX       https://codeberg.org/darkrenaissance/RandomX (0e31d5a)
#    rust-url      https://github.com/darkrenaissance/rust-url  (branch v258)
./scripts/vendor-darkfi.sh

# 2) Android SDK + NDK
export ANDROID_HOME="$HOME/Library/Android/sdk"
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/30.0.16248370"
export PATH="$PATH:$ANDROID_HOME/platform-tools"

# 3) UniFFI wallet native lib + Kotlin bindings
./scripts/build-darkfi-mobile-ffi-android.sh
# Mesh C ABI only (keep committed UniFFI Kotlin):
# SKIP_UNIFFI_BINDGEN=1 MOBILE_FFI_ABIS=arm64-v8a ./scripts/build-darkfi-mobile-ffi-android.sh
# Emulator-only ABIs (faster):
# MOBILE_FFI_ABIS="arm64-v8a x86_64" ./scripts/build-darkfi-mobile-ffi-android.sh

# 4) Install
./gradlew :app:installDarkfimainnetDebug
# Testnet (side-by-side .testnet package):
# ./gradlew :app:installDarkfitestnetDebug

# 5) Quick checks
./gradlew checkProperties :darkfi-android-sdk:testDebugUnitTest :ui-lib:testDebugUnitTest
```

**Lightwalletd:** Testnet defaults to the Mac Studio ngrok TLS server (`https://epidermis-sandbox-marshland.ngrok-free.dev:443`) with pinned leaf certificate (`d8163009e3bb0bac39adbbfeb227827a91a590b96ec33f72576278c492be628e`). Mainnet defaults to local `127.0.0.1:9067`; you can also run sibling [`darkfi-lightwalletd`](../darkfi-lightwalletd) locally or pick presets in Settings — see [Privacy & security](#privacy--security) and [`../darkfi-lightwalletd/docs/TLS_PINNING.md`](../darkfi-lightwalletd/docs/TLS_PINNING.md).

**Chat:** open the **Chat** tab (the app opens on **Chat**) — DarkIRC runs **in-process** via UniFFI (`start_darkirc`), not a desktop IRC server. First launch: splash (**Nym** mixnet default) → Create/Restore → seed backup with 3-word confirmation → educational carousel → Home (Chat). Switch between **Nym**, **Tor** (Arti), and **Direct** in Settings → Network privacy. Watch `adb logcat -s darkfi-mobile-ffi darkfi-net`.

**After editing `blackhawk.udl`:** re-run `./scripts/build-darkfi-mobile-ffi-android.sh` (do **not** set `SKIP_UNIFFI_BINDGEN`). A UDL mismatch often shows as `Unresolved reference 'SyncMethod'`. After mesh-engine C ABI changes only, use `SKIP_UNIFFI_BINDGEN=1`.

**Disk:** `third_party/darkfi/target/` and `rust/target/` grow large. Delete a finished NDK triple (`rust/target/aarch64-linux-android`) after copying `.so` files. Do not `make clean` / `distclean` the vendored DarkFi proofs tree to “fix” a build.

**Optional binaries:** `./scripts/build-darkirc-android.sh` (legacy `darkirc_exec`), `./scripts/build-darkfid-android.sh`.

IDE setup, emulators, signing, and troubleshooting: **[Setup Documentation](docs/Setup.md)**.

## Repository layout

```text
parent/
  darkfi/                    # optional; app vendors into third_party/darkfi
  darkfi-lightwalletd/       # gRPC lightwalletd (local sync target)
  blackhawk/                 # Nighthawk's standalone FFI + UnifOMR core (MIT)
  nighthawk-android-wallet/  # this repo (GitHub: nighthawk-apps/nighthawk-android-wallet)
  nighthawk-ios-wallet/
  nighthawk-desktop/
  moonshine/
```

Vendored DarkFi and RandomX are **git submodules** (`third_party/darkfi`,
`third_party/RandomX`). Clone with `--recurse-submodules`, or run
`./scripts/vendor-darkfi.sh` after clone.
The shared UniFFI crate lives in the sibling [`blackhawk`](../blackhawk) repository (`crates/blackhawk`).

---

## Prerequisites

| Requirement | Notes |
|-------------|--------|
| **JDK 17+** | Temurin common; Gradle may use toolchains — see [Setup](docs/Setup.md) |
| **Android SDK** | SDK Manager → set `ANDROID_HOME`; add `platform-tools` to `PATH` for `adb` |
| **Android NDK** | **`30.0.16248370`** (`gradle.properties` `ANDROID_NDK_VERSION`). `sdkmanager --install "ndk;30.0.16248370"` then `export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/30.0.16248370"` |
| **Rust + Cargo** | [rustup](https://rustup.rs/) stable |
| **`cargo-ndk`** | Pin `4.1.2` (F-Droid). The FFI script defaults `CARGO_HOME` to the repo `.cargo-home`, so `cargo install cargo-ndk@4.1.2` into `~/.cargo` is easy to miss. Either `CARGO_HOME=$PWD/.cargo-home cargo install cargo-ndk@4.1.2` or keep `~/.cargo/bin` on `PATH` (the script now searches both). |
| **Android Rust targets** | See command below |
| **Vendored DarkFi** | git submodule at `docs/upstream/darkfi-revision.txt`; `./scripts/vendor-darkfi.sh` |

```bash
rustup target add aarch64-linux-android x86_64-linux-android
```

---

## Build

### UniFFI native libraries

Produces `libblackhawk.so` per ABI, copies into `artifacts/mobile-ffi/` and `darkfi-android-sdk/src/main/jniLibs/`, and regenerates Kotlin bindings from `third_party/blackhawk/crates/blackhawk/src/blackhawk.udl`.

```bash
export ANDROID_NDK_HOME=/path/to/ndk   # e.g. ~/Library/Android/sdk/ndk/30.0.16248370
./scripts/build-darkfi-mobile-ffi-android.sh

# Emulator + device only:
# MOBILE_FFI_ABIS="arm64-v8a x86_64" ./scripts/build-darkfi-mobile-ffi-android.sh
```

Re-run whenever Rust sources or the UDL change. If matching `.so` files already exist in `artifacts/mobile-ffi` / `jniLibs`, Gradle alone is enough until the next Rust/UDL change.

<details>
<summary>Manual cargo-ndk copy (equivalent to the script)</summary>

```bash
export ANDROID_NDK_HOME
cd third_party/blackhawk
cargo ndk \
  -t arm64-v8a -t x86_64 \
  build --release -p blackhawk --features darkirc,nym

JNILIBS=../../darkfi-android-sdk/src/main/jniLibs
T=target
mkdir -p "$JNILIBS/arm64-v8a" "$JNILIBS/x86_64"
cp "$T/aarch64-linux-android/release/libblackhawk.so"   "$JNILIBS/arm64-v8a/"
cp "$T/x86_64-linux-android/release/libblackhawk.so"   "$JNILIBS/x86_64/"
cd ../..
```

</details>

Crate details: [`third_party/blackhawk/README.md`](third_party/blackhawk/README.md).  
Feature catalog: [`docs/app-features.md`](docs/app-features.md) · Plan: [`docs/implementation-plan.md`](docs/implementation-plan.md).

### Android app

```bash
# Mainnet debug
./gradlew :app:assembleDarkfimainnetDebug

# Testnet debug (distinct applicationId `.testnet`)
./gradlew :app:assembleDarkfitestnetDebug

./gradlew assembleDebug

# Release (keystore required — see docs/Setup.md)
# ./gradlew :app:assembleDarkfimainnetRelease
# Remote HTTPS requires TLS pin:
# ./gradlew :app:assembleDarkfimainnetRelease -PLIGHTWALLET_TLS_PIN_SHA256=<64hex>
```

APKs under `app/build/outputs/apk/`. Install:

```bash
./gradlew :app:installDarkfimainnetDebug
# or: adb install -r app/build/outputs/apk/darkfimainnet/debug/app-darkfimainnet-debug.apk
```

---

## Chat (DarkIRC / EventGraph)

In-app **Chat** uses a **native in-process DarkIRC daemon** over UniFFI (`start_darkirc` + `DarkircEventCallback`). Same model as iOS. See [DarkFi integration](docs/darkfi-integration.md) and [Nighthawk Mesh](docs/nighthawk-mesh.md). Optional packaged `darkirc_exec` remains a **legacy IRC subprocess** ([packaging notes](docs/darkirc-embedded-android.md)); desktop reverse-port IRC is [android-darkirc-chat.md](docs/android-darkirc-chat.md).

| Capability | Behavior |
|------------|----------|
| Transport | Same app network as the wallet. **Nym** (default) dials clearnet `tcp+tls` seeds through the mixnet. **Tor** uses onion seeds. **Direct** is clearnet |
| Nearby hop | Optional BLE **Nighthawk Mesh** — encrypted EventGraph only (no share-internet this pass) |
| Status | `darkirc_status()` → `ConnectedDirect`, `ConnectedViaTor`, or `ConnectedViaNym` |
| Public channels | `#nighthawk` (default), then `#dev` … `#lunardao` (labeled as public plaintext DAG channels) |
| E2E DMs | ChaCha via `chacha_encrypt_dm` / `chacha_decrypt_dm`; DM contact secrets are stored in Tink AEAD DataStore and registered in-memory via UniFFI (`register_dm_contact`) |
| Chat + Wallet | Interactive `drk:` invoice cards with one-tap Pay, composer Send/Request/Tip sheet with post-broadcast receipt cards, encrypted memos on default trial-decrypt sends, unified `NighthawkContactStore` (`nighthawk://contact` invite QR & safety numbers), encrypted chat history (`chat_history_v1.enc`) & offline outbox, connection diagnostics sheet (`darkircOutboundSlots` + `transportSnapshotJson`), and clearnet link guard |
| DAG history | First P2P connect can take several minutes |
| Settings | **Settings → Network privacy** chooses Nym, Tor, or Direct via unified `TransportManager` (`SessionTransport` session-only override on splash skip). Chat settings show that choice |

```bash
./scripts/build-darkfi-mobile-ffi-android.sh
./gradlew :darkfi-android-sdk:testDebugUnitTest
./gradlew :app:installDarkfimainnetDebug
```

---

## Nighthawk Mesh (encrypted EventGraph hop)

Optional nearby BLE hop for **encrypted DarkIRC DAG** frames (Noise per GATT neighbor). Frame size is capped per message type, dedup ignores the timestamp, and aged sessions are rekeyed. Chat still goes through EventGraph → `event_pub` → UI. Share-internet / SoftAP / BLE LWD are **off**. Rebuild with `SKIP_UNIFFI_BINDGEN=1` after mesh C ABI changes. Full write-up: [docs/nighthawk-mesh.md](docs/nighthawk-mesh.md).

---

## Architecture

- **UI:** `ui-lib` Compose — onboarding, backup (with 3-word verification), restore, send (reports **Broadcasted** only after lightwalletd mempool confirmation), receive, settings, chat, DAO hub. Bottom nav: **Chat, Wallet, Dex, DAO, Settings**. The app opens on **Chat**. Request, Receive, Send, scan-to-send, and send-again are on the Wallet screen. Zero Firebase, Crashlytics, or third-party telemetry SDKs exist in any build.
- **Themes:** Stealth (default dark), Light (mist), Paper (white; a light system theme with nothing stored resolves to Paper), Midnight. Light and Paper accents are graphite and grey, not teal (`APP_THEME_VARIANT`).
- **Settings:** identity (IRC nickname / chat public ID / gated secret), Network privacy (Nym default / Tor / Direct), Share Nighthawk, DAO, chat, server, security, about.
- **Wallet SDK:** `darkfi-android-sdk` — `PersistableDarkfiWallet`, `DarkfiMnemonic` (22-word), `DarkfiWalletCoordinator`, `DarkfiSynchronizer`.
- **Balance:** single confirmed/spendable DRK tally plus custom DarkFi tokens.
- **RPC presets:** `DarkfiEndpoint` defaults to `https://epidermis-sandbox-marshland.ngrok-free.dev:443` (with pinned leaf SHA-256) on testnet and `http://127.0.0.1:9067` on mainnet. Network identity is enforced via `GetLightInfo.chain_name`.
- **Native:** 64-bit only (**arm64-v8a** and **x86_64** — aligned with Google Play 64-bit / 16 KB page alignment and F-Droid APK size limits) compiled with NDK **`30.0.16248370`** into `libblackhawk.so` under `jniLibs/<abi>/`. Mesh C ABI: `SKIP_UNIFFI_BINDGEN=1`.

### UniFFI & native bridge

| Piece | Role |
|-------|------|
| **`third_party/blackhawk`** | UniFFI **0.32** `cdylib` (`blackhawk.udl`) + mesh C ABI — [crate README](third_party/blackhawk/README.md) |
| **Generated Kotlin** | `com.nighthawkapps.lib.uniffi.blackhawk` (via build script) |
| **`DarkfiMobileFfiApi`** | Stable façade so UI avoids importing generated symbols |
| **`rust/darkfi-android-bridge`** | Legacy minimal bridge — prefer `blackhawk` |
| **JNA** | UniFFI **0.32** Kotlin bindings (`net.java.dev.jna:jna` **5.19.1**) |
| **`jniLibs/`** | Per-ABI `.so` — Gradle does **not** invoke Cargo automatically |

---

## Privacy & security

The wallet talks only to **`darkfi-lightwalletd`** (never production `darkfid`). Sibling docs: [`darkfi-lightwalletd`](../darkfi-lightwalletd) · TLS pin: [`docs/TLS_PINNING.md`](../darkfi-lightwalletd/docs/TLS_PINNING.md).

### TLS pin (remote HTTPS)

```bash
openssl x509 -in lightwalletd.crt -outform DER | openssl dgst -sha256 -hex
# → 64 hex chars

./gradlew :app:assembleDarkfimainnetRelease -PLIGHTWALLET_TLS_PIN_SHA256=<64hex>
# or gradle.properties: LIGHTWALLET_TLS_PIN_SHA256=<64hex>
```

- Manifest meta: `com.nighthawkapps.lightwallet_tls_pin_sha256`
- Runtime override: SharedPreferences `darkfi_lightwallet_security` / `lightwallet_tls_pin_sha256`
- Loopback `http://127.0.0.1:9067` may omit the pin; remote `https://` / `tcp+tls://` **fail closed** without it

### Nym and Tor

**Network privacy** defaults to an in-process Nym mixnet SOCKS proxy (`127.0.0.1:1080`). Wallet lightwalletd traffic, clearnet HTTP, DarkIRC, and embedded darkfid P2P all use that choice. Tor uses in-process Arti (or an external SOCKS proxy). Direct uses the device network.

Nym's Android TLS verifier is initialized with the app context before the first directory request. Certificate revocation lists are fetched over cleartext HTTP; the host allowlist lives in `app/src/main/res/xml/network_security_config.xml` (from rustls-platform-verifier 0.7.1). Release builds write native network logs to logcat tag `darkfi-net` because DarkFi compiles out the `log` crate.

The SDK rewrites a remote lightwallet URL to `socks5://proxy/dest`. Loopback stays direct. Remote HTTPS still needs a TLS pin.

### Sync & network

| # | Feature | Status | Description |
|---|---------|--------|-------------|
| 1 | **No direct darkfid** | ✅ | `direct-darkfid` off in production |
| 2 | **Block range padding** | ✅ | Power-of-2 buckets (min 1024) |
| 3 | **Polling jitter** | ✅ | ±30% sync intervals |
| 4 | **TLS pin (S8)** | ✅ | Leaf-cert SHA-256 |
| 5 | **Cleartext loopback only** | ✅ | Non-loopback `http://` refused |
| 6 | **Trial-decrypt default + optional UnifOMR (S15)** | ✅ | Trial-decrypt default; opt-in UnifOMR with backoff |
| 7 | **Tor SOCKS5 dial** | ✅ | `socks5://` for lightwallet gRPC |
| 8 | **Reorg recovery (R1)** | ✅ | `rewind_to_height()`; UI count is history rows with `block_height > rewind` |
| 9 | **Tip regression (R4)** | ✅ | `new_tip < prev_tip` triggers reorg |
| 10 | **Server switch reset** | ✅ | Clears tip / OMR counters |
| 11 | **Instant Sync & Checkpoints** | ✅ | Instant restore from authenticated `TreeState` / `CheckpointSnapshot` |
| 12 | **Real Birthday Clamping** | ✅ | Strict scan bounds; never trial-decrypt below birthday |
| 13 | **UnifOMR Pipelining** | ✅ | Window N+1 prefetch concurrent with window N application; in-order buffer |
| 14 | **ZKAS & Key Cache** | ✅ | In-memory LRU + disk cache for contract bincodes and proving keys |
| 15 | **Proto Version Lockstep** | ✅ | Major-version semver check on `LightInfo.proto_version` |

See [docs/instant-sync-strategy.md](docs/instant-sync-strategy.md) for the original instant-sync layout. The follow-on catch-up plan (historical snapshots, padded ranges, detection-key pool, lightwalletd changes) is [docs/wallet-sync-speed-plan.md](docs/wallet-sync-speed-plan.md).

### Data-at-rest & logging

| # | Feature | Status | Description |
|---|---------|--------|-------------|
| 8 | **Wallet pass** | ✅ | Encrypted DataStore (`DrkWalletPassStore`) |
| 9 | **Encrypted memo (RAM)** | ✅ | Session keystream; not on disk |
| 10 | **Log redaction** | ✅ | `redact_sync_error()` |

### UnifOMR (`unifomr-v2`)

- Requires **darkfi-lightwalletd** with `unifomr`
- Crypto parity: Param2 RLWE (`n=1024`), raw-NTT seeded detection keys (`~30 MiB`), `40 KiB` digests, 2-RPC streaming Batch PIR
- Flow: RegisterCluePublicKey → GetClue → SendTransaction(omr_clue) → GetUnifOmrDigest → FetchPirBatchStream
- Sync fail-closed if clue PK registration fails; send uses LWD `SendTransaction` only (24h clue hint)
- **Trial decryption is the default.** Money notes, token mints, and compact DAO calls sync without a clue. Experimental UnifOMR is off under Advanced settings. Turn it on only when both wallets are registered on the same lightwalletd. It is not maintained until DarkFi mainnet contracts are live. Forcing trial while UnifOMR strict mode is still on must clear strict mode first, or the scan cursor can idle. A `GetBlockRange` hole stores only the last contiguous height returned; rewinding a tree that already has those commitments duplicates leaves — rebuild from `GetNoteCommitments`.
- Default local endpoint: `http://127.0.0.1:9067`
- Limits: [`docs/unifomr_mvp_limits.md`](docs/unifomr_mvp_limits.md)

| # | Feature | Status |
|---|---------|--------|
| 11 | UnifOMR v2 only (`unifomr-v2`) | ✅ |
| 12 | FHE any-match client path | ✅ |
| 13 | Multi-pubkey (cap 16) | ✅ |
| 14 | BFV query LRU (cap 16) | ✅ |
| 15 | Hard-fail digest (S11) | ✅ |
| 16 | Tip completeness (S24) | ✅ |
| 17 | Nullifiers all blocks (S25) | ✅ |
| 18 | SendTransaction + clue | ✅ |
| 19 | Domain-separated KDF | ✅ |
| 20 | Pool-based key delivery | ❌ |
| 21 | Cross-wallet trial fallback | ✅ |
| 22 | `SyncFallbackReason` via UniFFI | ✅ |
| 23 | Inter-match gap scanning | ✅ |
| 24 | Reorg callback | ✅ |
| 25 | LWD-only (`darkfidRpcUrl` default null) | ✅ |
| 26 | Wallet Tor bootstrap flag | ✅ |
| 27 | DM keypair UniFFI | ✅ |
| 28 | `chain_name` network guard | ✅ |

### What the server learns

| Sync mode | Learns | Does not learn |
|-----------|--------|----------------|
| **UnifOMR** | Encrypted digest + PIR window; clue-PK lookups | Which notes decrypt, spend keys |
| **Trial / gap** | Padded / gap ranges | Which notes decrypt |
| **Direct darkfid** ⚠️ | Everything | *(disabled — leave `darkfidRpcUrl` unset)* |

### Sync modes

| Mode | When | Privacy | Bandwidth |
|------|------|---------|-----------|
| **Trial (LWD)** | Default sync mode | Moderate | Higher |
| **UnifOMR (0x05)** | Opt-in experimental (server advertises `unifomr`) | Best (MVP limits) | Low–medium |
| **Direct darkfid** | Dev feature only | Poor | Highest |

Code: `third_party/blackhawk/crates/blackhawk/src/{sync,lightwallet_client,transactions,block_cache}`  
Checklist: [`docs/verification-checklist.md`](docs/verification-checklist.md).

---

## Verification

Mirrors [.github/workflows/pull-request.yml](.github/workflows/pull-request.yml) where tooling resolves:

| Step | Command |
|------|---------|
| JVM libraries | `./gradlew :configuration-api-lib:check :preference-api-lib:check :spackle-lib:check` |
| Wallet SDK unit tests | `./gradlew :darkfi-android-sdk:testDebugUnitTest` |
| UI library unit tests | `./gradlew :ui-lib:testDebugUnitTest` |
| UniFFI crate tests | `cd third_party/blackhawk && cargo test -p blackhawk --lib` |
| Repo JVM tests | `./gradlew test` |
| Mainnet debug APK | `./gradlew :app:assembleDarkfimainnetDebug` |
| Android Lint | `ORG_GRADLE_PROJECT_IS_MINIFY_ENABLED=false ./gradlew :app:lintDarkfimainnetRelease` |
| ktlint | `./gradlew ktlint` / `./gradlew ktlintFormat` |

Notes:

- `./gradlew checkProperties` validates signing-related props (CI/release defaults).
- ktlint uses `com.pinterest.ktlint:ktlint-cli` (`KTLINT_VERSION` in `gradle.properties`).
- `./gradlew detektAll` runs in CI; a clean pass needs backlog clearance.

---

## Known issues

1. Intel machines may need `WALLET_IS_DEPENDENCY_LOCKING_ENABLED=false` in `~/.gradle/gradle.properties` if locking flakes during IDE sync.
2. Gradle may warn about mixed AGP detection for composite builds—safe when versions match under `build-conventions-*`.
3. `IS_ANDROID_INSTRUMENTATION_TEST_COVERAGE_ENABLED` prevents interactive debugging of the debug APK (CI-only).
4. Compose + Jacoco coverage remains limited upstream.
5. DarkIRC over Nym dials the public clearnet seeds through the mixnet. Those port-9600 handshakes can stall; switch to Tor, or use **Continue without Nym**, if chat stays on "waiting for peers".
6. Android targets **64-bit ABIs only (`arm64-v8a` and `x86_64`)** built with NDK `30.0.16248370` (aligned with Google Play 64-bit / 16 KB page alignment and F-Droid APK size limits); 32-bit `armeabi-v7a` and `x86` are no longer built.
7. Experimental strict UnifOMR (opt-in under Advanced settings; trial decryption is the default) does not trial-decrypt own change or a Moonshine `--no-omr` payment. Turn strict mode off, or those notes stay unscanned. A compact-block hole must not mark the missing heights scanned. Rebuilding the money tree from `GetNoteCommitments` is required after a strict pass already appended commitments; a rewind that appends again duplicates leaves.
8. `git.dark.fi` returns HTTP 504. `kvdb-overlay` is fetched from GitLab (`nighthawk24/kvdb-overlay` `accd2689`), RandomX from Codeberg (`0e31d5a`), and `rust-url` from GitHub (`v258`). The F-Droid RandomX path patch keys the Codeberg URL, which now matches `Cargo.toml`.

### Install & shortcuts

- This tree does **not** migrate data from older package IDs—restore from seed if needed.
- `shortcuts.xml` hard-codes `android:targetPackage="com.nighthawkwallet.android"` (no `${applicationId}` substitution). Avoid shipping mismatched testnet shortcuts silently.

---

## Related projects

| Sibling directory | Role |
|-------------------|------|
| `../darkfi-lightwalletd` | Compact-block / UnifOMR gRPC server |
| `../blackhawk` | Standalone FFI + UnifOMR core (MIT, also vendored as `third_party/blackhawk`) |
| `../nighthawk-ios-wallet` | iOS wallet |
| `../nighthawk-desktop` | Desktop wallet (Tauri) |
| `../moonshine` | CLI light wallet |

## Contributing & support

- Guidelines: [Contributing](docs/CONTRIBUTING.md)
- Translations: [Crowdin](https://crowdin.com/project/nighthawk-wallet/) [![Crowdin](https://badges.crowdin.net/nighthawk-wallet/localized.svg)](https://crowdin.com/project/nighthawk-wallet)
- Security: [GitHub Security Advisories](https://github.com/nighthawk-apps/nighthawk-android-wallet/security) or maintainer channels. Do not disclose publicly before coordinated disclosure.
- Issues / features: GitHub issues on this repository
- Support: [DM @NighthawkWallet on X](https://x.com/nighthawkwallet)
- Email: `nighthawkwallet@protonmail.com`

---

## Disclaimers

- Funding/on-ramp and third-party exchange shortcuts were removed; acquire DRK through channels you trust.
- Chat uses an in-process EventGraph daemon via UniFFI; optional Tor routes P2P through in-process **Arti** SOCKS5.
- Fiat hints depend on public APIs (`COIN_GECKO_ASSET_ID`) and may be unavailable.

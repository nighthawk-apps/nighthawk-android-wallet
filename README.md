# Nighthawk (DarkFi Edition) for Android

<p align="center">
  <img src="docs/images/android-phone.png" alt="Nighthawk Android — phone (portrait)" height="420">
  &nbsp;&nbsp;
  <img src="docs/images/android-fold.png" alt="Nighthawk Android — fold (inner display)" height="420">
</p>

Self-custodial, privacy-focussed **DarkFi** wallet, encrypted chat, and DAO toolkit for Android by [Nighthawk Apps](https://nighthawkapps.com), powered by [`blackhawk`](https://github.com/nighthawk-apps/blackhawk) via UniFFI.

**3.2.10** (`WALLET_VERSION_CODE=30200810`) · `blackhawk` `0.4.5` (proto `3.0.0`) · DarkFi pin `8d2a24c48` · Arti `0.49` · NDK `30.0.16248370` · 64-bit (`arm64-v8a`, `x86_64`).

## Highlights

- **Private transfers, tokens & DAOs:** Shielded-only DarkFi transfers (DRK + custom tokens), 22-word mnemonic backup with verification, mempool-verified broadcasts, and DAO Hub (**Chat · Wallet · DEX · DAO · Settings**).
- **Nym mixnet by default:** Routes wallet sync, broadcast, DarkIRC chat, and SPKI-pinned fiat quotes through in-process **Nym**, with atomic switching to **Arti (Tor)** and a persistent **Disable Direct Connection** lock. Default testnet server: `https://testnet.lightwalletd.com:443` (leaf SHA-256 `929013608829dd48731021e49e08c09dfe8dbfed1d9022a14d4548799b6b2ff2`).
- **Trial decryption default:** Compact-block scanning (`omit_omr_clues`, `1024`-block aligned buckets) with `FlowSyncWave` progress; opt-in **UnifOMR v2 + streaming Batch PIR** under Settings → Advanced. [`blackhawk`](https://github.com/nighthawk-apps/blackhawk#faster-trial-decryption) includes Zakura's [`zakura-pasta-curves`](https://crates.io/crates/zakura-pasta-curves) curve library and its AArch64 assembly for batched trial decryption: about 2.9× faster per note on a Volla Phone Quintus, with a self-checked fallback to upstream `pasta_curves`.
- **In-process DarkIRC + BLE mesh:** Encrypted chat with `ChaChaBox` + **Double Ratchet (`NHDR1:`)** DMs, interactive `drk:` invoice cards, and optional offline BLE **Nighthawk Mesh** EventGraph gossip.
- **Experimental (test builds):** **Nighthawk ID (`nhid1…`)** and **1:1 voice and video**. The ID is a shareable chat name derived from the 22-word seed, separate from spend keys. Calls are set up inside an encrypted DarkIRC DM. Audio and video stay encrypted on the phones and use a TURN relay by default. Direct phone-to-phone media is opt-in and shows your IP to the peer. Device media is not verified yet. Privacy limits are in the [extended README](docs/readme-extended.md#nighthawk-id-and-calls-privacy).
- **Zero telemetry:** No Firebase, Crashlytics, or analytics SDKs; release builds strip `android.util.Log`.

## Download

- **F-Droid (testnet):** `com.nighthawkwallet.android.testnet` / flavor `darkfitestnet` ([`docs/fdroid.md`](docs/fdroid.md)) — unsigned local APK via `FDROID_BUILD=1 bundle exec fastlane fdroid`.
- **Google Play:** Listing pending finalization.

## Quick start

Requires **JDK 17+**, **Android SDK + NDK `30.0.16248370`**, **Rust stable** (`aarch64-linux-android`, `x86_64-linux-android`), and **`cargo-ndk@4.1.2`**.

```bash
# 1) Initialize submodules (darkfi, RandomX, blackhawk) and compile DarkFi zkas proofs
./scripts/vendor-darkfi.sh

# 2) Build libblackhawk.so (64-bit ABIs) and regenerate Kotlin UniFFI bindings
export ANDROID_HOME="$HOME/Library/Android/sdk"
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/30.0.16248370"
./scripts/build-darkfi-mobile-ffi-android.sh

# 3) Install debug APK (testnet side-by-side or mainnet)
./gradlew :app:installDarkfitestnetDebug
# ./gradlew :app:installDarkfimainnetDebug

# 4) Lint & unit tests
./gradlew ktlint checkProperties :darkfi-android-sdk:testDebugUnitTest :ui-lib:testDebugUnitTest
```

## Documentation

- [Extended README](docs/readme-extended.md) — privacy architecture, prerequisites, manual `cargo-ndk` builds, DarkIRC & BLE mesh, TLS pinning, sync/OMR matrices, verification, known issues, and disclaimers
- [Setup guide](docs/Setup.md) · [F-Droid builds](docs/fdroid.md) · [Version lockstep](docs/VERSION_LOCKSTEP.md)
- [Feature catalog](docs/app-features.md) · [Nighthawk Mesh](docs/nighthawk-mesh.md) · [UnifOMR limits](docs/unifomr_mvp_limits.md) · [Contributing](CONTRIBUTING.md)

## Related projects

[`blackhawk`](../blackhawk) · [`darkfi-lightwalletd`](../darkfi-lightwalletd) · [`moonshine`](../moonshine) · [`nighthawk-desktop`](../nighthawk-desktop) · [`nighthawk-ios-wallet`](../nighthawk-ios-wallet)

## Support & license

- Security: [GitHub Security Advisories](https://github.com/nighthawk-apps/nighthawk-android-wallet/security) or `nighthawkwallet@protonmail.com`
- Support: GitHub Issues · [@NighthawkWallet on X](https://x.com/nighthawkwallet) · [Crowdin translations](https://crowdin.com/project/nighthawk-wallet/)
- License: **MIT** ([`LICENSE`](LICENSE)).

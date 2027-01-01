# Nighthawk for Android

Self-custodial, privacy-focussed **DarkFi** wallet, encrypted chat, and DAO toolkit for Android by [Nighthawk Apps](https://nighthawkapps.com), powered by [`blackhawk`](https://github.com/nighthawk-apps/blackhawk) via UniFFI.

**Latest GitHub release: [3.5.00](https://github.com/nighthawk-apps/nighthawk-android-wallet/releases/tag/v3.5.00)** ([download](#download)).

**Source version: 3.5.01** (`WALLET_VERSION_CODE=30500801`) · `blackhawk` `0.4.15` (proto `4.0.0`) · DarkFi pin `5d4ee050f` · Arti `0.49` · NDK `30.0.16248370` · 64-bit (`arm64-v8a`, `x86_64`).

**Current status (2027-01-01):** The source on this branch is `3.5.01` (`30500801`). The `v3.5.01` tag exists, but GitHub has no release for `3.5.01`; the latest published GitHub release is `3.5.00`. This train belongs with iOS `3.5.01`, desktop `3.5.1`, Moonshine `3.5.1`, blackhawk `0.4.15`, and lightwalletd `0.3.29`. Update if you have `3.4.00`: its first sync restarted every 20 seconds until connected. On Android 8.1, `3.4.00` cannot be updated in place: write down the recovery phrase, uninstall, install the latest release (`3.5.00`), and restore. DarkFi is still testnet. The DEX tab is a placeholder.

**Security review (2026-12-29):** a local review checked [OWASP MASVS](https://mas.owasp.org/MASVS/) storage, cryptography, authentication, network, platform, code, and privacy controls, plus a git-history secret scan. This is not an OWASP certification.

## Highlights

- **Private transfers, tokens & DAOs:** Shielded-only DarkFi transfers (DRK + custom tokens), 22-word mnemonic backup with verification, mempool-verified broadcasts, and DAO Hub. The DEX tab is a placeholder.
- **Nym mixnet by default:** Routes wallet sync, broadcast, DarkIRC chat, and SPKI-pinned fiat quotes through in-process **Nym**, with atomic switching to **Arti (Tor)** and a persistent **Disable Direct Connection** lock. Desktop defaults to Tor; both routes stay selectable in Settings. See [Nym, Tor and direct connections](docs/nym-and-tor.md#why-mobile-defaults-to-nym-and-desktop-defaults-to-tor). Default testnet server: `https://testnet.lightwalletd.com:443` (leaf SHA-256 `929013608829dd48731021e49e08c09dfe8dbfed1d9022a14d4548799b6b2ff2`).
- **Trial decryption default:** Compact-block scanning (`omit_omr_clues`, `1024`-block aligned buckets) with `FlowSyncWave` progress; opt-in **UnifOMR v4 + Compact PIR** (`unifomr-v4`) under Settings → Advanced for busy chains (~31.1 MiB daily session-key upload over Nym or Tor, 20-match cap with observable pause and recovery download, temporary 512-entry directory limit; DarkFi payments are not post-quantum). [`blackhawk`](https://github.com/nighthawk-apps/blackhawk#faster-trial-decryption) includes Zakura's [`zakura-pasta-curves`](https://crates.io/crates/zakura-pasta-curves) curve library and its AArch64 assembly for batched trial decryption: about 2.9× faster per note on a Volla Phone Quintus, with a self-checked fallback to upstream `pasta_curves`.
- **In-process DarkIRC + BLE mesh:** Encrypted chat with `ChaChaBox` + **Double Ratchet (`NHDR1:`)** DMs, interactive `drk:` invoice cards, and optional offline BLE **Nighthawk Mesh** EventGraph gossip.
- **Nighthawk ID (`nhid1…`):** A shareable chat name derived from the 22-word seed, separate from spend keys, with a signed contact card.
- **1:1 voice and video (experimental):** Between Android and iOS, version 3.3.04 or newer. Calls are set up inside an encrypted DarkIRC DM, and both phones show a code to compare. Sound and picture are encrypted end to end and go through a TURN relay that you enter, because none is built in. Direct phone-to-phone media is opt-in and shows your IP to the peer. Privacy limits are in the [extended README](docs/readme-extended.md#nighthawk-id-and-calls-privacy).
- **Zero telemetry:** No Firebase, Crashlytics, or analytics SDKs; release builds strip `android.util.Log`.

## Download

- **Latest GitHub APK (testnet):** [`nighthawk-testnet-3.5.00.apk`](https://github.com/nighthawk-apps/nighthawk-android-wallet/releases/download/v3.5.00/nighthawk-testnet-3.5.00.apk).
- **F-Droid (testnet):** `com.nighthawkwallet.android.testnet` / flavor `darkfitestnet` ([`docs/fdroid.md`](docs/fdroid.md)). Recipe version `3.5.01`. Unsigned local APK via `FDROID_BUILD=1 bundle exec fastlane fdroid`. The GitHub APK and an F-Droid build use different signatures.
- **Google Play:** Listing pending finalization.

## Quick start

Requires **JDK 17+**, **Android SDK + NDK `30.0.16248370`**, **Rust stable** (`aarch64-linux-android`, `x86_64-linux-android`), and **`cargo-ndk@4.1.2`**.

```bash
# 1) Initialize submodules (darkfi, RandomX, blackhawk) and compile DarkFi zkas proofs
./scripts/vendor-darkfi.sh

# 2) Build libblackhawk.so and libblackhawk_rtc.so (64-bit ABIs) and regenerate the Kotlin bindings
export ANDROID_HOME="$HOME/Library/Android/sdk"   # Linux: $HOME/Android/Sdk
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/30.0.16248370"
./scripts/build-darkfi-mobile-ffi-android.sh
./scripts/build-blackhawk-rtc-android.sh

# 3) Install debug APK (testnet side-by-side or mainnet)
./gradlew :app:installDarkfitestnetDebug
# ./gradlew :app:installDarkfimainnetDebug

# 4) Lint & unit tests
./gradlew ktlint checkProperties :darkfi-android-sdk:testDebugUnitTest :ui-lib:testDebugUnitTest
```

## Documentation

- [Extended README](docs/readme-extended.md) — privacy architecture, prerequisites, manual `cargo-ndk` builds, DarkIRC & BLE mesh, TLS pinning, sync/OMR matrices, verification, known issues, and disclaimers
- [Setup guide](docs/Setup.md) · [F-Droid builds](docs/fdroid.md) · [Version lockstep](docs/VERSION_LOCKSTEP.md)
- [All documents](docs/README.md) · [Architecture](docs/Architecture.md) · [Feature catalog](docs/app-features.md) · [Nighthawk Mesh](docs/nighthawk-mesh.md) · [UnifOMR v4 spec](https://github.com/nighthawk-apps/darkfi-lightwalletd/blob/main/docs/unifomr-v4.md) · [Contributing](CONTRIBUTING.md)

## Related projects

[`blackhawk`](https://github.com/nighthawk-apps/blackhawk) · [`darkfi-lightwalletd`](https://github.com/nighthawk-apps/darkfi-lightwalletd) · [`moonshine`](https://github.com/nighthawk-apps/moonshine) · [`nighthawk-desktop`](https://github.com/nighthawk-apps/nighthawk-desktop) · [`nighthawk-ios-wallet`](https://github.com/nighthawk-apps/nighthawk-ios-wallet)

## Support & license

- Security: `nighthawkwallet@protonmail.com` (PGP and details in [`SECURITY.md`](SECURITY.md))
- Support: GitHub Issues · [@NighthawkWallet on X](https://x.com/nighthawkwallet) · [Crowdin translations](https://crowdin.com/project/nighthawk-wallet/)
- License: **MIT** ([`LICENSE`](LICENSE)).

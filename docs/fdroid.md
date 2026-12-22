# F-Droid (DarkFi testnet edition)

## Package identity

| Field | DarkFi **testnet** edition |
|-------|----------------------------|
| Application id | **`com.nighthawkwallet.android.testnet`** |
| Gradle flavor | **`darkfitestnet`** |
| Version props | **`WALLET_VERSION_*`** |
| F-Droid metadata | **`metadata/com.nighthawkwallet.android.testnet.yml`** |
| Native ABIs | **64-bit only (`arm64-v8a`, `x86_64`), NDK `30.0.16248370`** (Play 64-bit / 16 KB alignment & F-Droid APK size) |
| Default LWD | Nighthawk testnet TLS (testnet.lightwalletd.com) (`https://testnet.lightwalletd.com:443`) with pinned leaf cert (`929013608829dd48731021e49e08c09dfe8dbfed1d9022a14d4548799b6b2ff2`). Loopback `127.0.0.1:9067` / custom server presets remain selectable in Settings. |

This is a **testnet** listing for alpha / Studio Cloudflare Tunnel lightwalletd — not mainnet. Zero Firebase/Crashlytics or proprietary analytics SDKs are included in any build.
A future mainnet F-Droid app would use `com.nighthawkwallet.android` / `darkfimainnet`.

## Local unsigned APK (same task F-Droid runs)

```bash
git submodule update --init --recursive
./scripts/vendor-darkfi.sh
./scripts/build-darkfi-mobile-ffi-android.sh
bundle exec fastlane fdroid
# → assembleDarkfitestnetRelease (unsigned)
```

F-Droid clones this repo with `submodules: true` (DarkFi + RandomX). Bump a
submodule, commit the gitlink, and tag a new `WALLET_VERSION_*` — no fdroiddata
srclib SHA edit.

## AutoUpdate after merge

1. Bump `WALLET_VERSION_NAME` / `WALLET_VERSION_CODE` in `gradle.properties`.
2. Add Fastlane changelog `fastlane/metadata/android/en-US/changelogs/<WALLET_VERSION_CODE>.txt` (F-Droid What's New).
3. Push a git tag (e.g. `v3.00.04`) on the commit F-Droid should build (`nighthawk-dark` or `main` once DarkFi is default).
4. F-Droid `UpdateCheckMode: Tags` + `UpdateCheckData` on `WALLET_VERSION_*` picks up the tag.

Tagging alone does **not** run this repo’s GitHub `Deploy` workflow (that is branch/`workflow_dispatch` + Play secrets). F-Droid’s scanner is separate.

## 3.3.04 (this release)

| Field | Value |
|---|---|
| `WALLET_VERSION_NAME` | `3.3.04` |
| `WALLET_VERSION_CODE` | `30300804` |
| `Suggested git tag` | `v3.3.04` |
| Fastlane | `fastlane/metadata/android/en-US/changelogs/30300804.txt` |
| Blackhawk FFI pin | `0.4.9` (`third_party/blackhawk` @ `4cd62e6ecbf71af4117b545c0e61169f9786801d`, DarkFi `5d4ee050f`) |
| Signing | Unchanged: F-Droid signs its build; GitHub APK uses the testnet upload key when published. |

Calls use the Blackhawk call engine and `NHCALL2` signaling with a committed safety code. They cannot connect to 3.3.03 or older. A wallet database that cannot be opened is kept instead of replaced, and only one outbox drain runs at a time, so messages are not sent twice.

## 3.3.03

| Field | Value |
|---|---|
| `WALLET_VERSION_NAME` | `3.3.03` |
| `WALLET_VERSION_CODE` | `30300803` |
| `Suggested git tag` | `v3.3.03` |
| Fastlane | `fastlane/metadata/android/en-US/changelogs/30300803.txt` |
| Blackhawk FFI pin | `0.4.8` (`third_party/blackhawk` @ `1a7cee6eb16d749ec9681836cc5b0f9e4b5b4aaa`, DarkFi `4567ceb9b`) |
| Signing | Unchanged: F-Droid signs its build; GitHub APK uses the testnet upload key when published. |

Lockstep with blackhawk 0.4.8 and lightwalletd 0.3.23: mesh and chat hardening, call relay fixes, and dependency refreshes from the post-3.3.02 audit pass.

## 3.3.02

| Field | Value |
|---|---|
| `WALLET_VERSION_NAME` | `3.3.02` |
| `WALLET_VERSION_CODE` | `30300802` |
| `Suggested git tag` | `v3.3.02` |
| Fastlane | `fastlane/metadata/android/en-US/changelogs/30300802.txt` |
| Blackhawk FFI pin | `0.4.7` (`third_party/blackhawk` @ `3e522327aa9645102f44c64a9effcba956fef710`, DarkFi `4567ceb9b`) |
| Signing | Unchanged from 3.3.01: F-Droid signs its build, and the GitHub APK is signed with the testnet upload key. |

An unsigned contact link now carries only the direct-message key and a suggested nickname. It cannot claim a Nighthawk ID, epoch or capabilities, and a new key under an existing name drops that contact's ID, so a forged link cannot show someone else's safety number. A chat started from a signed card in chat keeps its post-quantum key. Sending in the background no longer stops chat that a call or the app is using. With UnifOMR on, sync refuses a server digest without its reorg-check hash.

## 3.3.01

| Field | Value |
|---|---|
| `WALLET_VERSION_NAME` | `3.3.01` |
| `WALLET_VERSION_CODE` | `30300801` |
| `Suggested git tag` | `v3.3.01` |
| Fastlane | `fastlane/metadata/android/en-US/changelogs/30300801.txt` |
| Blackhawk FFI pin | `0.4.6` (`third_party/blackhawk` @ `7ff2d3a`, DarkFi `4567ceb9b`) |
| Signing | Unchanged from 3.3.00: F-Droid signs its build, and the GitHub APK is signed with the testnet upload key. |

Pick Wallet or Chat as the tab the app opens on. With an app PIN set, a call notification's Answer action waits for unlock. Calls set to relay over Tor or Nym never fall back to a clearnet TURN relay, and log in to the in-process Tor or Nym SOCKS proxy with the per-session credentials (the RTC binding is regenerated with `relaySocksUsername` / `relaySocksPassword`). A contact card with a damaged post-quantum key is refused. The detekt and ktlint limits raised earlier that week are back where they were (composables stay exempt from the size limits), with the baseline cut from 482 to 394 entries. The DRK send/receive E2E column was not run for this tag because the live testnet had not produced a block for about 6.8 days.

## 3.3.00

| Field | Value |
|---|---|
| `WALLET_VERSION_NAME` | `3.3.00` |
| `WALLET_VERSION_CODE` | `30300800` |
| `Suggested git tag` | `v3.3.00` |
| Fastlane | `fastlane/metadata/android/en-US/changelogs/30300800.txt` |
| Blackhawk FFI pin | `0.4.5` (`third_party/blackhawk` @ `f04f068`, DarkFi `8d2a24c48`), unchanged from 3.2.10 |
| Signing | F-Droid signs its build. The recipe has no `Binaries` / `AllowedAPKSigningKeys`: two F-Droid builds of one commit differed in two `.gcc_except_table` blocks of `libblackhawk.so`, so a developer-signed APK cannot match yet. The GitHub APK is signed with the testnet upload key, so it and the F-Droid APK cannot update each other. |

Original wallpaper replaces the Cyberpunk background. Every string is translated into all supported languages; the receive screen reads "DarkFi address to receive funds" and "Copy DarkFi address". Share key moves into the chat + menu as Public Key. The flow sync wave adds a column every 100 ms, holds the measured rate for 1.5 s after activity, then drains and pauses. The Nym prompt is centered, the chat tabs clear the wallpaper wordmark, and the composer row is aligned. Release builds keep `raw/aboutlibraries`, fixing the View Licenses crash. The recipe also builds `libblackhawk_rtc.so`, which the F-Droid APK lacked. ktlint and detekt pass.

## 3.2.10

| Field | Value |
|---|---|
| `WALLET_VERSION_NAME` | `3.2.10` |
| `WALLET_VERSION_CODE` | `30200810` |
| `Suggested git tag` | `v3.2.10` |
| Fastlane | `fastlane/metadata/android/en-US/changelogs/30200810.txt` |
| Blackhawk FFI pin | `0.4.5` (`third_party/blackhawk` @ `f04f068`, DarkFi `8d2a24c48`) |

DMs between Nighthawk users use a post-quantum Double Ratchet (ML-KEM-768 + X25519 from the signed contact card), padded to one size and resent until acknowledged; DMs with stock DarkIRC clients stay plain saltbox. Cards from earlier builds no longer verify, so contacts re-share them. TLS to lightwalletd and TURN offers X25519MLKEM768 in pure Rust (no aws-lc-rs; the build stays reproducible). Calls can reach their TURN relay over TCP/TLS through Nym or Tor (opt-in). Call frames posted in public channels are ignored. Light-wallet proto `3.0.0`: experimental UnifOMR looks clue keys up by directory bucket and checks the recipient's own signature, and fetches matches with fixed-size PIR. Chat releases its DAG store on stop, so a network switch restarts it in-process, and returning to the app keeps the Nym tunnel. Settings are regrouped, notifications hide message text while an app PIN is set, and sync shows a flow-style timeline. DarkFi `nighthawk-testnet` sits on git.dark.fi master with Arti 0.49. serde_json 1.0.157 fixes RUSTSEC-2026-0649 and 0650. Lockstep with iOS `3.2.10`. Desktop and Moonshine `3.2.10`. lightwalletd `0.3.21` (proto `3.0.0`). Blackhawk `0.4.5`.

## 3.2.09

| Field | Value |
|---|---|
| `WALLET_VERSION_NAME` | `3.2.09` |
| `WALLET_VERSION_CODE` | `30200809` |
| `Suggested git tag` | `v3.2.09` |
| Fastlane | `fastlane/metadata/android/en-US/changelogs/30200809.txt` |
| Blackhawk FFI pin | `0.4.4` |

New wallets take a birthday from the lightwalletd tip. Direct audio and video calls link on two phones, including after Home. Lock-screen call notifications do not name the contact. The default call path still needs a relay server. Lockstep with iOS `3.2.09`. Desktop and Moonshine `3.2.9`. lightwalletd `0.3.20`. Blackhawk `0.4.4`.

## 3.2.07

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.2.07` |
| `WALLET_VERSION_CODE` | `30200807` |
| `Suggested git tag` | `v3.2.07` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30200807.txt` |
| Testnet LWD | `https://testnet.lightwalletd.com:443` pin `929013608829dd48731021e49e08c09dfe8dbfed1d9022a14d4548799b6b2ff2` |
| Blackhawk FFI pin | `0.4.3` (`third_party/blackhawk` @ `9d221a561a`) |

Trial decryption stays the default and no longer writes the Money tree. A spend rebuilds that tree from genesis and checks the root against lightwalletd before `drk.transfer`. UnifOMR stays opt-in. Lockstep with iOS `3.2.07`. Desktop `3.2.6`, Moonshine `3.2.6`, and lightwalletd `0.3.18`. Blackhawk stays `0.4.3`.

## 3.2.06

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.2.06` |
| `WALLET_VERSION_CODE` | `30200806` |
| `Suggested git tag` | `v3.2.06` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30200806.txt` |
| Testnet LWD | `https://testnet.lightwalletd.com:443` pin `929013608829dd48731021e49e08c09dfe8dbfed1d9022a14d4548799b6b2ff2` |
| Blackhawk FFI pin | `0.4.3` (`third_party/blackhawk` @ `872de44560`) |

Wide layouts use a left rail, chat text is IBM Plex, and Kenney sounds play for chat, connect, send, and receive. New recovery phrases use 22 distinct words. Lockstep with iOS `3.2.06`, desktop `3.2.6`, Moonshine `3.2.6`, and lightwalletd `0.3.18`. Blackhawk stays `0.4.2`. The F-Droid recipe installs NDK `30.0.16248370` with `ndk:`.

## 3.2.05

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.2.05` |
| `WALLET_VERSION_CODE` | `30200805` |
| `Suggested git tag` | `v3.2.05` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30200805.txt` |
| Testnet LWD | `https://testnet.lightwalletd.com:443` pin `929013608829dd48731021e49e08c09dfe8dbfed1d9022a14d4548799b6b2ff2` |
| Blackhawk FFI pin | `0.4.2` (`third_party/blackhawk` @ `b447ce7`) |

Receive address stays empty when the wallet cannot read one, and saved retired ngrok endpoints migrate to testnet.lightwalletd.com. Lockstep with iOS `3.2.05`, desktop `3.2.5`, Moonshine `3.2.5`, and lightwalletd `0.3.17`. Blackhawk stays `0.4.2`. Default testnet server stays `testnet.lightwalletd.com`.

## 3.2.04

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.2.04` |
| `WALLET_VERSION_CODE` | `30200804` |
| `Suggested git tag` | `v3.2.04` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30200804.txt` |
| Testnet LWD | `https://testnet.lightwalletd.com:443` pin `929013608829dd48731021e49e08c09dfe8dbfed1d9022a14d4548799b6b2ff2` |
| Blackhawk FFI pin | `0.4.2` (`third_party/blackhawk` @ `b447ce7`) |

Lockstep with iOS `3.2.04`, desktop `3.2.4`, Moonshine `3.2.4`, lightwalletd `0.3.16`, and `blackhawk` `0.4.2`. Default testnet server stays `testnet.lightwalletd.com`.

## 3.2.03

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.2.03` |
| `WALLET_VERSION_CODE` | `30200803` |
| `Suggested git tag` | `v3.2.03` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30200803.txt` |
| Testnet LWD | `https://testnet.lightwalletd.com:443` pin `929013608829…` (previous ngrok pin for overlap) |
| Blackhawk FFI pin | `0.4.1` (`third_party/blackhawk` @ `6ed028b` + nested `third_party/darkfi`) |

Default testnet sync now uses **testnet.lightwalletd.com** (Mac Studio behind Cloudflare Tunnel). Update F-Droid `AntiFeatures` / recipe commit when tagging.

## 3.2.02

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.2.02` |
| `WALLET_VERSION_CODE` | `30200802` |
| `Suggested git tag` | `v3.2.02` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30200802.txt` |
| Blackhawk FFI pin | `0.4.1` (`third_party/blackhawk` @ `4ab305ac` + nested `third_party/darkfi`) |
| DarkFi pin | `b87318e80968ea071fbd3a56eb1ea17110252753` |
| nym-smolmix | `5f0dba82` |
| F-Droid NDK | `30.0.16248370` (`ANDROID_NDK_VERSION`) |

Upgrades opt-in UnifOMR to `unifomr-v2` (Param2 RLWE + raw-NTT detection key) with 2-RPC streaming Batch PIR while keeping padded compact-block trial decryption (`strict_omr_only = false`) default, optimizes compact-block sync by setting `omit_omr_clues = true` and aligning 1024-block trial windows, blocks `FetchPirBatchStream` over BLE mesh, dynamically displays active sync mode in Review & Send, and pins `blackhawk` `0.4.1` (wallet-only default feature with `darkirc` and `nym` enabled explicitly for Android). Lockstep with desktop `3.2.2`, Moonshine `3.2.2`, iOS `3.2.02`, and lightwalletd `0.3.16`.

## 3.2.01

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.2.01` |
| `WALLET_VERSION_CODE` | `30200801` |
| `Suggested git tag` | `v3.2.01` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30200801.txt` |
| Blackhawk FFI pin | `0.3.1` (`third_party/blackhawk` @ `cd8971c8` + nested `third_party/darkfi`) |
| DarkFi pin | `b87318e80968ea071fbd3a56eb1ea17110252753` |
| nym-smolmix | `5f0dba82` |
| F-Droid NDK | `30.0.16248370` (`ANDROID_NDK_VERSION`) |

Extracts the DarkFi FFI and UnifOMR core into standalone MIT `blackhawk` (`0.3.1`), adds optional Double Ratchet (`NHDR1:` / `&dr=1`) for Nighthawk DarkIRC contacts, a persistent Disable Direct Connections toggle under Settings -> Advanced, and a lightweight `FlowSyncWave` sync indicator. Lockstep with desktop 3.2.1, Moonshine 3.2.1, and lightwalletd 0.3.15 (iOS 3.01.24 pending 3.2.01).

## 3.01.23

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.01.23` |
| `WALLET_VERSION_CODE` | `30100823` |
| Suggested git tag | `v3.01.23` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30100823.txt` |
| DarkFi pin | `b87318e80968ea071fbd3a56eb1ea17110252753` |
| nym-smolmix | `5f0dba82` |
| F-Droid NDK | `30.0.16248370` (`ANDROID_NDK_VERSION`) |

Trial decryption stays the default sync. Experimental UnifOMR stays off unless the user turns it on. Mesh ready sessions are capped, and the handshake is documented as opportunistic encryption. Lockstep with iOS 3.01.23, desktop 3.1.23, Moonshine 3.1.23, and lightwalletd 0.3.15.

## 3.01.22

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.01.22` |
| `WALLET_VERSION_CODE` | `30100822` |
| Suggested git tag | `v3.01.22` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30100822.txt` |
| DarkFi pin | `b87318e80968ea071fbd3a56eb1ea17110252753` |
| nym-smolmix | `5f0dba82` |
| F-Droid NDK | `30.0.16248370` (`ANDROID_NDK_VERSION`) |

Store listing only. Wallet behavior matches 3.01.21. Trial decryption stays the default sync. Experimental UnifOMR stays off unless the user turns it on. iOS remains `3.01.21`, desktop and Moonshine remain `3.1.21`, and lightwalletd remains `0.3.14`.

## 3.01.21

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.01.21` |
| `WALLET_VERSION_CODE` | `30100821` |
| Suggested git tag | `v3.01.21` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30100821.txt` |
| DarkFi pin | `b87318e80968ea071fbd3a56eb1ea17110252753` (upstream P2P/TLS/SOCKS5 fixes + `6e61deb26` and `9d7ceaf77`) |
| nym-smolmix | `5f0dba82` |
| F-Droid NDK | `30.0.16248370` (`ANDROID_NDK_VERSION`) |

Same release number as iOS `3.01.21` (`30100821`), desktop `3.1.21`, Moonshine `3.1.21`, and lightwalletd `0.3.14`. Desktop and Moonshine use `3.1.21` because Cargo rejects a leading zero. Experimental UnifOMR stays off by default.

## 3.01.20

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.01.20` |
| `WALLET_VERSION_CODE` | `30100820` |
| Suggested git tag | `v3.01.20` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30100820.txt` |
| DarkFi pin | `1919419364a406b85a68411fa8ad80919b286113` (contains `6e61deb26` and `9d7ceaf77`) |
| nym-smolmix | `5f0dba82` |
| F-Droid NDK | `30.0.16248370` (`ANDROID_NDK_VERSION`) |

Same release number as iOS `3.01.20` (`30100820`), desktop `3.1.20`, Moonshine `3.1.20`, and lightwalletd `0.3.13`. Desktop and Moonshine use `3.1.20` because Cargo rejects a leading zero. Experimental UnifOMR stays off by default.

## 3.01.19

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.01.19` |
| `WALLET_VERSION_CODE` | `30100819` |
| Suggested git tag | `v3.01.19` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30100819.txt` |
| DarkFi pin | `1919419364a406b85a68411fa8ad80919b286113` (contains `6e61deb26` and `9d7ceaf77`) |
| nym-smolmix | `5f0dba82` |
| F-Droid NDK | `30.0.16248370` (`ANDROID_NDK_VERSION`) |

Same release number as iOS `3.01.18` (`30100818`), desktop `3.1.18`, and Moonshine `3.1.18`. Desktop and Moonshine use `3.1.18` because Cargo rejects a leading zero. Experimental UnifOMR stays off by default.

## 3.01.16

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.01.16` |
| `WALLET_VERSION_CODE` | `30100816` |
| Suggested git tag | `v3.01.16` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30100816.txt` |
| DarkFi pin | `6e61deb26f4c0064d15fd3da1a300456ea26ef37` (contains `9d7ceaf77`) |
| nym-smolmix | `5f0dba82` |
| F-Droid NDK | `30.0.16248370` (`ANDROID_NDK_VERSION`) |

## 3.01.15

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.01.15` |
| `WALLET_VERSION_CODE` | `30100815` |
| Suggested git tag | `v3.01.15` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30100815.txt` |
| DarkFi pin | `6e61deb26f4c0064d15fd3da1a300456ea26ef37` (contains `9d7ceaf77`) |
| nym-smolmix | `5f0dba82` |
| F-Droid NDK | `30.0.16248370` (`ANDROID_NDK_VERSION`) |
| F-Droid ABIs | `arm64-v8a`, `x86_64` |
| Rust toolchain | `1.99.1` (`cargo-ndk` 4.1.2) |

`FDROID_BUILD=1` refuses any other NDK, turns LTO off, and remaps machine paths so `libdarkfi_mobile_ffi.so` can match a second build. Fastlane what's new is `fastlane/metadata/android/en-US/changelogs/30100815.txt`. The reproducible comparison file is `nighthawk-testnet-3.01.15.apk` on the GitHub release `v3.01.15`, signed with the testnet upload key in `AllowedAPKSigningKeys`. That tag and asset are not published yet. Aligns with iOS 3.01.15, desktop 3.1.13, Moonshine 3.1.12, and lightwalletd 0.3.9.

## 3.01.14

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.01.14` |
| `WALLET_VERSION_CODE` | `30100814` |
| Suggested git tag | `v3.01.14` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30100814.txt` |
| DarkFi pin | `9d7ceaf77da7ccfd29ead3ba168fab284decd8c8` (`nighthawk-testnet`, Arti 0.48) |
| nym-smolmix | `5f0dba82` |

`FDROID_BUILD=1` sets `CARGO_PROFILE_RELEASE_LTO=off` and remaps machine paths so native `.so` rebuilds match. Aligns with iOS 3.01.14, desktop 3.1.12, Moonshine 3.1.11, and lightwalletd 0.3.8.

## 3.01.12

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.01.12` |
| `WALLET_VERSION_CODE` | `30100812` |
| Suggested git tag | `v3.01.12` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30100812.txt` |

`FDROID_BUILD=1` also sets `CARGO_PROFILE_RELEASE_LTO=off`. 3.01.11 still differed in `libdarkfi_mobile_ffi.so` between two buildserver runs while thin LTO was on.

## 3.01.11

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.01.11` |
| `WALLET_VERSION_CODE` | `30100811` |
| Suggested git tag | `v3.01.11` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30100811.txt` |
| DarkFi pin | `44ec78b6efbf1d3e797f99bffe95195994b2488d` (`nighthawk-testnet`, Arti 0.48) |

`FDROID_BUILD=1` compiles the native library with one codegen unit, no build id, and path remaps (`/buildroot`, `/cargo`, `/sysroot`, `/home`). F-Droid's build is unsigned. The APK linked from `Binaries` is that unsigned APK signed with the testnet upload key. `AllowedAPKSigningKeys` is the SHA-256 of that certificate.

## 3.01.10

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.01.10` |
| `WALLET_VERSION_CODE` | `30100810` |
| Suggested git tag | `v3.01.10` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30100810.txt` |
| DarkFi pin | `44ec78b6efbf1d3e797f99bffe95195994b2488d` (`nighthawk-testnet`, Arti 0.48) |

What's new for testers:

- Chat is the tab selected when you open the app.
- Aligns with iOS 3.01.10 and desktop 3.1.10. Moonshine 3.1.8 and lightwalletd 0.3.5 are unchanged.

## 3.01.09

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.01.09` |
| `WALLET_VERSION_CODE` | `30100809` |
| Suggested git tag | `v3.01.09` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30100809.txt` |
| DarkFi pin | `44ec78b6efbf1d3e797f99bffe95195994b2488d` (`nighthawk-testnet`, Arti 0.48) |

What's new for testers:

- Default sync trial-decrypts notes in parallel on several cores.
- A synced wallet says when lightwalletd has not reached darkfid recently.
- Experimental UnifOMR stays off unless you turn it on.
- Aligns with iOS 3.01.09, desktop 3.1.9, Moonshine 3.1.8, and lightwalletd 0.3.5.

## 3.01.07

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.01.07` |
| `WALLET_VERSION_CODE` | `30100807` |
| Suggested git tag | `v3.01.07` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30100807.txt` |

- Bottom nav: Chat → Wallet → DEX → **DAO** → Settings. DAO hub title inset matches DEX/Settings.
- Wallet hub chips: **Request → Receive → Send** (8dp FilterChip corners, teal money accent).
- Receive QR stacked above Scan at the standard screen margin (top = trailing).

## 3.01.05

- Default sync is padded trial decryption of Money notes, compact DAO calls, and auth-token events from `darkfi-lightwalletd` into the local UniFFI/`drk` wallet DB (not full-chain `darkfid` validation).
- Compact-block cache uses encrypted `NHC1` rows and deletes processed heights after scan.
- Aligned with Moonshine **3.1.5** and `darkfi-lightwalletd` **0.3.3**.

## 3.01.01

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.01.01` |
| `WALLET_VERSION_CODE` | `30100801` |
| Suggested git tag | `v3.01.01` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30100801.txt` |
| DarkFi pin | `f6ea803c8c37ee6f062255dff75512473bf97942` (`nighthawk-testnet`) |

What's new for testers:

- `#nighthawk` is the default plaintext public chat channel (first/selected).
- Unfolded Fold layouts open Wallet companion and Settings detail in the second pane.
- Splash and onboarding drop the redundant Nighthawk logo; chat Request/Pay are top-bar icons.

## 3.01.00

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.01.00` |
| `WALLET_VERSION_CODE` | `30100800` |
| Suggested git tag | `v3.01.00` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30100800.txt` |
| DarkFi pin | `8af61b3f03b47164b4e4e01fcdc84e2744cb8570` (`nighthawk-testnet`, Arti 0.48) |

What's new for testers:

- Default sync is padded trial decryption. Money notes, token mints, and compact DAO calls are found without a UnifOMR clue.
- Experimental UnifOMR stays in Advanced settings and is off unless you turn it on. It is not maintained until DarkFi mainnet contracts are live.
- Embedded Tor is Arti 0.48. Needs lightwalletd proto 2.1.0.

## 3.00.027

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.00.027` |
| `WALLET_VERSION_CODE` | `30001827` |
| Suggested git tag | `v3.00.027` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30001827.txt` |
| DarkFi pin | `8af61b3f03b47164b4e4e01fcdc84e2744cb8570` (`nighthawk-testnet`, Arti 0.47, upstream `0f985c7cf`) |

What's new for testers:

- Cyberpunk is the default theme whether the phone is in light or dark mode. The Void wallpaper is anchored at the top left and continues under the status bar and the navigation bar.
- Body text uses DejaVu Sans Mono. Titles stay Outfit, or Source Serif 4 on Paper.
- Nym keeps the mixnet tunnel up when one peer lookup fails, and wallet sync waits through the UnifOMR rate limit instead of stopping. Needs lightwalletd 0.3.1.

## 3.00.026

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.00.026` |
| `WALLET_VERSION_CODE` | `30001826` |
| Suggested git tag | `v3.00.026` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30001826.txt` |
| DarkFi pin | `8af61b3f03b47164b4e4e01fcdc84e2744cb8570` (`nighthawk-testnet`, Arti 0.47, upstream `0f985c7cf`) |

What's new for testers:

- Light and Paper drop the teal accent. Buttons, links, and progress use graphite on the existing grey surfaces.
- iOS titles use Outfit, body text uses Source Sans 3, Paper titles use Source Serif 4, and keys use IBM Plex Mono, matching Android and desktop.
- Sends can pay the fee from change inside the transaction, then fall back to another DRK coin.

## 3.00.025

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.00.025` |
| `WALLET_VERSION_CODE` | `30001825` |
| Suggested git tag | `v3.00.025` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30001825.txt` |
| DarkFi pin | `9934daaede8ebbb1a5cd6bff2d3b40e93b48f23e` (`nighthawk-testnet`, Arti 0.47) |

What's new for testers:

- Sync speed: snapshot checkpoints, padded commitment and nullifier ranges, one pooled UnifOMR detection key per session, compact output bodies, and a `SubscribeBlocks` ChainTip stream instead of fixed polling. Needs lightwalletd 0.3.0 (proto 2.0.0).
- The wallet opens without waiting for Nym or Tor. Birthday backfill and the fresh-wallet tip seed run once the tunnel is up, so nothing is dialed direct and a new wallet still starts at the tip.
- The sync light is green only while lightwalletd is connected over UnifOMR; it is orange while connecting, disconnected, or on the trial-decrypt fallback.
- DarkIRC shows the chat history stored on the device before peers connect.
- Tor is Arti 0.47 in both the FFI and the DarkFi pin. 3.00.023 and 3.00.024 were local test builds and were not tagged.

## 3.00.023

What's new for testers:

- Localnet UnifOMR sends with Moonshine and desktop completed (100/100 each way). Trial receive of clue-less payments stayed stable.
- `kvdb-overlay`, RandomX, and `rust-url` are fetched from GitLab, Codeberg, and GitHub. `git.dark.fi` returns HTTP 504, so a build that still clones those three repos from there hangs.
- Nearby mesh is unchanged: encrypted EventGraph hop only. Share-internet stays off.

Cargo git sources (also what the F-Droid `insteadOf` lines were papering over):

| Crate | Fetch |
|-------|--------|
| `kvdb-overlay` `accd2689f42e17d8db05294fbe9c3dac1ef307f4` | `https://gitlab.com/nighthawk24/kvdb-overlay` |
| RandomX `0e31d5a23983164a171276dea7bea94dc58ca8ed` | `https://codeberg.org/darkrenaissance/RandomX` |
| `rust-url` branch `v258` (`d1644eb`) | `https://github.com/darkrenaissance/rust-url` |

The recipe's RandomX `[patch]` key is the Codeberg URL. That matches `third_party/darkfi/Cargo.toml`, so the vendored RandomX path replaces the git source. DarkFi itself was the `nighthawk24/darkfi` pin (`0e87090e9`), not git.dark.fi master.

## 3.00.020

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.00.020` |
| `WALLET_VERSION_CODE` | `30001820` |
| Suggested git tag | `v3.00.020` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30001820.txt` |

What's new for testers:

- UniFOMR private block fetch now round-trips real blocks. Limbs are 2 bytes so they fit the encryption plaintext.
- A partial digest no longer stalls sync, and a reorg rewinds the scan cursor.
- Strict mode stays strict: one detection key, and a halt is not shown as synced.

## 3.00.019

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.00.019` |
| `WALLET_VERSION_CODE` | `30001819` |
| Suggested git tag | `v3.00.019` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30001819.txt` |

What's new for testers:

- Paper is the theme on a light system setting. Stealth remains the theme on a dark system setting. An explicit choice in Advanced still wins.
- Paper colors and type now apply across the wallet, not only Settings and Chat.

## 3.00.018

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.00.018` |
| `WALLET_VERSION_CODE` | `30001818` |
| Suggested git tag | `v3.00.018` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30001818.txt` |
| Local F-Droid APK | `bundle exec fastlane fdroid` → `assembleDarkfitestnetRelease` (unsigned) |
| DarkFi pin | `0e87090e9aa550d046c707b74ef5869269205f83` (`nighthawk-testnet`, Arti 0.45) |

What's new for testers:

- Darkirc and the rest of the DarkFi pin now include current dark.fi master. Tor stays on Arti 0.45.
- The 3.00.017 F-Droid review fixes remain: Android wallet file lock, license-only copy, screenshot blocking, and a local lightwalletd default.

## 3.00.017

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.00.017` |
| `WALLET_VERSION_CODE` | `30001817` |
| Suggested git tag | `v3.00.017` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30001817.txt` |
| Local F-Droid APK | `bundle exec fastlane fdroid` → `assembleDarkfitestnetRelease` (unsigned) |
| DarkFi pin | `94b140902e4b67ba141b35b63b602b819f0b0c6e` (`nighthawk-testnet`) |

What's new for testers:

- Wallet open no longer fails on Android when Rust's `File::try_lock` is unsupported (F-Droid's Rust 1.91). The vendored fjall falls back to `flock`.
- Welcome and about copy follow the MIT license only.
- Seed, restore, and backup screens set `FLAG_SECURE`.
- Default testnet sync uses testnet.lightwalletd.com; loopback and custom servers stay available in Settings.
- The store listing describes optional Bluetooth and nearby Wi-Fi mesh permissions.

## 3.00.016

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.00.016` |
| `WALLET_VERSION_CODE` | `30001816` |
| Suggested git tag | `v3.00.016` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30001816.txt` |
| Local F-Droid APK | `bundle exec fastlane fdroid` → `assembleDarkfitestnetRelease` (unsigned) |
| DarkFi pin | `94b140902e4b67ba141b35b63b602b819f0b0c6e` (`nighthawk-testnet`) |

What's new for testers:

- Strict UniFOMR is the default. Turn it off in settings to trial-decrypt payments that have no clue.
- PIR limb fetches are rounded up so the matched payload size is not visible from the request count.
- Gradle 9.9.0 and Android Gradle Plugin 9.5.1. kvdb-overlay is pinned because its latest git HEAD no longer builds with this DarkFi tree.

## 3.00.015

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.00.015` |
| `WALLET_VERSION_CODE` | `30001815` |
| Suggested git tag | `v3.00.015` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30001815.txt` |
| Local F-Droid APK | `bundle exec fastlane fdroid` → `assembleDarkfitestnetRelease` (unsigned) |
| DarkFi pin | `f0978c22242267b5684e6b8334cdf063652d2b37` (`nighthawk-testnet`) |

What's new for testers:

- Fable 5.1 follow-ups: DarkFi mnemonic seed-prefix validation, tx direction from net atomic, chat `isOutgoing` from FFI (Android UI no longer nick-spoofs).
- Payment memo/recipient meta encrypted at rest; broadcast failures clear pending sent markers.

## 3.00.014

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.00.014` |
| `WALLET_VERSION_CODE` | `30001814` |
| Suggested git tag | `v3.00.014` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30001814.txt` |
| Local F-Droid APK | `bundle exec fastlane fdroid` → `assembleDarkfitestnetRelease` (unsigned) |
| DarkFi pin | `f0978c22242267b5684e6b8334cdf063652d2b37` (`nighthawk-testnet`) |

What's new for testers:

- DarkFi pin includes public `Drk::scan_block`, `scan_blocks` without `progress_pub`, and darkfid sync hardening.
- Native FFI 0.2.1 (tower 0.5). Lightwalletd proto comments match tip-only checkpoints.

After tagging, update the fdroiddata recipe only if the checkout branch / submodule SHAs changed. `UpdateCheckData` on `gradle.properties` should pick up `30001814` automatically.

## 3.00.013

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.00.013` |
| `WALLET_VERSION_CODE` | `30001813` |
| Suggested git tag | `v3.00.013` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30001813.txt` |
| Local F-Droid APK | `bundle exec fastlane fdroid` → `assembleDarkfitestnetRelease` (unsigned) |

What's new for testers:

- Request, Receive, and Send live on the Wallet tab (Transfer hub removed).
- Fourth tab is DEX (coming soon). DAO Hub stays in Settings; Top-up moved there.
- Tab bar hides on send/receive/request. Send stays enabled unless sync failed.

After tagging, update the fdroiddata recipe only if the checkout branch / submodule SHAs changed. `UpdateCheckData` on `gradle.properties` should pick up `30001813` automatically.

## 3.00.012

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.00.012` |
| `WALLET_VERSION_CODE` | `30001812` |
| Suggested git tag | `v3.00.012` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30001812.txt` |
| Local F-Droid APK | `bundle exec fastlane fdroid` → `assembleDarkfitestnetRelease` (unsigned) |

What's new for testers:

- Transaction details open the real DarkFi explorer (`/tx/{id}` for testnet or mainnet).
- In-process Arti SOCKS for chat and wallet (Guardian tor-android removed).
- Gated `fud://` offers: opt-in, Tor or mesh only, never auto-download.
- Rust panic fence at chat/mesh/Arti FFI so a daemon crash cannot abort the wallet.

After tagging, update the fdroiddata recipe only if the checkout branch / submodule SHAs changed. `UpdateCheckData` on `gradle.properties` should pick up `30001812` automatically.

## 3.00.010

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.00.010` |
| `WALLET_VERSION_CODE` | `30001810` |
| Suggested git tag | `v3.00.010` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30001810.txt` |
| Local F-Droid APK | `bundle exec fastlane fdroid` → `assembleDarkfitestnetRelease` (unsigned) |

What's new for testers:

- Encrypted nearby DarkIRC EventGraph hop over BLE (Noise per neighbor; share-internet off).
- Chat remains in-process UniFFI; DMs must be saltbox.
- Native `arm64-v8a` FFI includes mesh neighbor C ABI.

After tagging, update the fdroiddata recipe only if the checkout branch / submodule SHAs changed. `UpdateCheckData` on `gradle.properties` should pick up `30001810` automatically.

## 3.00.009

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.00.009` |
| `WALLET_VERSION_CODE` | `30001809` |
| Suggested git tag | `v3.00.009` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30001809.txt` |
| Local F-Droid APK | `bundle exec fastlane fdroid` → `assembleDarkfitestnetRelease` (unsigned) |

What's new for testers:

- Native wallet open waits for `DarkfiWalletHandle` before wipe/retry (Fjall lock).
- Chat HUD/readability; swipe-to-reveal DRK on home.
- In-process UniFFI DarkIRC; optional encrypted BLE EventGraph hop (share-internet off).
- Package ABIs: arm64-v8a, armeabi-v7a, x86, x86_64 (drop JNA armeabi/mips).
- Explorer: https://explorer.testnet.dark.fi

After tagging, update the fdroiddata recipe only if the checkout branch / submodule SHAs changed. `UpdateCheckData` on `gradle.properties` should pick up `30001809` automatically.

## 3.00.008

| Field | Value |
|-------|--------|
| `WALLET_VERSION_NAME` | `3.00.008` |
| `WALLET_VERSION_CODE` | `30001808` |
| Suggested git tag | `v3.00.008` |
| Fastlane changelog | `fastlane/metadata/android/en-US/changelogs/30001808.txt` |

What's new for testers:

- Recover native Fjall `Locked` on wallet open: wait for the live `DarkfiWalletHandle` (and in-flight FFI) before wipe/retry.
- Chat HUD outbound peer slots + nick/link/encrypted readability; no fake Disconnected after turso wipe.
- Wallet home swipe-to-reveal DRK (extra tokens as later pager pages); no pinned zero DRK Tokens row.
- Instant restore from lightwalletd `GetCheckpointSnapshot` (blake3 integrity; birthday-safe).
- Scan ranges never trial-decrypt below wallet birthday.
- Proto lockstep: client and lightwalletd speak `proto_version` **1.x.x**.

After tagging, update the fdroiddata recipe only if the checkout branch / submodule SHAs changed. `UpdateCheckData` on `gradle.properties` should pick up `30001808` automatically.

## Upstream MR

Recipe lives in [fdroid/fdroiddata](https://gitlab.com/fdroid/fdroiddata) as
`metadata/com.nighthawkwallet.android.testnet.yml` (fork: `nighthawk24/fdroiddata`).

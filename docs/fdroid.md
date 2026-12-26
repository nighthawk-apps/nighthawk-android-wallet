# F-Droid (DarkFi testnet edition)

## Package identity

| Field | DarkFi **testnet** edition |
|-------|----------------------------|
| Application id | **`com.nighthawkwallet.android.testnet`** |
| Gradle flavor | **`darkfitestnet`** |
| Version props | **`WALLET_VERSION_*`** |
| F-Droid metadata | **`metadata/com.nighthawkwallet.android.testnet.yml`** |
| Native ABIs | **64-bit only (`arm64-v8a`, `x86_64`), NDK `30.0.16248370`** (Play 64-bit / 16 KB alignment & F-Droid APK size) |
| Default server | `https://testnet.lightwalletd.com:443`, pinned to the leaf certificate `929013608829dd48731021e49e08c09dfe8dbfed1d9022a14d4548799b6b2ff2` |

This is a **testnet** listing. No Firebase, Crashlytics or other analytics SDK is in any build.
A future mainnet F-Droid app would use `com.nighthawkwallet.android` / `darkfimainnet`.

## Local unsigned APK (same task F-Droid runs)

```bash
git submodule update --init --recursive
./scripts/vendor-darkfi.sh
./scripts/build-darkfi-mobile-ffi-android.sh
bundle exec fastlane fdroid
# → assembleDarkfitestnetRelease (unsigned)
```

F-Droid clones this repo with `submodules: true` (Blackhawk, DarkFi and RandomX). Bump a
submodule, commit the gitlink, and tag a new `WALLET_VERSION_*` — no fdroiddata
srclib SHA edit.

## Releasing a version

1. Bump `WALLET_VERSION_NAME` / `WALLET_VERSION_CODE` in `gradle.properties`.
2. Add Fastlane changelog `fastlane/metadata/android/en-US/changelogs/<WALLET_VERSION_CODE>.txt` (F-Droid What's New).
3. Push the tag `v<WALLET_VERSION_NAME>` on the `nighthawk-dark` commit that F-Droid should build.
4. Upload the signed `nighthawk-testnet-<WALLET_VERSION_NAME>.apk` to the GitHub release, for people who do not use F-Droid.
5. Point `commit`, `versionName` and `versionCode` in the recipe at the tag.
6. F-Droid `UpdateCheckMode: Tags` + `UpdateCheckData` on `WALLET_VERSION_*` picks up the tag.

Tagging alone does **not** run this repo’s GitHub `Deploy` workflow (that is branch/`workflow_dispatch` + Play secrets). F-Droid’s scanner is separate.

## Current version

| Field | Value |
|---|---|
| `WALLET_VERSION_NAME` | `3.3.05` |
| `WALLET_VERSION_CODE` | `30300805` |
| Git tag | `v3.3.05` |
| What's New | `fastlane/metadata/android/en-US/changelogs/30300805.txt` |
| Blackhawk on this branch | `0.4.11` plus the fixes of 2026-12-25 (`third_party/blackhawk` at `1f6674da24fea81670daf33f63000be7fa42620a`), DarkFi `5d4ee050f` |

F-Droid builds the tag, and the tag pins its own Blackhawk commit. Between releases this branch can be ahead of it.

Update this table with every version and every Blackhawk update. Earlier versions are in the [changelog](https://nighthawkwallet.com/changelog/) and in the git history of this file.

## Build notes

- The recipe uses NDK `30.0.16248370`, Rust `1.99.1` and `cargo-ndk` `4.1.2`. `FDROID_BUILD=1` makes the build script refuse any other NDK and skips regenerating the Kotlin bindings.
- The ABIs are `arm64-v8a` and `x86_64`.
- The proofs in `docs/upstream/event_graph_proofs/` and the RandomX lock file in `docs/upstream/` exist for this build. Do not remove them.
- F-Droid signs its own build. Two builds of the same commit still differ in the exception tables of `libblackhawk.so`, so a developer-signed reproducible APK is not possible yet. `diffoscope` shows the difference.
- The F-Droid and GitHub APKs therefore have different signatures. Switching between them means uninstalling, so back up the 22 words first.
- What's New texts must stay under 500 characters.

## Recipe

`metadata/com.nighthawkwallet.android.testnet.yml` in [fdroid/fdroiddata](https://gitlab.com/fdroid/fdroiddata), prepared on the fork [`nighthawk24/fdroiddata`](https://gitlab.com/nighthawk24/fdroiddata), branch `nighthawk-darkfi-wallet`.

# Documentation

Index for the Nighthawk Android wallet. The version, pins and defaults are in the [README](../README.md) and in [VERSION_LOCKSTEP.md](VERSION_LOCKSTEP.md); `scripts/check-docs.py` compares them with the code in CI.

## Using and understanding the app

| Document | What it covers |
|---|---|
| [app-features.md](app-features.md) | What the app can do, and what it cannot do yet |
| [readme-extended.md](readme-extended.md) | Privacy design, native builds, TLS pinning, sync modes, call privacy, known issues |
| [security-threat-model.md](security-threat-model.md) | What is protected, how, and what is left |
| [nighthawk-mesh.md](nighthawk-mesh.md) | Encrypted DarkIRC over Bluetooth |
| [nym-and-tor.md](nym-and-tor.md) | How traffic goes through Nym, Tor or a direct connection, and why mobile defaults to Nym while Desktop defaults to Tor |
| [UnifOMR v4 spec](https://github.com/nighthawk-apps/darkfi-lightwalletd/blob/main/docs/unifomr-v4.md) | Opt-in private detection (kept with the server) |

## Code

| Document | What it covers |
|---|---|
| [Architecture.md](Architecture.md) | Gradle modules, entry points, storage, notifications |
| [darkfi-integration.md](darkfi-integration.md) | Kotlin SDK, UniFFI, Blackhawk, endpoints, DarkFi pin |
| [`darkfi-android-sdk`](../darkfi-android-sdk/README.md) | Wallet, DAO, token and chat calls |
| [cache-encryption.md](cache-encryption.md) | Wallet database and block cache at rest |
| [darkfid-embedded-android.md](darkfid-embedded-android.md) | The optional full-node binary (not used by the app) |
| [nighthawk_ui_tokens.md](nighthawk_ui_tokens.md) | Shared layout and colour rules with iOS |
| [upstream/](upstream/README.md) | DarkFi pin and how to move it |

## Building and releasing

| Document | What it covers |
|---|---|
| [Setup.md](Setup.md) | IDE, NDK, Gradle properties, emulators |
| [CI.md](CI.md) | GitHub workflows |
| [Deployment.md](Deployment.md) | Signing and Google Play |
| [fdroid.md](fdroid.md) | F-Droid testnet build |
| [Build integrity.md](Build%20integrity.md) | Dependency locking and verification |
| [Third party licenses.md](Third%20party%20licenses.md) | Fonts, DarkFi (AGPL) and the in-app licence list |

## Testing

| Document | What it covers |
|---|---|
| [testing/Testing.md](testing/Testing.md) | Automated tests, coverage, benchmarks |
| [testing/emulator-instrumented-tests.md](testing/emulator-instrumented-tests.md) | Device and emulator tests |
| [testing/manual_testing](testing/manual_testing) | Manual test scripts |
| [testnet-connection.md](testnet-connection.md) | Connecting to the public testnet or your own server |
| [darkirc-testing.md](darkirc-testing.md) | DarkIRC tests post only in `#random` |
| [e2e-device-matrix.md](e2e-device-matrix.md) | Real-phone runs against the DarkFi app |

## Contributing

[CONTRIBUTING.md](../CONTRIBUTING.md) · [CODE_REVIEW_GUIDELINES.md](../CODE_REVIEW_GUIDELINES.md) · [AI_INSTRUCTIONS.md](../AI_INSTRUCTIONS.md) · [CONTRIBUTING_AI.md](../CONTRIBUTING_AI.md) · [SECURITY.md](../SECURITY.md)

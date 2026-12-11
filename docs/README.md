# Documentation

Index for the Nighthawk Android DarkFi wallet.

## Architecture & integration

| Document | Description |
|----------|-------------|
| [Architecture.md](Architecture.md) | Gradle modules, UI, UniFFI |
| [darkfi-integration.md](darkfi-integration.md) | Layers, UniFFI 0.32, endpoints, upstream pin |
| [nighthawk-mesh.md](nighthawk-mesh.md) | Encrypted EventGraph hop over BLE (share-internet off) |
| [android-darkirc-chat.md](android-darkirc-chat.md) | **Legacy** IRC / desktop reverse-port (not the Chat tab default) |
| [darkirc-embedded-android.md](darkirc-embedded-android.md) | Optional AGPL `darkirc_exec` packaging |
| [darkfi-chat-upstream.md](darkfi-chat-upstream.md) | Parity notes vs upstream `bin/darkirc` / `bin/app` |
| [tor-embedded-android.md](tor-embedded-android.md) | In-process Arti SOCKS |
| [darkfid-embedded-android.md](darkfid-embedded-android.md) | Optional `darkfid_exec` |

## Features & planning

| Document | Description |
|----------|-------------|
| [app-features.md](app-features.md) | Feature catalog |
| [implementation-plan.md](implementation-plan.md) | P0–P4 |
| [pending-features.md](pending-features.md) | Short backlog |
| [dm-implementation-plan.md](dm-implementation-plan.md) | DM history (shipped via UniFFI) |
| [dao-implementation-plan.md](dao-implementation-plan.md) | DAO hub |
| [wallet-roadmap.md](wallet-roadmap.md) | Embedded `drk` direction |
| [drk-native-implementation.md](drk-native-implementation.md) | UniFFI wallet mapping |

## Sync / UnifOMR / ops

| Document | Description |
|----------|-------------|
| [instant-sync-strategy.md](instant-sync-strategy.md) | Instant sync |
| [unifomr_mvp_limits.md](unifomr_mvp_limits.md) | UnifOMR limits |
| [verification-checklist.md](verification-checklist.md) | UnifOMR + mesh rebuild ticks |
| [e2e-device-matrix.md](e2e-device-matrix.md) | Phones for Nighthawk ↔ DarkFi app messaging and DRK send/receive |
| [alpha-testnet-connection.md](alpha-testnet-connection.md) | Testnet operators |
| [darkfi-mainnet-android.md](darkfi-mainnet-android.md) | Mainnet runbook |
| [fdroid.md](fdroid.md) | F-Droid testnet edition |
| [Setup.md](Setup.md) | IDE, NDK, emulators |
| [upstream/](upstream/) | DarkFi pin (`44ec78b6ef…`) & [VERSION_LOCKSTEP.md](VERSION_LOCKSTEP.md) |

## Security

| Document | Description |
|----------|-------------|
| [security-threat-model.md](security-threat-model.md) | Assets, mesh BLE ciphertext |
| [security-audit.md](security-audit.md) | Audit notes |
| [cache-encryption.md](cache-encryption.md) | Cache at rest |

## Testing

| Document | Description |
|----------|-------------|
| [darkirc-testing.md](darkirc-testing.md) | DarkIRC tests post only in `#random` |
| [testing/emulator-instrumented-tests.md](testing/emulator-instrumented-tests.md) | Emulator instrumented tests and chat smoke |

## Root

| Document | Description |
|----------|-------------|
| [README.md](../README.md) | Overview, **3.01.12**, toolchain. Trial-decrypt sync, Nym default, Chat opens first |

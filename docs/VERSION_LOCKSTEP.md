# Versions across the Nighthawk repositories

These are the versions of 2026-12-31. Every repository builds against the same DarkFi commit and the same gRPC protocol, so they move together.

| Component | Version | Default network | Default testnet server |
|---|---|---|---|
| Android (`nighthawk-android-wallet`) | `3.5.01` (`30500801`) | Nym | `https://testnet.lightwalletd.com:443` |
| iOS (`nighthawk-ios-wallet`) | `3.5.01` (`30500801`) | Nym | `https://testnet.lightwalletd.com` |
| Desktop (`nighthawk-desktop`) | `3.5.1` | Tor | `https://testnet.lightwalletd.com` |
| Moonshine | `3.5.1` | Tor | `https://testnet.lightwalletd.com` |
| `darkfi-lightwalletd` | `0.3.29` | – | serves the wallets |
| `blackhawk` | `0.4.15` | – | shared library for Android, iOS and desktop |

| Shared pin | Value |
|---|---|
| DarkFi | `5d4ee050f62d6f4c36c4e0c87b09f7371fe04abd` (`nighthawk24/darkfi`, branch `nighthawk-testnet`) |
| gRPC protocol | `4.0.0` (three byte-identical copies of `lightwallet.proto`) |
| Arti | `0.49` |
| UniFFI | `0.33.0` |
| Nym (`nym-smolmix`) | 2.0.0 at `5f0dba82d7a4c3d32fb21f78a0e3ddb6320b4ae8` |
| TLS leaf SHA-256 of `testnet.lightwalletd.com` | `83d425ec954124cfc9e52e4d81068f63a696c817e591cae7361ef8d07f3513b1` (certificate expires 2027-04-01, 21:24 WITA) |

## Rules

1. Android, iOS and desktop link Blackhawk. Release Blackhawk first, then point the clients at its tag.
2. Android and iOS default to Nym, desktop and Moonshine to Tor. No client falls back to a direct connection on its own when **Disable Direct Connection** is on.
3. Trial decryption is the default sync everywhere. UnifOMR v4 is opt-in.
4. A send is shown as broadcast only after lightwalletd confirms the transaction is in its mempool.
5. A certificate change on the public server needs a release of every client before the old certificate goes away.
6. `3.3.03` and older cannot call `3.3.04`: the call messages changed to `NHCALL2`.

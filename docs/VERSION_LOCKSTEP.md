# Versions across the Nighthawk repositories

Mobile apps, Moonshine and lightwalletd were released on 2026-12-22, desktop and Blackhawk on 2026-12-23. Every repository builds against the same DarkFi commit and the same gRPC protocol, so they move together.

| Component | Version | Default network | Default testnet server |
|---|---|---|---|
| Android (`nighthawk-android-wallet`) | `3.3.04` (`30300804`) | Nym | `https://testnet.lightwalletd.com:443` |
| iOS (`nighthawk-ios-wallet`) | `3.3.04` (`30300804`) | Nym | `https://testnet.lightwalletd.com` |
| Desktop (`nighthawk-desktop`) | `3.3.5` | Tor | `https://testnet.lightwalletd.com` |
| Moonshine | `3.3.4` | Tor | `https://testnet.lightwalletd.com` |
| `darkfi-lightwalletd` | `0.3.24` | – | serves the wallets |
| `blackhawk` | `0.4.10` | – | shared library for Android, iOS and desktop |

| Shared pin | Value |
|---|---|
| DarkFi | `5d4ee050f62d6f4c36c4e0c87b09f7371fe04abd` (`nighthawk24/darkfi`, branch `nighthawk-testnet`) |
| gRPC protocol | `3.0.0` (three byte-identical copies of `lightwallet.proto`) |
| Arti | `0.49` |
| UniFFI | `0.33.0` |
| Nym (`nym-smolmix`) | 2.0.0 at `5f0dba82d7a4c3d32fb21f78a0e3ddb6320b4ae8` |
| TLS leaf SHA-256 of `testnet.lightwalletd.com` | `929013608829dd48731021e49e08c09dfe8dbfed1d9022a14d4548799b6b2ff2` (certificate expires 2027-02-01) |

## Rules

1. Android, iOS and desktop link Blackhawk. Release Blackhawk first, then point the clients at its tag.
2. Android and iOS default to Nym, desktop and Moonshine to Tor. No client falls back to a direct connection on its own when **Disable Direct Connection** is on.
3. Trial decryption is the default sync everywhere. UnifOMR v3 is opt-in.
4. A send is shown as broadcast only after lightwalletd confirms the transaction is in its mempool.
5. A certificate change on the public server needs a release of every client before the old certificate goes away.
6. `3.3.03` and older cannot call `3.3.04`: the call messages changed to `NHCALL2`.

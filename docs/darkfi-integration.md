# How the app connects to DarkFi

```
app, ui-lib            Compose screens and view models
    │
darkfi-android-sdk     Kotlin: wallet session, chat, calls, mesh, Nym and Tor
    │  UniFFI + JNA                    │  UniFFI + JNA
libblackhawk.so                    libblackhawk_rtc.so
    │  wallet (drk), sync, DAO,        voice and video
    │  DarkIRC, mesh, Nym, Arti
    ▼
darkfi-lightwalletd ── darkfid ── DarkFi network        DarkIRC peers
```

Both native libraries come from [Blackhawk](https://github.com/nighthawk-apps/blackhawk), pinned as the `third_party/blackhawk` submodule. iOS and desktop use the same code. The wallet itself is DarkFi's own `drk` library, linked into Blackhawk; keys, coin selection and proofs stay on the phone.

## `darkfi-android-sdk`

| Area | Main classes |
|---|---|
| Session | `DarkfiWalletCoordinator` watches the stored `PersistableDarkfiWallet` and publishes the current `DarkfiSynchronizer` |
| Wallet, DAO, tokens | `NativeDarkfiSynchronizer` calls the native library. Without `libblackhawk.so`, `DarkfiSynchronizerFactory` returns `StubDarkfiSynchronizer`, which shows the UI and refuses to send |
| Recovery phrase | `DarkfiSeedPhrase` over `generate_darkfi_mnemonic` and `validate_darkfi_mnemonic` (22 words) |
| Chat | `DarkfiChatController` starts DarkIRC with `start_darkirc` and receives messages through a callback. `DarkircDaemonService` keeps the process alive while chat is connected |
| Calls | `chat/call/` with `NhCallCoordinator`, `NhCallSession` and `NhRtcMediaBridge` |
| Mesh | `mesh/` over the C functions `nh_mesh_*`. See [nighthawk-mesh.md](nighthawk-mesh.md) |
| Network route | `net/`, `nym/`, `tor/`. See [nym-and-tor.md](nym-and-tor.md) |

Screens call `DarkfiMobileFfiApi` or the synchronizer, not the generated UniFFI file, so that a change in the native API stays in one place.

### Chat connection states

`DarkfiChatConnectionState` is what the interface shows. It says connected only when DarkIRC has peers and a synced event graph, not merely when the network works.

| State | Meaning |
|---|---|
| `Disconnected` | Chat is off or stopped |
| `Connecting` | Starting, looking for peers, or syncing the event graph |
| `ConnectedViaNym`, `ConnectedViaTor`, `ConnectedDirect` | Connected, over the route in the name |
| `Degraded` | Chat state only (wallet `DarkfiSyncStatus` has no `Degraded`; UnifOMR v4 halts report `Error`) |
| `Error` | Failed; Retry starts again |

## Native libraries

| Item | Value |
|---|---|
| UniFFI | `0.33.0`, Kotlin package `com.nighthawkapps.lib.uniffi.blackhawk` |
| Definition | `third_party/blackhawk/crates/blackhawk/src/blackhawk.udl` |
| ABIs | `arm64-v8a`, `x86_64` |
| Build | `./scripts/build-darkfi-mobile-ffi-android.sh` and `./scripts/build-blackhawk-rtc-android.sh` |

Gradle packages the libraries but does not build them. After a change to a `.udl` file, run the scripts without `SKIP_UNIFFI_BINDGEN=1` and commit the regenerated `blackhawk.kt` or `blackhawk_rtc.kt`. A binding that does not match its library fails with `UniFFI API checksum mismatch` when the app starts.

## Endpoints

The wallet talks only to a [`darkfi-lightwalletd`](https://github.com/nighthawk-apps/darkfi-lightwalletd) server over gRPC. It never talks to `darkfid`.

| Edition | Default |
|---|---|
| Testnet | `https://testnet.lightwalletd.com:443`, with a pinned certificate |
| Mainnet flavor | `http://127.0.0.1:9067` |

Change it in Settings → Network → Server. The port must be `443`, `9067` or `9068`. When it syncs, the app checks the network name that the server reports, so a testnet server does not work in the mainnet edition or the other way round. Remote servers need `https://` and a pin; only loopback may go without. See [testnet-connection.md](testnet-connection.md).

`DarkfidJsonRpc`, `DarkfidLineJsonRpcCaller` and the port constants in `DarkfiEndpoint` belong to the [optional embedded node](darkfid-embedded-android.md), which the app does not use.

## The DarkFi pin

All Nighthawk repositories build against one commit of [`nighthawk24/darkfi`](https://github.com/nighthawk24/darkfi) (`nighthawk-testnet`, which is DarkFi `master` plus a few portability fixes). Line 1 of [`upstream/darkfi-revision.txt`](upstream/darkfi-revision.txt) is that commit. [upstream/README.md](upstream/README.md) explains how to move it.

Two unit tests compare the Kotlin constants with DarkFi's own configuration: `DarkfidJsonRpcUpstreamParityTest` for RPC names and `DarkfiChatDefaultsUpstreamParityTest` for channels and seeds.

## Limits

- Without `libblackhawk.so` for the phone's ABI, the app starts but cannot sync, send or chat.
- Fiat prices depend on a public API and may be unavailable.
- Mesh carries chat only. It does not share an internet connection.

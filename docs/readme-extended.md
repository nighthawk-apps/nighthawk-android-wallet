# Nighthawk Android — Extended Documentation

Detailed privacy architecture, prerequisites, native build options, Chat & Mesh tables, TLS pinning, sync/OMR matrices, verification commands, known issues, and disclaimers that do not fit in the [`README.md`](../README.md).

## Privacy architecture

- **Shielded-only ZK base layer (DarkFi Halo2):** Every transfer, custom token mint/send, and DAO governance action is shielded inside Halo2 zero-knowledge proofs against the global Merkle tree. Unlike Zcash, there are no transparent `t-addr` pools, no multi-pool value splits, and no TEX-style forced deshielding; unlike Monero (pre-FCMP++), anonymity sets are not limited to finite decoy ring signatures; unlike Namada/Penumbra/Pirate Chain, full-stack privacy extends seamlessly from shielded assets and DAOs into native P2P chat.
- **Network privacy on by default:** Routes wallet sync, broadcast, DarkIRC chat, and SPKI-pinned fiat quotes over the **Nym mixnet** by default, with atomic switching to embedded **Arti (Tor)** and a persistent **Settings → Advanced → Disable Direct Connection** lock. Direct clearnet fallback is blocked for fiat quotes; zero telemetry SDKs exist in any build.
- **Private light-client sync:** Production sync uses padded trial decryption over Nym/Tor. Opt-in **UnifOMR v4 (`unifomr-v4`, Param2 + Compact PIR)** is designed for busy chains: it uses aligned 1,024/2,048/4,096-block windows, uploads ~31.1 MiB of session keys daily (so quiet chains cost more total traffic than normal sync), returns up to 20 matches per window with an observable pause on overflow, and uses a temporary 512-entry full-snapshot clue-key directory plus direct Double Ratchet clue-key sharing for verified `"omr4"` contacts. DarkFi payments are not post-quantum.
- **Encrypted P2P chat & BLE mesh:** In-process DarkIRC over Nym or Tor `.onion` seeds with `ChaChaBox` DMs upgraded automatically for Nighthawk contacts via a wallet-level **Double Ratchet (`NHDR1:`)**, plus offline BLE EventGraph gossip with optional peer static-key pinning.

## Nighthawk ID and calls (privacy)

**Calls are experimental.** They work between Android and iOS on 3.3.04 or newer, and need a TURN relay that you enter yourself. Tests on two phones cover the call set-up, the safety code and hanging up; sound and picture depend on the relay and the network in between.

**Nighthawk ID (`nhid1…`) is a stable chat name, not a spend key and not a hidden tracker.**

- It is derived from the 22-word seed in its own domain (`nighthawk-nhid-root-v1`). Spend keys use a different domain. Knowing `nhid1…` does not let someone spend, and it does not show a balance.
- The same seed produces the same ID on another phone. A seed backup is also a backup of the chat identity. Chat stores the derived root, not the 22 words.
- The signed contact card carries the ID, the DM public key, an epoch, capabilities, an optional nickname, and a signature. It does not carry a `drk:` address. Payments stay as fresh invoices inside the DM.
- There is no Nighthawk directory that looks the ID up. It becomes recognizable only after you share it. Everyone you give it to can later tell it is the same person, and they can compare notes. Publishing it next to a real name makes it a public handle.
- Nym or Tor still hides the network path. The ID does not hide that you use DarkIRC.

**Voice and video are not a Nighthawk account server.**

- Setup is a short `NHCALL2` message inside the encrypted DarkIRC direct message (who is calling, audio or video, and the fingerprints behind the safety code). Both sides fix their share of the safety code before they see the other's, so nobody in the middle can try codes until one matches. Versions before `NHCALL2` cannot call these.
- Sound and picture are encrypted on the two phones (DTLS, then SRTP). Voice is Opus. Video is H.264.
- The default path sends those encrypted packets through a **TURN relay**. The other phone does not see your IP. The relay sees IP addresses, packet sizes, and timing. It does not get the call keys.
- Direct phone-to-phone media is opt-in. That path shows your IP to the peer. Google STUN/TURN hosts are rejected.
- Set the relay in **Settings → Network → Call relay (TURN)**, one address per line with the username and password in it, for example `turns:user:password@turn.example.com:443?transport=tcp`. A plain `turn:` server is used for direct calls. A `turns:` server is used when **Route call relay through Nym/Tor** is on further down the same screen, or when **Disable direct connections** is on in **Settings → Advanced**. No relay is built in, so calls cannot connect until one is set.
- The lock-screen call notification uses a generic title. The peer name stays off the lock screen.

### Who sees your IP during a call, including unanswered calls

**Default (TURN relay only):** the contact never gets your IP, whether or not the call is picked up.

- The `NHCALL2` offer carries no addresses. It holds only the call ID, the time, the ICE login values, the DTLS fingerprint, the commitment to the safety code, and the audio/video flag.
- In relay-only mode the phone never creates a candidate for its own address. The only candidate it sends is the relay address the TURN server gives it: the TURN server's IP and port, not yours.
- **Caller:** the relay candidate goes out with the offer, before the other phone is answered. The contact learns only which TURN server you use.
- **Callee:** nothing is sent back while the phone rings. Candidates go out only after you accept.
- Incoming direct-address candidates are rejected under this policy.

**If direct P2P is turned on** (off by default, and always off when direct connections are disabled):

- The **caller's** own address goes out with the offer, so the contact gets it even if they never pick up. It is the phone's current network address: usually a private LAN address on Wi-Fi, and on mobile data whatever the carrier assigned, which can be a public IP.
- The **callee's** address is still held back until they accept.
- One side turning the option on is enough to expose that side's address.

**The TURN server operator** sees each phone's real IP, starting before the call is answered. The caller's phone contacts its TURN server as soon as it dials. The ringing phone sets up the call engine for the incoming offer and contacts its own TURN server right away. This exposure is to whoever runs the TURN server, not to the contact.

## Repository layout & prerequisites

```text
parent/
  blackhawk/                 # optional sibling checkout (also pinned at third_party/blackhawk)
  darkfi-lightwalletd/       # gRPC lightwalletd
  nighthawk-android-wallet/  # this repo (submodules: third_party/{darkfi,RandomX,blackhawk})
  nighthawk-ios-wallet/
  nighthawk-desktop/
  moonshine/
```

| Requirement | Notes |
|---|---|
| **JDK 17+** | e.g. Homebrew OpenJDK 17 (`export JAVA_HOME=...`) |
| **Android SDK & NDK** | NDK **`30.0.16248370`** (`ANDROID_NDK_VERSION` in `gradle.properties`) |
| **Rust + targets** | `rustup target add aarch64-linux-android x86_64-linux-android` |
| **`cargo-ndk`** | Pin `4.1.2` (F-Droid); searched in both `$CARGO_HOME/bin` and `~/.cargo/bin` |
| **Submodules** | `git clone --recurse-submodules` or `./scripts/vendor-darkfi.sh` |

## Native & APK build details

`./scripts/build-darkfi-mobile-ffi-android.sh` prefers the `third_party/blackhawk` submodule (falling back to sibling `../blackhawk`), compiles `libblackhawk.so` for 64-bit ABIs (`arm64-v8a`, `x86_64`), copies `.so` files to `artifacts/mobile-ffi/`, and regenerates Kotlin bindings (`com.nighthawkapps.lib.uniffi.blackhawk`).

Useful build flags:
- `SKIP_UNIFFI_BINDGEN=1 MOBILE_FFI_ABIS=arm64-v8a ./scripts/build-darkfi-mobile-ffi-android.sh` — fast mesh C-ABI or single-ABI rebuild.
- After editing `blackhawk.udl`, run without `SKIP_UNIFFI_BINDGEN=1` so `blackhawk.kt` stays in sync.
- Disk hygiene: delete finished NDK target dirs under `third_party/blackhawk/target/` after copying `.so` files; do not wipe compiled `.zk.bin` proofs under `third_party/darkfi`.

Manual `cargo-ndk` equivalent:

```bash
cd third_party/blackhawk
cargo ndk -t arm64-v8a -t x86_64 build --release -p blackhawk --lib --features nym-android,darkirc
```

Gradle targets:

```bash
./gradlew :app:assembleDarkfimainnetDebug
./gradlew :app:assembleDarkfitestnetDebug
./gradlew :app:assembleDarkfimainnetRelease -PLIGHTWALLET_TLS_PIN_SHA256=<64hex>
```

Calls need a second library: `./scripts/build-blackhawk-rtc-android.sh` builds `libblackhawk_rtc.so` and its bindings. The app does not need `./scripts/build-darkfid-android.sh`; see [darkfid-embedded-android.md](darkfid-embedded-android.md).

## Chat (DarkIRC) & Nighthawk Mesh

| Capability | Behavior |
|---|---|
| Transport | Follows app network: **Nym** (default, clearnet `tcp+tls` seeds via mixnet), **Tor** (onion seeds via Arti), or **Direct** |
| Nearby hop | Optional BLE **Nighthawk Mesh** — encrypted EventGraph frames (Noise per GATT neighbor); share-internet is **off** ([`docs/nighthawk-mesh.md`](nighthawk-mesh.md)) |
| Public channels | `#nighthawk` (default), `#dev` … `#lunardao` (labeled plaintext DAG channels) |
| E2E DMs | `ChaChaBox` (`chacha_encrypt_dm` / `chacha_decrypt_dm`) + optional **Double Ratchet (`NHDR1:`)**; DM secrets stored in Tink AEAD DataStore and registered in-memory via UniFFI |
| Chat + Wallet | Inline `drk:` invoice cards, composer Send/Request/Tip sheet with receipt cards, encrypted memos, `NighthawkContactStore` (signed `nighthawk://card` QR + safety numbers), encrypted chat history (`chat_history_v1.enc`) & offline outbox, diagnostics HUD, clearnet link guard |

## Architecture & UniFFI bridge

- **UI (`ui-lib` Compose):** Bottom nav **Chat · Wallet · DEX · DAO · Settings** (opens on Chat); Wallet actions **Request · Receive · Send**; themes System (Cyberpunk in dark mode, Paper in light mode), Stealth, Light, Paper, Midnight, Cyberpunk.
- **SDK (`darkfi-android-sdk`):** `PersistableDarkfiWallet`, `DarkfiSeedPhrase` (22-word), `DarkfiWalletCoordinator`, `DarkfiSynchronizer`.
- **RPC defaults:** Testnet defaults to `https://testnet.lightwalletd.com:443` (leaf SHA-256 `83d425ec954124cfc9e52e4d81068f63a696c817e591cae7361ef8d07f3513b1`); mainnet defaults to `http://127.0.0.1:9067`. Network identity is enforced via `GetLightInfo.chain_name`.

| Piece | Role |
|---|---|
| `third_party/blackhawk` | UniFFI `0.33.0` `cdylib` (`blackhawk.udl`) + mesh/transport C ABI |
| Generated Kotlin | `com.nighthawkapps.lib.uniffi.blackhawk` |
| `DarkfiMobileFfiApi` | Stable Kotlin façade isolating UI from generated symbols |
| JNA (`5.19.1`) & `jniLibs/` | Loads `libblackhawk.so` (`arm64-v8a`, `x86_64`) |

## Privacy, TLS pinning & UnifOMR

Compute a server's leaf certificate SHA-256 pin:

```bash
openssl x509 -in lightwalletd.crt -outform DER | openssl dgst -sha256 -hex
```

- Build-time pin: `-PLIGHTWALLET_TLS_PIN_SHA256=<64hex>` or `gradle.properties` (`com.nighthawkapps.lightwallet_tls_pin_sha256` manifest meta).
- Runtime override: SharedPreferences `darkfi_lightwallet_security` / `lightwallet_tls_pin_sha256`.
- Loopback `http://127.0.0.1:9067` may omit a pin; remote `https://` / `tcp+tls://` fail closed without one.
- Nym's Android TLS verifier initializes with app context before directory fetches (`network_security_config.xml` allowlists CRL HTTP hosts from `rustls-platform-verifier 0.7.1`). Release builds log native transport diagnostics under tag `darkfi-net`.

### Security & sync invariants

| Area | Status | Notes |
|---|---|---|
| No direct `darkfid` | ✅ | Wallet talks only to `darkfi-lightwalletd` |
| Range padding & jitter | ✅ | Power-of-2 buckets (min 1024), ±30% polling jitter |
| TLS pin & cleartext guard | ✅ | Leaf SHA-256; non-loopback `http://` refused |
| Instant sync & birthday clamp | ✅ | Authenticated `CheckpointSnapshot`; never scans below birthday |
| Reorg & tip regression | ✅ | `rewind_to_height()`, reorg callback, server-switch reset |
| Proto lockstep | ✅ | Semver major-version check (`4.0.0`) |
| Data at rest & redaction | ✅ | Encrypted DataStore (`DrkWalletPassStore`), RAM-only session memo keystream, `redact_sync_error()` |
| Opt-in UnifOMR (`unifomr-v4`) | optional | Requires `darkfi-lightwalletd --features unifomr`; ~31.1 MiB daily session-key upload, 20-match cap, temporary 512-entry full-snapshot directory, `FetchCompactPir` (blocked over BLE mesh) |

| Sync mode | Server learns | Server does not learn |
|---|---|---|
| **Trial decrypt (default)** | Padded / gap ranges | Which notes decrypt, spend keys |
| **UnifOMR v4 (opt-in)** | Encrypted digest + fixed-shape `CompactPir` window; observable pause and recovery download on overflow (> 20 matches); full-snapshot directory reads (up to 512 entries, temporary limit) | Which notes decrypt or matched, spend keys, which recipient in a snapshot is queried |

## Verification

| Check | Command |
|---|---|
| JVM libraries | `./gradlew :configuration-api-lib:check :preference-api-lib:check :spackle-lib:check` |
| SDK & UI unit tests | `./gradlew checkProperties :darkfi-android-sdk:testDebugUnitTest :ui-lib:testDebugUnitTest` |
| Blackhawk unit tests | `cd third_party/blackhawk && cargo test -p blackhawk --lib --features darkirc,nym` |
| Mainnet debug APK | `./gradlew :app:assembleDarkfimainnetDebug` |
| Android Lint | `ORG_GRADLE_PROJECT_IS_MINIFY_ENABLED=false ./gradlew :app:lintDarkfimainnetRelease` |
| ktlint / detekt | `./gradlew ktlint` / `./gradlew ktlintFormat` / `./gradlew detektAll` |

## Known issues & disclaimers

- DarkIRC over Nym dials public clearnet seeds through the mixnet; if chat stalls on "waiting for peers", switch to Tor or use **Continue without Nym**.
- 64-bit ABIs only (`arm64-v8a`, `x86_64`); 32-bit `armeabi-v7a` and `x86` are no longer built.
- Opt-in UnifOMR v4 is designed for busy chains (~31.1 MiB daily session-key upload over Nym or Tor; quiet chains cost more total traffic than normal sync). Each window caps matches at 20 and pauses visibly on overflow so the user can switch to padded trial decryption; the server can observe the pause and recovery download. The clue-key directory is temporarily limited to 512 entries. DarkFi payments are not post-quantum (RLWE detection and ML-KEM chat protect detection and transport, not on-chain Pasta/ECDLP payments).
- UnifOMR v4 does not trial-decrypt clue-less `--no-omr` payments or windows that exceed the 20-match cap — leave default trial decryption enabled for full compatibility, or turn UnifOMR v4 off in Settings → Advanced (or from the overflow banner) to read on via padded trial decryption.
- `kvdb-overlay`, RandomX, and `rust-url` are fetched from GitLab, Codeberg, and GitHub, because `git.dark.fi` was unreliable for automated builds.
- The app does not migrate data from older package IDs. Restore from the 22 words instead.
- Fiat hints depend on public APIs (`COIN_GECKO_ASSET_ID`) and may be unavailable.

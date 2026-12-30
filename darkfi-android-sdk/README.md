# darkfi-android-sdk

The Kotlin side of the DarkFi wallet, chat, calls and mesh. It wraps [`libblackhawk`](https://github.com/nighthawk-apps/blackhawk) and `libblackhawk_rtc` through UniFFI and JNA, and keeps the generated code away from the screens. [darkfi-integration.md](../docs/darkfi-integration.md) shows how the parts fit together.

## Packages

| Package | Contents |
|---|---|
| `wallet` | Session, synchronizer, amounts, addresses, memos, database password |
| `dao` | DAO, proposal and mint-authority models |
| `chat` | DarkIRC, contacts, direct messages, history, outbox, Nighthawk ID |
| `chat/call` | One-to-one calls and their foreground service |
| `mesh` | Bluetooth mesh |
| `net`, `nym`, `tor` | Network route, TLS pin, local network permission |
| `daemon`, `wallet/darkfid`, `wallet/rpc` | Status types, and the [unused full node](../docs/darkfid-embedded-android.md) |
| `uniffi` | `DarkfiMobileFfiApi`, the only entry point to the generated bindings |

## `DarkfiSynchronizer`

Observe `status`, `progress`, `tokenBalances`, `transactions` and `walletErrors`. The calls below return `DarkfiTransferResult`, which carries either the value or a message to show. Without the native library, `StubDarkfiSynchronizer` answers and every sending call fails.

| Call | Behaviour |
|---|---|
| `submitTransfer`, `estimateTransferFee` | Send DRK or a token, with an optional memo. Success means that lightwalletd confirmed the transaction is in its mempool |
| `getTransactionPaymentMemo`, `getRecipients` | Memo and recipient of a transaction |
| `refreshNow` | Sync now |
| `setUnifomrV4Enabled` | Turns UnifOMR v4 on or off for the open wallet |
| `shareClueKey`, `sendPaymentNotice`, `parsePaymentNotice` | Wallet frames (`NHCLUE1:`, `NHPAY1:`) for verified `"omr4"` Double Ratchet DM contacts |
| `daoCreate(name, proposerLimit, quorum, earlyExecQuorum, approvalRatio, govTokenId)` | Creates a DAO and keeps all six role keys. A blank `earlyExecQuorum` means the same value as `quorum` |
| `daoImport(name, toml)`, `daoExportRole(daoName, role)` | Read and write drk TOML. `role` is `proposer`, `voter`, `executor` or `all` |
| `daoFund`, `daoProposeTransfer`, `daoVote`, `daoTreasury` | Fund the treasury, propose a payment, vote yes or no, list treasury balances |
| `daoExec(proposalBullaB58)` | Pays an approved proposal. The wallet picks early or normal execution from the chain tip |
| `listDaos`, `listProposals`, `getProposal` | Read the wallet database |
| `tokenGenerate`, `tokenMint`, `tokenFreeze`, `listMintAuthorities` | Custom tokens. `tokenMint` rejects a blank recipient and a non-positive amount |

## Sync state

`DrkLightSyncState` from the native library feeds `DarkfiSyncSnapshotMapping`:

| Field | Meaning |
|---|---|
| `status`, `status_message` | State, and the sentence to show |
| `scanned_height`, `chain_tip` | Progress |
| `sync_method` | `TrialDecrypt` (default) or `UnifOmr` |
| `fallback_reason`, `fallback_user_message`, `omr_overflow_height` | Why UnifOMR v4 halted (`status = Error`); `omr_overflow_height` names the first unread block on `OmrWindowOverflow` |
| `clue_key_status` | Whether senders can find this wallet's clue keys on the server (`Unknown`, `Registered`, `DirectoryFull`, `Failed`) |
| `proto_version_mismatch` | The server speaks another major version; the app or the server needs an update |

## Tests

```bash
./gradlew :darkfi-android-sdk:testDebugUnitTest
./scripts/run-sdk-instrumented-tests.sh     # phone or emulator, needs the native libraries
```

# What the Android app does

Everything here is in the app that this branch builds. Current release: **3.4.01** (`30400801`). Newer than 3.4.00: the first sync no longer restarts every 20 seconds, a new PIN counts at once, DAO and token transactions ask for the PIN, a lost payment answer is not offered again, a restored wallet finds payments to its other addresses, and a payment link for a token other than DRK is refused. Two editions install side by side: `com.nighthawkwallet.android.testnet` (public testnet) and `com.nighthawkwallet.android` (mainnet flavor, for when DarkFi mainnet exists).

The app opens on **Chat**. The bottom bar is **Chat · Wallet · DEX · DAO · Settings**. On wide and folding screens it becomes a side rail.

## Wallet

| Feature | Notes |
|---|---|
| Create a wallet | 22-word DarkFi recovery phrase. A check of three words, asked while the words are hidden, is required before the app opens |
| Restore a wallet | From the 22 words, with an optional birthday height so sync starts later |
| Send | DRK or any custom token, to a `drk:` address, a QR code or a contact. The fee is estimated first, and small coins are combined when one is not enough |
| Memo | Up to 255 bytes of UTF-8 text, encrypted to the recipient |
| Request and receive | One address, shown as a QR code. A request is a `drk:<address>?amount=&memo=` link |
| History | Status, fee, height, memo, recipient of outgoing payments, contract type, and a link to the DarkFi explorer |
| Balance | DRK plus a list of custom tokens. Fiat prices are off until you pick a currency |
| Address book | Labels stay on the device |
| Backup | Show the words again after the PIN or biometrics, or make a PDF |
| Rescan | Settings → Advanced → Rescan scans the chain again from the birthday height |

## Sync

- Trial decryption is the default. The app downloads compact blocks in padded ranges and checks every note on the phone.
- **UnifOMR v4** (`unifomr-v4`, proto `4.0.0`) is opt-in under Settings → Advanced and built for busy chains. It uploads ~31.1 MiB of session keys daily over Nym or Tor, so quiet chains cost more total traffic than normal sync. Each window returns up to 20 matches and pauses visibly if more arrive so you can switch to padded trial decryption (the server can observe the pause and recovery download). The clue-key directory holds up to 512 entries (temporary limit); verified Nighthawk chat contacts can exchange clue keys directly. DarkFi payments are not post-quantum. Read the [spec](https://github.com/nighthawk-apps/darkfi-lightwalletd/blob/main/docs/unifomr-v4.md) first.
- The sync view shows the current block, the speed and what the wallet is doing. It says so when the server itself has not reached its DarkFi node recently.
- A chain reorganisation is detected and rolled back.
- The wallet also syncs in the background about once a day. Reminders to open the app are optional.

## Chat

| Feature | Notes |
|---|---|
| Public channels | DarkIRC runs inside the app. `#nighthawk` plus the upstream channel list. Channel text is public |
| Direct messages | Encrypted with ChaChaBox, and with the Double Ratchet between Nighthawk contacts |
| Nighthawk ID and contact cards | A signed `nighthawk://card` link or QR code carries the ID and keys. An unsigned `nighthawk://contact` link only carries a DM key |
| Safety number | Compare it with a contact to rule out a swapped key |
| Payments in chat | Request and pay cards; verified `NHPAY1:` payment notices (checked locally against normal sync) and clue-key sharing (`NHCLUE1:`) for verified `"omr4"` Double Ratchet contacts; legacy `nh-receipt:v1` history labeled as unverified chat status |
| Offline queue | Messages written without a connection are stored encrypted and sent later |
| Nighthawk Mesh (beta) | DarkIRC over Bluetooth between nearby phones, Android 12 or newer. See [nighthawk-mesh.md](nighthawk-mesh.md) |
| `fud://` offers | Off by default. The app can note an offer; it does not download files |

## Calls (experimental)

One-to-one voice and video between Nighthawk contacts on Android and iOS, version 3.3.04 or newer. Set-up travels inside the encrypted direct message, and both phones show a code to compare. Media goes through a TURN relay that you set in Settings → Network, because none is built in. [What each side can see](readme-extended.md#nighthawk-id-and-calls-privacy). Desktop cannot take part in calls.

## DAO and tokens

- Create a DAO, import one from a file, and share access by role: proposer, voter or executor.
- Each DAO has a **star sign**, a small constellation computed from its id. It is the same in every member's app, so two DAOs with one name can be told apart.
- **Needs you** on the DAO tab lists votes you have not cast and passed proposals you can pay out.
- A proposal shows how the vote stands: yes share against the share it needs, votes still missing for the quorum, voting time left, and how you voted. Reading the votes takes the DAO's votes key; without it the app says so. The pay-out button appears only when the network would accept the payment.
- Fund the treasury, propose a payment, vote and pay out, including early pay-out once the early quorum is met.
- Issue a custom token, mint more of it, or freeze the supply.

Only the wallet that proposed a payment knows its amount and recipient, so that wallet usually pays it out.

## Privacy and security

- Nym by default, or Tor (Arti) or a direct connection, for the wallet, chat and prices together. **Disable Direct Connection** blocks the last one for good. See [nym-and-tor.md](nym-and-tor.md).
- Remote servers must match a pinned TLS certificate.
- A 6-digit PIN with increasing lockouts, and optional biometrics. Sending, every DAO transaction, issuing a token and showing the recovery phrase ask again.
- Screens with secrets block screenshots. Copied secrets are cleared from the clipboard.
- No analytics, crash reporting or Google services.

## Also

Five themes, 36 translations, sharing the installed app with a nearby phone, and alternative launcher icons.

## Not available

| Missing | State |
|---|---|
| Atomic swaps and the DEX | The DEX tab is a placeholder. The protocol supports swaps; no Nighthawk app has a screen for them |
| Several accounts in one app | One wallet per edition |
| Mining | Only in the desktop app |
| Running a full node on the phone | [Not used by the app](darkfid-embedded-android.md) |
| DAO proposals other than payments | The contract supports generic calls; the app has no screen for them |
| Internet sharing over the mesh | Deliberately off |

When a feature moves between these lists, change this file in the same commit.

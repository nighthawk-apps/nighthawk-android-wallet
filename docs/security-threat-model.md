# Security model

What the Android app protects, how, and what is left. Report problems privately as described in [SECURITY.md](../SECURITY.md).

## What is protected

| Asset | Where it is | Protection |
|---|---|---|
| 22-word recovery phrase | Encrypted preferences | Tink key in the Android Keystore; shown only after the PIN or biometrics |
| Wallet database | `wallet.db` | AEGIS-256, see [cache-encryption.md](cache-encryption.md) |
| Wallet database password | `darkfi_wallet_secure` store | Tink, Android Keystore |
| PIN | `wallet_pin_secure` store | PBKDF2 with 100,000 rounds, encrypted; the PIN itself is not stored |
| Chat identity, contact keys, relay login | `darkfi_chat_secure` store | Tink, Android Keystore |
| Messages, receipts, unsent messages | `*.enc` files | AES-GCM |

Android backups are off (`allowBackup="false"`), so none of this leaves the phone through Google or a cable backup.

## Trust boundaries

- **The phone.** Other apps cannot read the private folder. A rooted or compromised phone is out of scope.
- **The server.** `darkfi-lightwalletd` sees block ranges and broadcasts, never keys. It is identified by a pinned certificate, and the app refuses plain `http://` except on loopback.
- **The network.** Nym or Tor hides the IP address. See [nym-and-tor.md](nym-and-tor.md).
- **Chat peers.** Public channels are public. Direct messages are encrypted to the contact; others can see that an encrypted message exists.
- **Nearby radios.** Bluetooth carries only ciphertext after the handshake. See [nighthawk-mesh.md](nighthawk-mesh.md).
- **Call relay.** Sees both IP addresses and the traffic pattern, not the sound or picture. See [calls](readme-extended.md#nighthawk-id-and-calls-privacy).

## Controls in the app

- Five wrong PINs lock the app for 30 seconds. Every further lockout doubles the time, up to 30 minutes, and restarting the phone does not clear it.
- `SecureScreen()` blocks screenshots on the PIN, recovery phrase, chat, chat settings, new-contact and DAO key screens.
- Sensitive text is cleared from the clipboard after a minute or when the app goes to the background.
- Answering a call from a notification needs an unlocked app when a PIN is set. The lock screen does not show who is calling.
- Only `drk:`, `nighthawk://card` and `nighthawk://contact` links are accepted, with limits on every field. An unsigned contact link can add a DM key and nothing else.
- Fiat prices use a pinned certificate and never go out directly unless Direct is the chosen route.
- Release builds remove `android.util.Log` calls. Errors shown on screen have hosts and addresses removed.
- The debug configuration receiver works only in debuggable builds.

## Controls in the sync engine (Blackhawk)

- Each block must name the previous one as its parent. A mismatch, or a tip that moves backwards, rolls the wallet back: later coins are removed and spends undone.
- The wallet stores which network and chain it synced from. A server that reports another one is refused.
- Changing the server drops the tip and UnifOMR state of the old one.
- With UnifOMR on, a server that stops offering it is refused instead of quietly switching to another method.
- Requests cover fixed, padded ranges, so the server does not learn the wallet's exact position.

## What is left

- A 6-digit PIN protects against a person holding the phone, not against someone who can copy the Keystore-protected files off a compromised phone.
- Biometric unlock replaces the PIN for that session.
- The price service can change its certificate before an app update ships; prices then disappear.
- With UnifOMR on, payments from senders that do not use it stay invisible until it is switched off. The wallet then checks those blocks again by itself.
- A contact who has your Nighthawk ID can recognise you wherever you use it.

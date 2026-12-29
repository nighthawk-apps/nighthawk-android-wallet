# Wallet data at rest

Two stores hold chain data. Blackhawk writes both in the app's private folder, and they are useless without the wallet password, which `DrkWalletPassStore` keeps encrypted with a Tink key from the Android Keystore.

| Store | Encryption |
|---|---|
| Wallet database (`wallet.db`) | DarkFi's own `drk` storage: turso with AEGIS-256, keyed with `blake3(wallet_pass)` |
| Compact-block cache | XChaCha20-Poly1305 per block: the magic `NHC1`, a 24-byte nonce, then the ciphertext. The key comes from the wallet password with a separate `blake3::derive_key` context |

- The cache holds blocks only while a range is being scanned. Each block is deleted once its notes are in the wallet database.
- The blocks are public, but which ones are cached shows when a wallet was used, so they are encrypted too.
- A block that is not in the `NHC1` format, or was written with another password, is refused and downloaded again.
- Rolling back a reorganisation deletes the cached blocks above the new height.
- A wallet database that cannot be opened is kept and reported. It is never replaced with an empty one.
- When the wallet password is lost, the app offers to start over. Only after the user confirms twice, `DrkWalletRecovery` copies the database, its side files and the unreadable password store to `drk/archive/<number>` in the private folder, checks the copies, and then removes the originals. A stored wallet birthday of 0 is cleared before the removal, so that the new database scans the full history instead of starting at the chain tip. Each recovery gets its own number. The Tink keyset and the Android Keystore key stay, because the archived password store needs both. Backups are off for the archive too, and clearing the app data deletes it.

Code: [`block_cache.rs`](https://github.com/nighthawk-apps/blackhawk/blob/main/crates/blackhawk/src/block_cache.rs) and `DrkWalletPaths.kt`.

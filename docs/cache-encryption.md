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

Code: [`block_cache.rs`](https://github.com/nighthawk-apps/blackhawk/blob/main/crates/blackhawk/src/block_cache.rs) and `DrkWalletPaths.kt`.

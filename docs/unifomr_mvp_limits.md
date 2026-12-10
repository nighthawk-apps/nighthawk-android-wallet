# UnifOMR limits (darkfi-lightwalletd)

**Current product (Android 3.2.10, iOS 3.2.10, desktop 3.2.10, Moonshine 3.2.10, lightwalletd 0.3.21, `blackhawk` 0.4.5):** wallet sync is padded trial decryption. This document describes the experimental `unifomr` server build and the opt-in client flag (`unifomr-v2`, proto `3.0.0`). The default lightwalletd binary does not advertise UnifOMR. Android and iOS network privacy defaults to Nym (its free quota suits small mobile transactions). Moonshine and desktop default to Tor. DarkFi pin `8d2a24c48`, Arti 0.49.

**Active crypto profile:** paper Table-1 **Param2** (ePrint 2026/910) UnifOMR v2:
discrete Gaussian σ=0.5 errors, single 60-bit `Q_0` seeded raw-NTT det-keys (`~30.03 MiB`), `40 KiB` mod-switched digests, all ℓ=2 plaintext bits
evaluated, `r′ = 149`, and fixed-shape message PIR (`FetchPirMessages`).

**Archived MVP profile:** see [`unifomr_mvp_archive.md`](./unifomr_mvp_archive.md) (fork reference; constants are not kept in source).

## Measured detection rates (this stack, 2026-07-22)

Measured by `unifomr::tests::measure_fp_fn_rates`
(`cargo test --release measure_fp_fn -- --ignored --nocapture`):

| Metric | Analytic | Measured |
|--------|----------|----------|
| Per-coefficient FP rate `(2r′+1)/q` | 2.897e-4 | 2.441e-4 (16 / 65 536 coeffs) |
| `ε_p` (ℓ=2 AND) `((2r′+1)/q)²` | 8.39e-8 ≈ **2⁻²³·⁵** | 0 / 32 768 messages |
| `ε_n` (pertinent missed) | ≈ erfc(19.2) ≈ 2⁻⁵³⁰ per bit | 0 / 4 096 (all detected) |

Pertinent digest noise per coefficient is `e·u + e₁ − e₂·s` with all error terms
discrete Gaussian σ=0.5, `‖u‖₀ = h/2 = 40`, `‖s‖₀ = h = 80` ⇒ σ_total ≈ 5.5, so
`r′ = 149 ≈ 27σ`.

## Soundness / hardening changes (2026-07)

- **Gaussian σ=0.5 errors** — RLWE clue errors (`from_secret`, `encrypt_zeros`)
  are sampled from a CDT discrete Gaussian (σ=0.5, tail cut ±4), replacing the
  earlier uniform `[-84, 84]` sampling that inflated digest noise and forced the
  interim `R_PRIME = 32768` (per-coeff FP ≈ 6.3%).
- **Digest modulus-switch** — every digest layer CT is switched to the last BFV
  level before serialization (Q ≈ 2¹²⁰ → single 40-bit modulus). Plaintext slots
  are invariant; mod-switch rounding noise (≈ 2¹¹) is far below the last-level
  budget (≈ 2¹⁹). Digest CTs shrink ~3× (verified exact in
  `test_digest_mod_switch_preserves_plaintext`).
- **All ℓ=2 bits evaluated** — the detector emits `ℓ` CTs per SIMD chunk
  (negacyclic coefficients 0 and 1 of the partial decrypt); the client requires
  **all ℓ** coefficients in range (AND) for a slot to be pertinent. Digest wire
  (paper-faithful per-message packing, one clue per SIMD slot):
  `[u8 version][u32 chunk_count] ( [u32 len][ct] × ℓ )…` — `ceil(M / D)` chunks
  for `M` flattened messages. The slot → height map is returned once, out-of-band,
  in `OmrDigestResponse.slot_heights` (packed little-endian `u32`).
- **Ownership-proof replay fix** — `RegisterCluePublicKey` proofs sign
  `b"DarkFi-UnifOMR-CluePK" || network_byte || key_version (u64 LE) ||
  payment_pubkey || clue_public_key`. The network byte kills cross-network
  replay. `key_version` is monotonic and wallets send the constant `1`.
  The server rejects `0` and any lower version. An equal version is accepted
  only when the clue public key is unchanged. A higher version replaces the row.
- **Per-message SIMD packing (paper-faithful, 2026-08)** — the window's validated
  clues are flattened in canonical order (height ascending, then output order) and
  packed **one clue per SIMD slot** (paper §detector), replacing the earlier
  per-height layered-OR. Each message gets its own independent range check, so a
  height stuffed with many clues can no longer dilute or suppress detection of any
  single clue, and the false-positive rate is restored to the paper's **exact
  per-message `ε_p`** (the layered-OR previously inflated FP by the layer count).
  Multiple clues at one height simply occupy consecutive slots that all map back
  to that height via `slot_heights`. This removes `MAX_CLUE_LAYERS` /
  `MAX_CLUE_PAGES` and the force-match censorship workaround entirely.
- **DoS bound `MAX_OMR_MESSAGES = 32 768` (= 8 × `D`, the Round-2 PIR stripe limit)** — if a window's flattened
  clue count exceeds the cap, the server truncates at a **whole-height boundary**
  (never splitting a height) and sets `complete = false`. Clients clamp their
  persisted scan height to the covered end (`max(slot_heights)`), so the dropped
  tail heights are re-requested next cycle rather than skipped. Because clients cap
  the scan window to the chain tip, `complete = false` unambiguously signals
  truncation.

## Ops hardening (retained across Param2 — do not remove)

These are independent of Table-1 parameters:

- UnifOMR v2 only (single scheme `unifomr-v2`; no legacy fallback)
- Detection-key count cap (**16**)
- Per-peer OMR / clue rate limits
- Hard gRPC / detection-key **size ceilings** (raised for Param2 keys; still enforced)
- TLS pin / remote HTTPS fail-closed on clients
- Recipient-signed clue-key directory with bucketed (8-bit) lookup
- Clue hint TTL (**24h**) + SendTransaction peer bind
- Malformed-clue rejection (LWEmongrass)
- Multi `detection_keys` + framed multi-digest
- Supplemental trial decrypt on empty OMR (clients)
- MoneyNote memo on wire + sparse sync / tip notify

## Protocol deviations still in place (not Param2 table params)

The detector is now paper-faithful for message packing: a depth-1 plaintext ×
ciphertext partial decryption, **one message per SIMD slot**, with the ℓ-bit AND
and range check performed by the recipient in plaintext (no CT×CT product, no
per-height OR). The remaining deviations from the paper are:

1. **Two-round retrieval** — the paper packs payloads into one digest sized by a bound k̄. Here Round 2 is multi-hot SealPIR over the digest window's messages (one bounded `PirMessage` per clue-carrying output, ≤ `8 × D` messages). Every request is the same shape: one BFV query per stripe and exactly `PIR_MESSAGE_LIMBS` (568) limb responses, with an all-zero selection when nothing matched. That is about 18.6 MB of responses per stripe per window. Not a full SealPIR Galois expander.
2. **Clue-key directory** — the paper puts the clue key in the recipient's address; DarkFi addresses have no room for a 2.6 KB RLWE key, so lightwalletd keeps a directory. Each entry carries the recipient's own Schnorr ownership proof (payment key over `domain ‖ network ‖ key_version ‖ payment_pk ‖ clue_pk`), which senders verify, so the server cannot substitute a key. There are no decoys: an unregistered recipient is absent and the sender sends without a clue. Lookups return a whole bucket (`clue_key_bucket`, 8 bits), so the server learns the bucket, not the recipient. Clues stay off-chain (24h hints on the lightwalletd that relayed the tx), so completeness still relies on that server; recipients keep trial decryption on to be sure of receiving funds.
3. **Digest mod-switch is BFV-level** — the paper sketches switching the clue modulus `Q→Q′=q`; here the digest is a BFV ciphertext whose *plaintext* already lives mod `q`, so the equivalent size/noise reduction is realized by switching the BFV ciphertext to its last RNS level.

## Active Param2 structural parameters

| Param | Value |
|-------|--------|
| `n` (`CLUE_N`) | 1024 |
| `q` (`CLUE_Q` = BFV `t`) | 1032193 |
| `h` (`CLUE_H`) | 80 |
| `r` (`CLUE_ERROR_BOUND`, whp tail bound) | 84 |
| error distribution (`CLUE_ERROR_SIGMA`) | discrete Gaussian σ=0.5 |
| `ℓ` (`CLUE_PLAINTEXT_BITS`, all evaluated) | 2 |
| BFV `D` | 4096 |
| BFV moduli sizes | single 60-bit `Q_0` for OMR (`[32, 28]` for Batch PIR) |
| `R_PRIME` (`r′`) | **149** (paper value, active) |

Detection keys under UnifOMR v2 (`D=4096`, single 60-bit `Q_0`, seeded raw-NTT, `n=1024`) measure
**~30.03 MiB** on the wire (`~64 MiB` parsed NTT RAM). `RegisterDetectionKey`
streams keys in ~1 MiB chunks under the server's 40 MiB per-key / 80 MiB total budget.

## Cross-client parity (required)

| Component | LWD | Moonshine | iOS | Android | Desktop |
|-----------|-----|-----------|-----|---------|---------|
| Param2 `unifomr-v2` (`blackhawk-unifomr`) | ✓ | via LWD | via `blackhawk` | via `blackhawk` | via `blackhawk` |
| Per-message SIMD packing + `slot_heights` map + `complete=false` clamp | ✓ | via LWD | via `blackhawk` | via `blackhawk` | via `blackhawk` |
| Ownership proof (network + key_version = 1) | ✓ | ✓ | ✓ | ✓ | ✓ |
| Fixed-shape message PIR (`FetchPirMessages`) | ✓ | ✓ | ✓ | ✓ | ✓ |
| Ops hardening above | ✓ | ✓ | ✓ | ✓ | ✓ (TLS pin via prefs) |
| Supplemental trial on empty OMR | — | ✓ | ✓ | ✓ | ✓ |
| Round 2 every window, same shape with or without matches; PIR failure fails closed | n/a | ✓ | ✓ | ✓ | ✓ |
| Power-of-2 padded digest windows, tip-clamped (min bucket 1024) | n/a | ✓ | ✓ | ✓ | ✓ |
| Network privacy | n/a | Tor by default | Nym by default; Tor is in-process Arti | Nym by default; Tor is in-process Arti | Tor by default; Nym is optional |

Malformed UnifOMR clues are rejected at validation; clients fall back to trial decrypt over the window when OMR returns no matches (including unregistered receivers).

**Round-2 privacy invariant:** the server may learn the padded digest window,
but never which messages, or whether any, matched. Every window with
clue-carrying outputs gets exactly one `FetchPirMessages` request whose query
and response sizes depend only on the window's message count. A pertinent
output larger than the PIR entry bound is reported as an error (sync fails
closed and suggests `--force-trial`); no fallback request reveals the match.

**Wire compatibility note:** the UnifOMR v2 wire format (`crates/blackhawk-unifomr/WIRE.md`),
`OmrDigestResponse.slot_heights`, `omit_omr_clues`, `FetchPirMessages`, and `GetClueKeyBucket` are lockstep
changes — server and clients must be deployed from the same revision. Wallets ship this layout
with proto `3.0.0` (`unifomr-v2`).

## TLS for funded / remote e2e

See `darkfi-lightwalletd/docs/TLS_PINNING.md` and:

```bash
./scripts/generate_tls_cert.sh self-signed --domain studio.local
# or: ./scripts/generate_tls_cert.sh letsencrypt --domain lw.example.com --email ops@example.com
```

Distribute `scripts/certs/LIGHTWALLET_TLS_PIN_SHA256.txt` to every client before HTTPS e2e.

# Upstream DarkFi reference

This folder pins the DarkFi Git revision used when auditing Kotlin RPC constants, endpoint defaults, and chat presets against [darkrenaissance/darkfi](https://git.dark.fi/darkrenaissance/darkfi).

There is **no separate “darkfi wallet” repository** — wallet logic lives in the monorepo under **`bin/drk`** (library + CLI). The reference **native wallet UI** is **[`bin/app`](https://git.dark.fi/darkrenaissance/darkfi/src/master/bin/app)** (Rust + miniquad, plugins for **`drk`**, **`DarkIrc`**, **`fud`**). Mobile UniFFI targets **`Drk::new`** in **`bin/drk/src/lib.rs`**, not a reimplementation of the miniquad scene graph.

Every Nighthawk repository uses the same commit, from the fork branch [`nighthawk24/darkfi` `nighthawk-testnet`](https://github.com/nighthawk24/darkfi/tree/nighthawk-testnet). It is DarkFi `master` with a few portability fixes merged on top. `breaking-darkfid` has a different genesis block and cannot sync the live testnet, so no release may pin it. Proposed upstream changes are listed in the [lightwalletd repository](https://github.com/nighthawk-apps/darkfi-lightwalletd/blob/main/docs/DARKFI_PROPOSALS.md).

## Files

| File | Purpose |
|------|---------|
| `darkfi-revision.txt` | First line: **40-character Git SHA**. Later lines: `# …` comments only. |
| `nym-smolmix-pin.md` | The Nym commit |
| `RandomX.Cargo.lock` | Lock file that the F-Droid build copies next to RandomX |
| `event_graph_proofs/` | Compiled DarkIRC proofs |

## Bump workflow

1. Move the pin in Blackhawk first, then in `third_party/darkfi` here, and use the same commit in lightwalletd and Moonshine.
2. Put its full SHA on **line 1** of `darkfi-revision.txt`.
3. Run `./scripts/verify-darkfi-upstream-pin.sh` locally (same check as CI).
4. Run `./scripts/fetch-darkfi-upstream-reference.sh` and compare checked-out paths under `docs/upstream/_scratch/` with expectations:
   - `DarkfidJsonRpc` / `DarkfidJsonRpc.ManagementRoute` (see **`DarkfidJsonRpcUpstreamParityTest`**)
   - `DarkfiEndpoint` ports vs `bin/drk/drk_config.toml`
   - `DarkfiChatDefaults` (`DEFAULT_PUBLIC_CHANNELS`, seeds, `DEFAULT_CHANNEL_TOPICS`) vs `bin/darkirc/darkirc_config.toml` — see **`DarkfiChatDefaultsUpstreamParityTest`**
   - `bin/drk/src/lib.rs` for **`Drk`** / module layout when extending UniFFI

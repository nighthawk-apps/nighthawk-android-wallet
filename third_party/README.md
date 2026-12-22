# Third-party sources

## `blackhawk/`

[nighthawk-apps/blackhawk](https://github.com/nighthawk-apps/blackhawk), the shared native library. Its own `third_party/darkfi` submodule is what the app links.

## `darkfi/`

[nighthawk24/darkfi](https://github.com/nighthawk24/darkfi), branch `nighthawk-testnet`, at the commit in
`docs/upstream/darkfi-revision.txt`. It is DarkFi `master` with a few portability fixes on top. This copy
provides the DarkIRC proofs and the optional `darkfid` build, and the unit tests compare the Kotlin defaults with it.
Blackhawk uses the same commit.

## `RandomX/`

GitHub mirror of [darkrenaissance/RandomX](https://codeberg.org/darkrenaissance/RandomX), kept so that F-Droid's
scanner finds the source together with the lock file `docs/upstream/RandomX.Cargo.lock`. Builds do not compile this
copy: DarkFi's `Cargo.toml` fetches commit `0e31d5a` from Codeberg, and the F-Droid recipe checks out that same
commit itself, because Codeberg limits requests from their builders.

`git.dark.fi` was unreliable for automated builds, so the other two git dependencies are mirrored as well:
`kvdb-overlay` `accd2689` from `https://gitlab.com/nighthawk24/kvdb-overlay`, and
`rust-url` branch `v258` from `https://github.com/darkrenaissance/rust-url`.

Init or refresh:

```bash
git submodule update --init --recursive
./scripts/vendor-darkfi.sh
export DARKFI_SRC="$PWD/third_party/darkfi"
```

The vendor script verifies the DarkFi gitlink matches the revision file, then
compiles event_graph zkas proofs.

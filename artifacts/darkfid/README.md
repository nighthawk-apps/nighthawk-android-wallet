# Optional `darkfid` binary

Empty in every release: the app does not need a full node. See [darkfid-embedded-android.md](../../docs/darkfid-embedded-android.md).

For an experiment, `./scripts/build-darkfid-android.sh` writes `artifacts/darkfid/<abi>/darkfid_exec`, and the Gradle tasks `syncDarkfidArtifacts` and `syncEmbeddedDaemonJniLibs` package it. An APK that contains it falls under DarkFi's AGPL-3.0.

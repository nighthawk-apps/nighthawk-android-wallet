# The optional full-node binary

The app does not run a DarkFi full node, and nothing in it needs one: the wallet syncs from `darkfi-lightwalletd`, and chat runs inside the app.

The code can still package and start `darkfid` as a child process, for experiments:

| Piece | Role |
|---|---|
| `scripts/build-darkfid-android.sh` | Cross-compiles `darkfid` into `artifacts/darkfid/<abi>/darkfid_exec` |
| `syncDarkfidArtifacts`, `syncEmbeddedDaemonJniLibs` (Gradle) | Package it, also as `libdarkfid_embedded.so`, because Android 10 and newer can only execute files from the native library folder |
| `DarkfidEmbeddedRunner`, `DarkfidEmbeddedConfigGenerator` | Write the configuration and start the process |
| `DarkfidDaemonService` | Keeps it alive with a notification |
| `DarkfiDaemonPreferences.runEmbeddedDarkfid` | The switch. Off by default, and no screen changes it |

Released builds contain no `darkfid` binary, and without one the start-up code returns immediately.

`darkfid` is AGPL-3.0. Publishing an APK that contains it means offering its source, as described in [Third party licenses.md](Third%20party%20licenses.md).

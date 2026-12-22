# Release build

Published builds are release builds. Test one before every release, because R8 removes code that debug builds keep.

1. Build and install it as in [App Packaging.md](App%20Packaging.md).
2. In Analyze APK, open `AndroidManifest.xml` and check that there is no `IntentConfigurationReceiver`.
3. Follow [Logging.md](Logging.md).
4. Create a wallet, receive, send, and join `#random`. A class that R8 removed by mistake shows up here as a crash.

# Settings

## Keep the screen on while syncing
1. Set the system screen timeout to 15 seconds.
2. Turn on Settings → Advanced → keep the screen on. Start a rescan and leave the phone alone. The screen stays on.
3. When the sync ends, the screen turns off after the timeout.
4. Turn the setting off and rescan. The screen turns off after the timeout.

## Background sync
1. Install a debug build and create a wallet.
2. In Android Studio, open App Inspection → Background Task Inspector. A periodic job for `SyncWorker` is scheduled.

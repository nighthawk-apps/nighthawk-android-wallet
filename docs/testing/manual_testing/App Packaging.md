# Packaging

1. Build with `./gradlew :app:assembleDarkfitestnetRelease -PIS_SIGN_RELEASE_BUILD_WITH_DEBUG_KEY=true`.
2. Open it in Android Studio with Build → Analyze APK, and check that `lib/arm64-v8a` and `lib/x86_64` hold `libblackhawk.so` and `libblackhawk_rtc.so`, and that `assets` has no `darkfid`.
3. Install it on a phone without a testnet wallet that you want to keep. Open Chat, Wallet and DAO.

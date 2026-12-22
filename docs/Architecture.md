# Design and Architecture
# Gradle
 * Versions are declared in [gradle.properties](../gradle.properties).  There's still enough inconsistency in how versions are handled in Gradle, that this is as close as we can get to a universal system.  A version catalog is used for dependencies and is configured in [settings.gradle.kts](../settings.gradle.kts), but other versions like Gradle Plug-ins, the NDK version, Java version, and Android SDK versions don't fit into the version catalog model and are read directly from the properties
 * Much of the Gradle configuration lives in [build-conventions-stealth](../build-conventions-stealth/) to prevent repetitive configuration as additional modules are added to the project
 * Build scripts are written in Kotlin, so that a single language is used across build and the app code bases
 * Only Gradle, Google, and JetBrains plug-ins are included in the critical path.  Third party plug-ins can be used, but they're outside the critical path.  For example, the Gradle Versions Plugin could be removed and wouldn't negatively impact local building, testing, or releasing the app
 * Repository restrictions are enabled in [build-conventions-stealth](../build-conventions-stealth/settings.gradle.kts), [settings.gradle.kts](../settings.gradle.kts), and [build.gradle.kts](../build.gradle.kts) to reduce likelihood of pulling in an incorrect dependency.  If adding a new dependency, these restrictions may need to be changed otherwise an error that the dependency cannot be found will be displayed

# Multiplatform
While this repository is for an Android application, efforts are made to give multiplatform flexibility in the future.  Specific adaptions that are being made:
 * Where possible, common code is extracted into multiplatform modules.  This sometimes means that additional modules with an `-android` suffix exist to add Android-specific extensions.  In the future, we would like to move towards multiplatform modules with source directories along the lines of commonJvmMain, jvmMain, and androidMain.
 * In UI state management code, Kotlin Flow is often preferred over Android LiveData and Compose State to grant future flexibility
 * Saver is preferred over @Parcelize for objects in the SDK

Note: Test coverage for multiplatform modules behaves differently than coverage for Android modules.  Coverage is enabled by default for the JVM target when running `./gradlew check`.

# App
The main entrypoints of the application are:
 * [NighthawkWalletApplication.kt](../app/src/main/java/com/nighthawkwallet/android/NighthawkWalletApplication.kt) — `Application` class: logging, chat, network and wallet start-up.
 * [MainActivity.kt](../ui-lib/src/main/java/com/nighthawkapps/lib/android/ui/MainActivity.kt) — The only Activity. The launcher icons are aliases of it, and it also receives `drk:`, `nighthawk://card` and `nighthawk://contact` links.

# Modules
The logical components of the app are Gradle modules, listed in [settings.gradle.kts](../settings.gradle.kts).

 * `app` — Packages the modules into the APK/AAB. Kotlin sources live under `com.nighthawkwallet.android`; the `applicationId` comes from `WALLET_RELEASE_PACKAGE_NAME` in [gradle.properties](../gradle.properties), and the `darkfitestnet` flavor adds `.testnet`.
 * `build-info-lib` — Compiles build facts such as the Git SHA into the app.
 * configuration — remote configuration (feature toggles)
     * `configuration-api-lib` — Multiplatform interfaces.
     * `configuration-impl-android-lib` — Android storage.
 * preference — key-value storage
     * `preference-api-lib` — Multiplatform interfaces.
     * `preference-impl-android-lib` — Android storage, encrypted with Tink.
 * `darkfi-android-sdk` — Everything between the UI and the native library: wallet, sync, DAO, chat, calls, mesh, Nym and Tor. See [darkfi-integration.md](darkfi-integration.md).
 * ui
     * `ui-design-lib` — Theme and shared components.
     * `ui-lib` — Screens, navigation, strings and translations.
 * ui-test
    * `ui-integration-test` — Integration tests that run each test in its own process (Android Test Orchestrator).
    * `ui-screenshot-test` — Takes screenshots, also with the Orchestrator.
    * `ui-benchmark-test` — Macrobenchmarks against the `app` module.
 * `test-lib` — Shared test helpers.
 * spackle — Small utilities that the frameworks lack
     * `spackle-lib` — Kotlin and JVM.
     * `spackle-android-lib` — Android additions.

Outside Gradle:

 * [`third_party/blackhawk`](https://github.com/nighthawk-apps/blackhawk) — The shared Rust library. [`scripts/build-darkfi-mobile-ffi-android.sh`](../scripts/build-darkfi-mobile-ffi-android.sh) and [`scripts/build-blackhawk-rtc-android.sh`](../scripts/build-blackhawk-rtc-android.sh) build `libblackhawk.so` and `libblackhawk_rtc.so` for `arm64-v8a` and `x86_64` into `artifacts/mobile-ffi/`, and Gradle packages them.
 * `third_party/darkfi` and `third_party/RandomX` — DarkFi at the pinned commit, and the RandomX source it needs.

The following diagram shows a rough depiction of dependencies between the modules.  Gradle build files are the authoritative source on dependencies.

```mermaid
  flowchart TB;
      blackhawk[(libblackhawk.so)] --> darkfiSdk[[darkfi-android-sdk]];
      rtc[(libblackhawk_rtc.so)] --> darkfiSdk;
      subgraph configuration
          configurationApiLib[[configuration-api-lib]] --> configurationImplAndroidLib[[configuration-impl-android-lib]];
      end
      subgraph preference
          preferenceApiLib[[preference-api-lib]] --> preferenceImplAndroidLib[[preference-impl-android-lib]];
      end
      subgraph spackle
          spackleLib[[spackle-lib]] --> spackleAndroidLib[[spackle-android-lib]];
      end
      subgraph ui
          uiDesignLib[[ui-design-lib]] --> uiLib[[ui-lib]];
      end
      subgraph ui-test
          uiIntegrationTest[[ui-integration-test]];
          uiScreenshotTest[[ui-screenshot-test]];
          uiBenchmarkTest[[ui-benchmark-test]];
      end
      darkfiSdk --> uiLib;
      buildInfo[[build-info-lib]] --> uiLib;
      configuration --> ui;
      preference --> ui;
      spackle --> ui;
      ui --> ui-test;
      ui --> app{app};
```

# Test Fixtures
Until the Kotlin adopts support for fixtures, fixtures live within the main source modules.  These fixtures make it easy to write automated tests, as well as create Compose previews.  Although these fixtures are compiled into the main application, they should be removed by R8 in release builds.

# Debugging
The application has support for remote configuration (aka feature toggles), which allows decoupling of releases from features being enabled.

Debug builds allow for manual override of feature toggle entries, which can be set by command line invocations.  These overrides last for the lifetime of the process, so they will reset if the process dies.  Pressing the home button on Android does not necessarily stop the process, so the best way to ensure process death is to choose Force Stop in the Android settings.

To set a configuration value manually, run the following shell command replacing `$SOME_KEY` and `$SOME_VALUE` with the key-value pair you'd like to set. Use your installed app's **application id** as `$APP_ID` (for example `com.nighthawkwallet.android.testnet` for the `darkfitestnet` flavor, or `com.nighthawkwallet.android` for mainnet). The change takes effect immediately when debug receivers are enabled.

`adb shell am broadcast -n $APP_ID/com.nighthawkapps.lib.android.configuration.internal.intent.IntentConfigurationReceiver --es key "$SOME_KEY" --es value "$NEW_VALUE"`

The keys are in [ConfigurationEntries.kt](../ui-lib/src/main/java/com/nighthawkapps/lib/android/ui/configuration/ConfigurationEntries.kt). For example, to hide the update check:

`adb shell am broadcast -n $APP_ID/com.nighthawkapps.lib.android.configuration.internal.intent.IntentConfigurationReceiver --es key "is_update_check_enabled" --es value "false"`

# Shared Resources
These names are shared by the whole app. Add new ones here so they do not collide.

## Encrypted storage

| File | Written by | Holds |
|---|---|---|
| `com.nighthawkapps.lib.android.encrypted` | `EncryptedPreferenceSingleton` | Wallet words, birthday, server, app settings |
| `darkfi_wallet_secure.preferences_pb` | `DrkWalletPassStore` | Password of the wallet database |
| `darkfi_chat_secure.preferences_pb` | `DarkfiChatSecureStore` | Chat identity, contacts, relay credentials |
| `wallet_pin_secure.preferences_pb` | `WalletPinSecureStore` | PIN hash and lockout state |
| `chat_history_v1.enc`, `chat_receipts_v1.enc` | `ChatHistoryStore`, `ChatReceiptStore` | Messages and payment receipts |
| `darkfi_chat_outgoing_queue.enc` | `DarkfiChatOutgoingQueueStore` | Messages waiting to be sent |
| `wallet.db` | Blackhawk | Wallet database, see [cache-encryption.md](cache-encryption.md) |

## Plain preferences (nothing secret)

| File | Written by | Holds |
|---|---|---|
| `com.nighthawkapps.lib.android` | `StandardPreferenceSingleton`, `MeshPersist` | Display, sync and mesh settings |
| `darkfi_chat_transport` | `DarkfiChatPreferences` | Network route, SOCKS host, nickname, chat switches |
| `darkfi_chat_delivered` | `ChatDeliveryStore` | IDs of delivered messages |
| `darkfi_daemon_prefs` | `DarkfiDaemonPreferences` | Embedded full-node switch |
| `darkfi_lightwallet_security` | `LightwalletTlsPin` | Certificate pin override |
| `nighthawk_mesh` | `MeshPersist` | Mesh switches |
| `nighthawk_onboarding` | `MainActivity` | Onboarding progress |
| `nighthawk_debug` | `EncryptedPreferenceSingleton` | Debug builds only |

## Notifications

| ID | Channel | Shown by |
|---|---|---|
| 2 | `syncNotificationChannelId` | `SyncNotificationWorker`, sync reminder |
| 10042 | `darkirc_daemon` | `DarkircDaemonService`, chat connected |
| 10043 | `nh_call_ring_v3` (ringing), `nh_call` (ongoing) | `NhCallForegroundService`, calls |
| 10044 | `darkirc_messages` | `ChatMessageNotifier`, new message |
| 10045 | `darkfid_daemon` | `DarkfidDaemonService`, embedded full node |
| 10086 | `nighthawk_mesh` | `NighthawkMeshService`, Bluetooth mesh |

## WorkManager

| Name | Defined in |
|---|---|
| `com.nighthawkapps.lib.android.background_sync` | `WorkIds.kt` |
| `constants.tag_sync_notification` | `WorkIds.kt` |
| `com.nighthawkapps.lib.android.chat.outgoing_reconnect` | `OutgoingChatReconnectWorker.kt` |

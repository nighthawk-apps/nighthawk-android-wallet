# Device and emulator tests

These tests run on a phone or emulator. Most need the native libraries, so [build them](../../README.md#quick-start) first; tests that need `libblackhawk.so` are skipped without it.

```bash
export ANDROID_SERIAL=emulator-5554      # when several devices are connected
./scripts/run-sdk-instrumented-tests.sh
./scripts/run-app-instrumented-tests.sh darkfitestnet
```

The scripts install and run the tests with `adb`. `./gradlew connectedDebugAndroidTest` also works, except on emulators with 16 KB pages (`sdk_gphone16k_*`), where Gradle may report "No compatible devices".

Device tests of the `app` module run inside the installed app. Do not run them on a phone whose testnet wallet you want to keep.

## `darkfi-android-sdk`

| Test | Covers |
|---|---|
| `DarkfiMobileFfiInstrumentedTest` | The native library loads, and creates and checks a recovery phrase |
| `DarkfiPaymentMemoInstrumentedTest` | Memo rules |
| `DarkfiTransferInstrumentedTest` | Fee and transfer calls reach the native library |
| `DarkircDmPubkeyParserInstrumentedTest` | Direct-message key formats |
| `MeshPermissionInstrumentedTest` | Bluetooth permissions |
| `MeshTwoPhoneInstrumentedTest` | Two phones with mesh on |
| `NymDarkircCoexistenceInstrumentedTest` | Nym and DarkIRC running together |

## `app`

| Test | Covers |
|---|---|
| `AndroidApiTest` | Minimum and target SDK |
| `ChatCallTwoPhoneE2eInstrumentedTest` | Direct messages and calls between two phones |

`ui-lib`, `ui-design-lib`, `spackle-android-lib` and the two storage modules have their own device tests: `./gradlew :ui-lib:connectedDebugAndroidTest`.

## Trying chat by hand

1. `./gradlew :app:installDarkfitestnetDebug` and open the app. It starts on **Chat**.
2. Wait until the status line says connected. Over Nym the first connection can take a few minutes.
3. Post in **`#random`** only, as explained in [darkirc-testing.md](../darkirc-testing.md).

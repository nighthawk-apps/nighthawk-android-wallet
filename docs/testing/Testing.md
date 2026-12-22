# Testing

## Automated tests

| What | Command | In CI |
|---|---|---|
| Kotlin modules | `./gradlew :configuration-api-lib:check :preference-api-lib:check :spackle-lib:check` | yes |
| SDK and UI unit tests | `./gradlew checkProperties :darkfi-android-sdk:testDebugUnitTest :ui-lib:testDebugUnitTest` | yes |
| Style and static analysis | `./gradlew ktlint detektAll` and `./gradlew :app:lintDarkfimainnetRelease` | yes |
| Documents | `python3 scripts/check-docs.py` | yes |
| Device tests | [emulator-instrumented-tests.md](emulator-instrumented-tests.md) | no, only compiled |
| Native code | `cd third_party/blackhawk && cargo test -p blackhawk --features darkirc,nym --locked` | in Blackhawk |
| Two phones, chat and calls | [e2e-device-matrix.md](../e2e-device-matrix.md) | no |

Unit tests run on the computer without the native library. Anything that needs `libblackhawk.so` is a device test.

A bug fix comes with a test that fails without it.

## Manual tests

[`manual_testing`](manual_testing) has a script for each part of the app that automated tests do not cover. Add one with a new feature that needs it.

## Code coverage

- Kotlin modules: `./gradlew <module>:check`. The report is in `<module>/build/kover/html/index.html`.
- Android modules: `./gradlew <module>:connectedCheck -PIS_ANDROID_INSTRUMENTATION_TEST_COVERAGE_ENABLED=true`. The report is in `<module>/build/reports/coverage/androidTest/debug/connected/index.html`. Coverage is off by default because the integration can be unreliable.

## Benchmarks

`ui-benchmark-test` measures start-up time against a minified build, on a physical device with Android 10 or newer:

```bash
./gradlew connectedBenchmarkAndroidTest -PIS_SIGN_RELEASE_BUILD_WITH_DEBUG_KEY=true
```

Restart the phone and charge it first, and compare only results from the same phone. [Perfetto](https://ui.perfetto.dev/) opens the trace.

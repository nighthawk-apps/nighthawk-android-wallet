# Continuous Integration
Continuous integration is set up with GitHub Actions.  The workflows are defined in this repo under [/.github/workflows](../.github/workflows).

Workflows exist for:
 * Checks (`pull-request.yml`) — On every push to `nighthawk-dark` and on pull requests. Static analysis, unit tests, and a build with a temporary signing key.
 * Documents (`docs.yml`) — On every push and pull request. Links, versions and pins in the documents.
 * Deploy (`deploy.yml`) — On a push to `nighthawk-dark`, or when started by hand. Builds a release and uploads it to a Google Play testing track, if the Play secrets are set. Only one deployment runs at a time.
 * DarkFi upstream pin (`darkfi-upstream-pin.yml`) — Weekly, and when the pin changes. Checks that the pinned commit is still downloadable.

## Native libraries

The workflows run Gradle only. They do not build `libblackhawk.so` or `libblackhawk_rtc.so`, so an APK from CI starts but cannot sync or chat. To test the wallet, build the libraries as described in the [README](../README.md#quick-start). Blackhawk's own CI tests the native code.

## Setup
When forking this repository, some variables/secrets need to be defined to set up new continuous integration builds.

The variables/secrets passed to GitHub Actions then map to Gradle properties set up within our build scripts.  Necessary secrets are documented at the top of each GitHub workflow yml file, as well as reiterated here.

To enhance security, [OpenID Connect](https://docs.github.com/en/actions/deployment/security-hardening-your-deployments/configuring-openid-connect-in-google-cloud-platform) is used to generate temporary access tokens for each build.

### Checks
* Variables
    * GitHub Actions variable `SUPPORT_EMAIL_ADDRESS` — passed through as Gradle property `WALLET_SUPPORT_EMAIL_ADDRESS` (environment `ORG_GRADLE_PROJECT_WALLET_SUPPORT_EMAIL_ADDRESS`).
* Secrets
    * `EMULATOR_WTF_API_KEY` - API key for [Emulator.wtf](https://emulator.wtf)

The Checks workflow runs `test_kotlin_modules`, `test_android_unit_tests` (`:darkfi-android-sdk:testDebugUnitTest :ui-lib:testDebugUnitTest`), static analysis (`ktlint`, `detekt` and Android lint), and Emulator.wtf instrumented tests when `EMULATOR_WTF_API_KEY` is configured. Nighthawk includes no Firebase Test Lab, Crashlytics, or Google Services SDKs in any build or workflow.

Note that this workflow creates a "release" build with a temporary fake signing key so forks can verify release packaging cleanly.

### Release deployment
* Variables
    * GitHub Actions variable `SUPPORT_EMAIL_ADDRESS` — passed through as Gradle property `WALLET_SUPPORT_EMAIL_ADDRESS` (environment `ORG_GRADLE_PROJECT_WALLET_SUPPORT_EMAIL_ADDRESS`).
* Secrets
    * `GOOGLE_PLAY_CLOUD_PROJECT` - Google Cloud project associated with Google Play.
    * `GOOGLE_PLAY_SERVICE_ACCOUNT` - Email address of service account.
    * `GOOGLE_PLAY_WORKLOAD_IDENTITY_PROVIDER` - Workload identity provider to generate temporary service account key
    * `UPLOAD_KEYSTORE_BASE_64` — Base64 encoded upload keystore.
    * `UPLOAD_KEYSTORE_PASSWORD` — Password for upload keystore.
    * `UPLOAD_KEY_ALIAS` — Name of key inside upload keystore.
    * `UPLOAD_KEY_ALIAS_PASSWORD` — Password for key alias.

To obtain the values for the Google Play deployment, you'll need to:

* Create a service account with access to your Google Play account.  Recommended permissions are to "edit and delete draft apps" and "release apps to testing tracks".
* Configure [workload identity federation](https://github.com/google-github-actions/auth#setting-up-workload-identity-federation)

Note that security of release deployments is enhanced via two mechanisms:
 - CI signs the app with the upload keystore and not the final release keystore.  If the upload keystore is ever leaked, it can be rotated without impacting end user security.
 - Deployment to Google Play can only be made to testing tracks.  Release to production requires manual human login under a different account with greater permissions.

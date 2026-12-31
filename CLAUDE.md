# aLauncher

Fork of mLauncher. One Android module (`app`), Kotlin. Only what the code does not make obvious is listed here.

## Check your work

Every Gradle task, including debug builds and tests, fails with "Missing required environment variable" unless the signing variables exist. For debug work use placeholders, never the real values:

```bash
export KEY_STORE_PASSWORD=x KEY_ALIAS=x KEY_PASSWORD=x
./gradlew :app:testProdDebugUnitTest
./gradlew :app:assembleLiteDebug :app:assembleProdDebug
```

- Run the unit tests after any Kotlin change. Build both flavours before calling a change done.
- Report the command you ran and its result. If you could not run it, say so.
- UI changes need a check on a device or emulator. If none is available, list what I should try by hand.

## Things that mislead

- `lite` is the version the README tells people to install. It removes `ActionService` and `NotificationManager` in `app/src/lite/AndroidManifest.xml`. Anything that uses accessibility or notification access must be guarded with `BuildConfig.LITE`.
- `android-pr_ci.yml` and `android-branch_ci.yml` check out `main`, not the branch, and run no tests. A green check there says nothing about the change.
- Pushing a version tag like `v1.12.3.2` triggers `android-release_ci.yml`, which uploads a release to Google Play and GitHub. It builds only `prod` and `play`, so the lite APK has to be built and attached to the GitHub release separately.

## Rules

- Ask before pushing, tagging or releasing.
- Never open or print `*.jks`, `local.properties` or signing values.
- Edit English text only in `app/src/main/res/values/`. Crowdin manages the `values-*` translations.
- For a release, update `versionCode`, `versionName`, `CHANGELOG.md` and `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` together.

## Compact instructions

Keep: the goal, decisions and why, files changed, test results, open problems and the next step.

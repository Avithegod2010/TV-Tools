# Releasing TV Tools

Releases are signed APKs attached to a GitHub release. The signing key lives outside the repo.

## Beta builds before 2.00

The 1.95 development build is beta. Keep `BuildConfig.IS_BETA` set to `true` in
`app/build.gradle.kts` for beta builds. A beta can use either build type. The next planned
public release is 2.00. Leave GitHub publication and store submission for that release.

## Prerequisites

- JDK 17 and Android SDK 35.
- `keystore.properties` and `tvtools-release.jks` in the project root (both git-ignored).
- GitHub CLI authenticated as the repo owner.

```properties
# keystore.properties (never commit)
storeFile=tvtools-release.jks
storePassword=…
keyAlias=tvtools
keyPassword=…
```

The release certificate must stay the same across versions so users can update in place.
Expected SHA-256 fingerprint:

```
810cb903ef272f3bb4ad4dcfbe3a5d7b273484a26a16d96480480ad99d634a7b
```

## 1. Prepare

1. Pick the next `versionCode` (monotonically increasing) and `versionName`.
2. Update `app/build.gradle.kts`. Set `IS_BETA` to `false` when preparing the public build.
3. Add the public version's highlights to `ReleaseHistory` with the exact version name and
   translate the new copy in the existing six complete catalogs.
4. Move the `[Unreleased]` entries in `CHANGELOG.md` into the new version heading.
5. Update the version badge and feature table in `README.md` if needed.

## 2. Verify

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

All tests must pass. CI runs the unit tests and debug build on every push, plus an unsigned
release build and a non-blocking lint job. The emulator instrumentation smoke test runs manually
or weekly — see `docs/CI.md`.

For a public build, update an existing install to the new version. Check that **What's New**
appears the first time you open it, that the feedback links lead to GitHub, and that a second
launch leaves the notice closed. Find it again in **Settings → Support & other projects**.
On a fresh install, confirm the notice waits until after setup.

## 3. Build and sign

```bash
./gradlew assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk`.

Confirm the signer before publishing:

```bash
"$ANDROID_HOME/build-tools/<latest>/apksigner" verify --print-certs \
  app/build/outputs/apk/release/app-release.apk
```

The SHA-256 must match the fingerprint above.

## 4. Stage the artifact

```bash
mkdir -p dist
cp app/build/outputs/apk/release/app-release.apk dist/TV-Tools-v<version>-release.apk
```

`dist/` is git-ignored on purpose.

## 5. Publish

```bash
gh release create v<version> dist/TV-Tools-v<version>-release.apk \
  --title "v<version> - <short title>" \
  --notes-file <notes.md>
```

Notes should list user-visible changes, the minimum Android version, the signing continuity and a
short privacy reminder. Use `--draft` first if you want to review the rendered page.

## 6. Install for a smoke test

```bash
adb install -r dist/TV-Tools-v<version>-release.apk
```

The release certificate must match the previously installed build. If the install fails with
`INSTALL_FAILED_UPDATE_INCOMPATIBLE`, the APK was signed with a different key — do not uninstall
the user's app to work around it, fix the signing config instead.

## Rollback

GitHub releases can be deleted and re-created, but `versionCode` must keep increasing. Never
re-publish a smaller `versionCode` for the same package: devices will refuse the downgrade.

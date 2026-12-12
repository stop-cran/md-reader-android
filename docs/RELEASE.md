# Release builds

## Build and version

Use JDK 17 and Android SDK platform 36/build-tools 36.0.0.

```powershell
.\gradlew.bat detekt :core:test testDebugUnitTest assembleDebug lintDebug assembleRelease
```

`assembleRelease` enables R8 and resource shrinking. Without signing properties
the output is `app\build\outputs\apk\release\app-release-unsigned.apk`; it is not
installable as-is. A signed build outputs `app-release.apk` in that directory.
`.\gradlew.bat bundleRelease` produces
`app\build\outputs\bundle\release\app-release.aab` for a store upload.

Version code/name live in `app/build.gradle.kts` (initially 1 / 0.1.0). Increment
them deliberately for a release. `BuildConfig.VERSION_CODE`,
`BuildConfig.VERSION_NAME` and `BuildConfig.GIT_SHA` identify the build; the SHA
comes from `git rev-parse --short HEAD` and does not mark uncommitted changes.
A git checkout and executable are required; a failed revision lookup fails the
build rather than silently recording an unknown revision.

## Optional local signing

The owner decides whether to create a separate upload key for MD Reader.
Do not create a key or reuse another application's key without that decision.
Keep keys and the local signing guide outside the repository.

An owner-provided `keystore.properties` at the repository root contains:

```properties
storeFile=D:/private/md-reader-upload.jks
storePassword=<owner-provided password>
keyAlias=<owner-provided alias>
keyPassword=<owner-provided password>
```

The path above is illustrative, not an existing key. Java properties accept
forward slashes in Windows paths; escape backslashes if using them.
Relative `storeFile` paths resolve from the repository root. The file and
keystore extensions are git-ignored. Missing properties mean an unsigned
CI-safe release; an existing malformed properties file or missing referenced
key fails configuration explicitly. Never commit passwords or signing material.

Verify an owner-signed APK with the SDK's
`build-tools\36.0.0\apksigner.bat verify --verbose <apk>`.
The scaffold validation checks that the unsigned APK does **not** verify;
it does not validate an owner key, certificate or signed release installation.

## Before distributing

1. Run the full command above and verify signing with `apksigner`.
2. Install the signed, shrunk release on an owned emulator and a real device.
3. Confirm current store target-SDK requirements before uploading.
4. Use a version/commit suffix when copying an APK, for example
   `md-reader-0.1.0-<shortSHA>.apk`, and follow the
   [emulator/device skill](../.github/skills/android-emulator/SKILL.md).

Issue #3 validates debug installation and system light/dark themes on an API 35
emulator only. Physical-device behavior, signed release execution and phone
delivery are not verified.

## Toolchain selection (#3)

AGP 9.4.1, Gradle 9.6.0 and Kotlin 2.5.0 use AGP's built-in Kotlin support;
the legacy Kotlin Android plugin is not applied. AGP is declared alongside the
JVM plugin at the root so their shared plugin classpath can see Android APIs.
The core-only entry resolves plugin artifacts but never configures `:app` or
requires an SDK.

Compose BOM 2026.06.01, Activity 1.12.4 and Lifecycle 2.10.0 were selected by
checking their AAR metadata against compile SDK 36. Newer releases require
SDK 37 (or its minor APIs), outside #3's required SDK. Room 2.8.5, KSP 2.3.15,
coroutines 1.11.0, serialization 1.13.0 and Robolectric 4.18.1 are stable
releases. Detekt 1.23.8 is the latest stable release; no preview analyzer or
populated Kanji baseline is copied. Its published compatibility matrix lists
Kotlin 2.0.21, Gradle 8.12.1 and AGP 8.8.1, not this toolchain. The root
`detekt` task runs syntax-only rules without type resolution; a passing gate
proves only that check, not type-resolution rules (`detektMain`) or the newer
Kotlin compiler.

Compatibility sources:
[AGP](https://developer.android.com/build/releases/agp-9-4-0-release-notes),
[Kotlin](https://kotlinlang.org/docs/gradle-configure-project.html),
[built-in Kotlin](https://developer.android.com/build/migrate-to-built-in-kotlin),
[Room](https://developer.android.com/jetpack/androidx/releases/room).

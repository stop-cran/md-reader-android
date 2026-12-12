# MD Reader

An offline-first Android reader for Markdown files and GitHub repositories (`io.github.stopcran.mdreader`).

Open Markdown from files, URLs and GitHub (including folders and relative links), keep it available offline, and always come back to where you stopped reading.

Status: Stage 1 in progress — see the [roadmap](https://github.com/stop-cran/md-reader-android/issues/1). No release yet.

## Contributing

This project is developed AI-first with the GitHub Copilot desktop app.

- Requirements: [docs/REQUIREMENTS.md](docs/REQUIREMENTS.md)
- Design decisions and invariants: [docs/DESIGN.md](docs/DESIGN.md)
- Agent instructions: [.github/copilot-instructions.md](.github/copilot-instructions.md) and [.github/instructions/](.github/instructions/)
- Workflow (issue → worktree → PR → independent review → merge): [.github/skills/pr-workflow/SKILL.md](.github/skills/pr-workflow/SKILL.md)
- Review profiles and routing: [docs/review-agents.md](docs/review-agents.md)
- Instruction feedback log: [docs/skill-lessons.md](docs/skill-lessons.md)

## Build and test

Requires JDK 17 (`JAVA_HOME`) and Android SDK platform 36/build-tools 36.0.0
(`ANDROID_HOME`, or `sdk.dir` in ignored `local.properties`). Gradle comes from
the checksum-pinned wrapper; dependencies are in `gradle/libs.versions.toml`.

```powershell
.\gradlew.bat detekt :core:test testDebugUnitTest assembleDebug lintDebug assembleRelease
.\gradlew.bat -PcoreOnly :core:check
```

The second command configures only the pure Kotlin/JVM `:core` module and needs
no Android SDK. Its check rejects Android dependencies and imports. `:app`
contains a bundled Markdown reader sample and Compose UI tests on Robolectric
(API 26, 27 and 35; API 36's Robolectric sandbox requires Java 21, unlike this JDK 17 build).
The standalone reader supports justified paragraphs, selectable text, link
callbacks/copying and CommonMark/GFM blocks. Document sources, persistence,
navigation, reader chrome and real images remain subsequent roadmap items.

CI runs the same full command in **Build** and the SDK-free check in
**Core (SDK-free)**, with wrapper validation and SHA-pinned actions.
Android lint errors and all Detekt findings fail; the Detekt baseline is empty.

Build debug with `.\gradlew.bat assembleDebug`. Install
`app\build\outputs\apk\debug\app-debug.apk` only with
`adb -s <owned-serial> install -r <apk>` after the skill's ownership check passes;
do not use `installDebug`, which can target another session's emulator.
Launch with `adb -s <owned-serial> shell monkey -p io.github.stopcran.mdreader 1`.
Emulator ownership and the verified D-drive AVD setup:
[android-emulator skill](.github/skills/android-emulator/SKILL.md).

For repeatable long-document checks in the **debug APK only**, start
`io.github.stopcran.mdreader/.reader.ReaderProbeActivity` with the owned serial:
`adb -s <owned-serial> shell am start -n io.github.stopcran.mdreader/.reader.ReaderProbeActivity`.
Its default fixture is 1,071,000 UTF-8 bytes of repeated headings/paragraphs;
add `--ez singleBlock true` for a large single paragraph. It opens no supplied
file or URL and is absent from release builds. Capture `dumpsys gfxinfo` after
resetting it and scrolling; measured jank is evidence, not an assumed pass.

Release builds are shrunk and unsigned unless the owner supplies local signing
properties. See [docs/RELEASE.md](docs/RELEASE.md); no release key is bundled.

## License

[Apache-2.0](LICENSE)

Markdown dependencies: commonmark-java/extensions (BSD-2-Clause) and the
transitive autolink-java (MIT). Their notices are packaged in
[`app/src/main/assets/markdown-licenses.txt`](app/src/main/assets/markdown-licenses.txt).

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
contains source-loading UI and Compose/Room/intent tests on Robolectric
(API 26, 27 and 35; API 36's Robolectric sandbox requires Java 21, unlike this JDK 17 build).
The standalone reader supports justified paragraphs, selectable text, link
callbacks/copying and CommonMark/GFM blocks. Reading state/navigation and reader
chrome and bounded offline raster images are implemented.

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

## Opening documents

Enter an HTTP(S) Markdown URL, use **File** for `.md`/`.markdown` documents,
or share a URL from your browser to MD Reader. Public GitHub blob/raw links
are supported, including verified slash-containing refs. Android may send
unverified web links to the browser instead of MD Reader; **Share** is the
dependable entry point.

Opened bytes and metadata are stored persistently, not in Android's cache.
Reopen from **Recently opened** without a connection; a dated offline-copy
notice stays visible if refresh fails. **Remove** and **Clear history** only
remove recent-history entries, not saved documents. Documents are limited to
10 MiB and UTF-8 text (UTF-8 BOM accepted); HTML and binary responses are rejected.

Documents use the standalone Markdown reader. Absolute HTTP(S) links ending in
`.md`/`.markdown` open another document; other web links open externally.
While reading, swipe right from the small left-edge handle (a centered 96 dp-tall
region) to open the menu; taps, long-presses and vertical scrolls there still
reach the text. The rest of the edge remains system Back.
**Close menu**, Back or a scrim tap dismisses the drawer before page navigation.
The menu provides contents, a source-position slider, editable source line and
percentage, recent documents, URL/file actions, System/Light/Dark theme and
justified/left paragraph alignment. Theme and alignment are saved; System and
justified are defaults. **Sources** opens full operation details and recent
history management in a scrollable sheet. A loading/error/permission attention
action opens it directly, without adding a permanent toolbar or header.
The dated offline notice is in the menu; operation status stays above the
source/history list while it scrolls.

The status bar remains visible. In 3-button/2-button navigation the navigation bar
is requested hidden while reading and restored on home; a system swipe reveals it
transiently. In gesture navigation the thin gesture indicator stays visible so
system edge-swipe Back keeps working ([owner decision on #7](https://github.com/stop-cran/md-reader-android/issues/7#issuecomment-7655975959)). Permanent hiding is
not promised.
The handle has an accessible **Open reader menu** action for TalkBack and other
accessibility services. Physical-phone
handle tuning is tracked in #10.
Initial URL fragments open the matching heading, including when explicitly
opening the same fragment again; refresh retains the source anchor. In-document
links push visits, Back restores each visit's position, and Back at the root
closes the document durably.

Links in GitHub documents resolve like GitHub: relative, root-relative (`/x.md`
is the repository root), `../`, encoded names and fragments stay within the
same repository and ref. Markdown files and folders open in the app; other files
and sites open in an external app; unresolvable links are reported. GitHub
folder URLs (`/tree/<ref>/<path>` and repository roots) open as a generated
listing, folders first, with the folder README below it, and are kept offline
like documents. Folders use GitHub's unauthenticated API (60 requests per hour);
when it is exhausted MD Reader says so and keeps saved copies.

**Folder** requests optional persistent provider access for future relative
links. If the provider declines permission, MD Reader reports it; an imported
document's stored copy remains available. Local relative navigation is not
implemented yet.

Markdown PNG, JPEG and WebP images are saved separately in persistent storage
after text opens. Relative images use the resolved download URL as their base.
In **Sources**, check **N of M images offline** and use **Retry / refresh images**
to retry missing images or update saved ones. A failed refresh keeps good saved
images. Unsupported/missing images show alt text; SVG, GIF, HTML images and local
relative image paths are not supported. Images never delay text/position restore
and use fixed layout slots, so their arrival does not move the text.

Limits: first 32 distinct targets, 2 MiB per image, 16 MiB per document; dimensions
up to 16,384 per side and 32 megapixels, decoded to at most 512 by 512.
The image store is capped at 64 MiB/512 entries and evicts oldest-published
non-current copies, so older documents can become incomplete. Their completeness
is recomputed on opening; missing copies refill when online.

## License

[Apache-2.0](LICENSE)

Markdown dependencies: commonmark-java/extensions (BSD-2-Clause) and the
transitive autolink-java (MIT). Their notices are packaged in
[`app/src/main/assets/markdown-licenses.txt`](app/src/main/assets/markdown-licenses.txt).

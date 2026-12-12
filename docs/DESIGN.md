# MD Reader — design decisions and invariants

Living record of decisions and invariants. Update it in the same PR that introduces or changes one. Requirements: [REQUIREMENTS.md](REQUIREMENTS.md).

Entry format: **D-NNN Title** — Decision. Why. Invariants it creates (testable). Issue/PR.

## Decisions

**D-001 AI-first repository setup** — Development is driven by GitHub Copilot (desktop app) sessions. Always-loaded rules in `.github/copilot-instructions.md`, path-scoped rules in `.github/instructions/`, procedures in `.github/skills/`, read-only review profiles in `.github/agents/`. One issue → worktree → PR → independent nested review → merge to `main`; stop-cran identity only. (#2)

**D-002 Android scaffold and build gates** — `:core` is Kotlin/JVM with a JDK 17 toolchain and no Android dependencies or imports; `:app` owns Android and Compose integration. `-PcoreOnly` excludes app configuration so core checks work with no SDK. The app targets/compiles SDK 36 with min SDK 26 and follows system light/dark using Material 3 and edge-to-edge safe insets. AGP built-in Kotlin avoids the legacy Android Kotlin plugin. Release shrinking is enabled, signing is optional and local-only, and build metadata records version and git SHA. CI runs separate SDK-free core and full Android build gates with pinned actions. These boundaries let subsequent roadmap items add independent domain and Android behavior without needing a device for core tests. (#3)

## Invariants

- `:core:check` rejects Android dependencies/imports and succeeds with SDK variables pointing at a nonexistent directory.
- CI **Build** runs `detekt :core:test testDebugUnitTest assembleDebug lintDebug assembleRelease`; **Core (SDK-free)** runs `-PcoreOnly :core:check`. Android lint errors fail and the Detekt baseline starts empty.
- Release uses R8/resource shrinking; absent `keystore.properties` yields unsigned output. An invalid supplied signing configuration or failed git revision lookup fails visibly.

<!-- Filled by later items. Planned areas, from REQUIREMENTS.md agreed refinements: -->
<!-- TODO(#4): Markdown parser choice and rendering model. -->
<!-- TODO(#5): document identity and persistent offline store. -->
<!-- TODO(#6): reading position model and navigation history persistence. -->
<!-- TODO(#7): edge drawer vs Back gesture region; theme; go-to mapping. -->
<!-- TODO(#8): GitHub URL/link resolution and folder listings. -->
<!-- TODO(#9): offline images. -->


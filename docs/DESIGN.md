# MD Reader — design decisions and invariants

Living record of decisions and invariants. Update it in the same PR that introduces or changes one. Requirements: [REQUIREMENTS.md](REQUIREMENTS.md).

Entry format: **D-NNN Title** — Decision. Why. Invariants it creates (testable). Issue/PR.

## Decisions

**D-001 AI-first repository setup** — Development is driven by GitHub Copilot (desktop app) sessions. Always-loaded rules in `.github/copilot-instructions.md`, path-scoped rules in `.github/instructions/`, procedures in `.github/skills/`, read-only review profiles in `.github/agents/`. One issue → worktree → PR → independent nested review → merge to `main`; stop-cran identity only. (#2)

## Invariants

<!-- Filled by later items. Planned areas, from REQUIREMENTS.md agreed refinements: -->
<!-- TODO(#3): module boundaries (`:core` pure JVM, `:app` Android) and build/CI gates. -->
<!-- TODO(#4): Markdown parser choice and rendering model. -->
<!-- TODO(#5): document identity and persistent offline store. -->
<!-- TODO(#6): reading position model and navigation history persistence. -->
<!-- TODO(#7): edge drawer vs Back gesture region; theme; go-to mapping. -->
<!-- TODO(#8): GitHub URL/link resolution and folder listings. -->
<!-- TODO(#9): offline images. -->

_None recorded yet._

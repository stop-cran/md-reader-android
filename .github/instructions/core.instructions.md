---
applyTo: "core/**"
---

# `:core` module

Sources: `core/src/main/kotlin`; tests: `core/src/test/kotlin`. `-PcoreOnly :core:check` excludes Android configuration and verifies the JVM boundary. (#3)

- `:core` is pure Kotlin/JVM: no `android.*`, `androidx.*` or Compose imports, no Android context, no I/O side effects hidden in models. Pass clocks, network and storage in as interfaces.
- Everything here is unit-testable on the JVM; new behavior ships with focused tests, covering the edge cases listed in the **Reading state**, **Go-to number** and **GitHub** refinements of `docs/REQUIREMENTS.md` (authoritative; not repeated here).
- Use an established CommonMark/GFM parser; do not hand-roll Markdown parsing.
- Record new or changed invariants in `docs/DESIGN.md` in the same PR.

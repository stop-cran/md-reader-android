---
applyTo: "core/**"
---

# `:core` module

<!-- TODO(#3): confirm the module path once the scaffold exists. -->

- `:core` is pure Kotlin/JVM: no `android.*`, `androidx.*` or Compose imports, no Android context, no I/O side effects hidden in models. Pass clocks, network and storage in as interfaces.
- Everything here is unit-testable on the JVM; new behavior ships with focused tests, including edge cases from `docs/REQUIREMENTS.md`:
  - Document identity: original vs download URL, GitHub blob/raw equivalence, branches are never merged, branch names may contain slashes.
  - Link resolution: relative, root-relative, `../`, encoded names, fragments, duplicate headings.
  - Reading position: source anchor + offset with percentage fallback, never pixels; source line ↔ percentage mapping shared by slider and go-to.
- Use an established CommonMark/GFM parser; do not hand-roll Markdown parsing.
- Record new or changed invariants in `docs/DESIGN.md` in the same PR.

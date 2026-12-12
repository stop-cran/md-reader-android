---
applyTo: "**/*.kt"
---

# Kotlin and Compose

<!-- TODO(#3): refine module/package names once the scaffold exists. -->

- Keep domain logic out of Composables: UI renders state and forwards events; parsing, link resolution, identity and position math live in `:core`.
- Compose state: hoist state; use `rememberSaveable` or the persisted session for anything that must survive rotation, process death or app restart. Reading position is never held only in UI state.
- Side effects only in effect APIs (`LaunchedEffect`, `DisposableEffect`) or ViewModels; no blocking I/O on the main thread.
- Gestures follow the **Touch** refinement in `docs/REQUIREMENTS.md`. Any change to gestures, the edge drawer or Back handling needs emulator evidence and a "not tested on a real device" note in the PR.
- Treat document text, link targets and fetched bytes as untrusted input: never execute or `eval` content; open non-Markdown targets via external intents only.
- Strings shown to the user go in resources, not literals.
- Prefer small pure functions with unit tests over logic inside Android classes.

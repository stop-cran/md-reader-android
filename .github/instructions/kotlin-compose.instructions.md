---
applyTo: "**/*.kt"
---

# Kotlin and Compose

Packages: `io.github.stopcran.mdreader` in `:app`, `io.github.stopcran.mdreader.core` in `:core`; Kotlin sources use `src/main/kotlin`. (#3)

- Keep domain logic out of Composables: UI renders state and forwards events; parsing, link resolution, identity and position math live in `:core`.
- Compose state: hoist state; use `rememberSaveable` or the persisted session for anything that must survive rotation, process death or app restart. Reading position is never held only in UI state.
- Side effects only in effect APIs (`LaunchedEffect`, `DisposableEffect`) or ViewModels; no blocking I/O on the main thread.
- Gestures follow the **Touch** refinement in `docs/REQUIREMENTS.md`. Any change to gestures, the edge drawer or Back handling needs emulator evidence and a "not tested on a real device" note in the PR.
- Treat document text, link targets and fetched bytes as untrusted input: never execute or `eval` content; open non-Markdown targets via external intents only.
- Validate untrusted input on the decoded form the contract defines, not on raw bytes or the first token, and check cancellation before reporting an error. Identity decoding, length checks and what state survives a replacement follow `docs/DESIGN.md` D-004, D-006 and D-007; do not generalize one source's rule to others. Test BOM/CRLF, nested containers and empty or encoded input where the contract covers them. (#23, L-018)
- For visibility-critical controls and layout budgets, assert clipped visible bounds in a fixture combining the relevant stress states (e.g. stored copy + error + large font); `assertIsDisplayed()` or node existence alone is not evidence of usable space. (#23, L-028)
- Strings shown to the user go in resources, not literals.
- Prefer small pure functions with unit tests over logic inside Android classes.

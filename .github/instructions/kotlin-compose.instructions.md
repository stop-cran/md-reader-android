---
applyTo: "**/*.kt"
---

# Kotlin and Compose

Packages: `io.github.stopcran.mdreader` in `:app`, `io.github.stopcran.mdreader.core` in `:core`; Kotlin sources use `src/main/kotlin`. (#3)

- Keep domain logic out of Composables: UI renders state and forwards events; parsing, link resolution, identity and position math live in `:core`.
- Compose state: hoist state; use `rememberSaveable` or the persisted session for anything that must survive rotation, process death or app restart. Reading position is never held only in UI state.
- Side effects only in effect APIs (`LaunchedEffect`, `DisposableEffect`) or ViewModels; no blocking I/O on the main thread.
- Gestures follow the **Touch** refinement in `docs/REQUIREMENTS.md`. Any change to gestures, the edge drawer or Back handling needs emulator evidence and a "not tested on a real device" note in the PR.
- User-visible menu and chrome changes (drawer, bars, dialogs, their controls) follow Material 3, and the PR records a short M3 judgement: components and roles used, and any deviation with its reason. Emulator screenshots cover only the combinations the change can affect among light/dark, font scale 1.0/2.0 and portrait/landscape; the PR names those covered and why the others were skipped. Evidence is SHA-scoped per `pr-workflow` step 4. (#83)
- Treat document text, link targets and fetched bytes as untrusted input: never execute or `eval` content; open non-Markdown targets via external intents only.
- Validate untrusted input on the decoded form the contract defines, not on raw bytes or the first token, and check cancellation before reporting an error. Identity decoding, length checks and what state survives a replacement follow `docs/DESIGN.md` D-004, D-006 and D-007; do not generalize one source's rule to others. Test BOM/CRLF, nested containers and empty or encoded input where the contract covers them. (#23, L-018)
- For visibility-critical controls and layout budgets, assert clipped visible bounds in a fixture combining the relevant stress states (e.g. stored copy + error + large font); `assertIsDisplayed()` or node existence alone is not evidence of usable space. (#23, L-028)
- Strings shown to the user go in resources, not literals.
- Prefer small pure functions with unit tests over logic inside Android classes.
- Before running Gradle on Kotlin changes, or requesting a grant for it, check each changed file against Detekt 1.23.8's defaults, which `config/detekt/detekt.yml` keeps. Size rules fail **at** the value: `LongMethod` 60 lines per function and `LargeClass` 600 per class, tests included; `TooManyFunctions` 11 per file, class, object, interface or enum, tests excluded. Detekt skips blank and comment lines, so physical counts are upper bounds. A file whose sole top-level class, object or interface comes first is named after it (`MatchingDeclarationName`), and every file ends with a newline (`NewLineAtEndOfFile`). Near a limit, split the code into another file; never suppress or raise these limits. Upper bounds for changed files (`Funs` counts every `fun`; at 11 or more, count per scope; check function length by eye): (#83)
  ```powershell
  @(git diff --name-only --diff-filter=d origin/main -- '*.kt') + @(git ls-files --others --exclude-standard -- '*.kt') | % { $t = [IO.File]::ReadAllText($_); [pscustomobject]@{ File = $_; Lines = [regex]::Matches($t, "`n").Count; Funs = [regex]::Matches($t, '(?m)^\s*(?:[\w@]+\s+)*fun\s').Count; FinalLF = $t.EndsWith("`n"); TopLevel = ([regex]::Matches($t, '(?m)^(?:\w+\s+)*(?:class|object|interface)\s+(\w+)') | % { $_.Groups[1].Value }) -join ',' } } | Format-Table -AutoSize
  ```
- Scripts that write source text use single-quoted here-strings (`@'…'@`) or the edit tool, never expandable `@"…"@`, which silently drops `$`. After a scripted edit, read its `git diff` and rerun the check above. (#83)

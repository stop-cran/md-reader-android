---
applyTo: "**/*.gradle.kts,**/gradle/**,**/gradle.properties,.github/workflows/**"
---

# Gradle, dependencies and CI

Version catalog: `gradle/libs.versions.toml`. CI jobs: **Build** and **Core (SDK-free)**; commands are in `.github/copilot-instructions.md`. (#3)

- Declare dependencies and versions in the version catalog, not inline.
- Add a dependency only when it is needed by the change; prefer well-maintained, widely used libraries. Note new dependencies and their licenses (must be Apache-2.0 compatible) in the PR.
- Never commit signing keys, keystore passwords or `keystore.properties`; release signing config is local-only.
- Do not weaken lint, Detekt or test gates to make a build pass; fix the cause or propose a follow-up issue.
- CI changes must keep the PR merge gates in `.github/copilot-instructions.md` true.

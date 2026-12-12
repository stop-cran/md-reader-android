---
applyTo: "**/*.gradle.kts,**/gradle/**,**/gradle.properties,**/settings.gradle.kts,.github/workflows/**"
---

# Gradle, dependencies and CI

<!-- TODO(#3): add the version catalog path and the exact CI job names once they exist. -->

- Declare dependencies and versions in the version catalog, not inline.
- Add a dependency only when it is needed by the change; prefer well-maintained, widely used libraries. Note new dependencies and their licenses (must be Apache-2.0 compatible) in the PR.
- Never commit signing keys, keystore passwords or `keystore.properties`; release signing config is local-only.
- Do not weaken lint, Detekt or test gates to make a build pass; fix the cause or open an issue.
- CI changes must keep the PR merge gates in `.github/copilot-instructions.md` true.

# MD Reader — repository instructions

MD Reader (`io.github.stopcran.mdreader`) is an offline-first Android reader for Markdown files and GitHub repositories. Apache-2.0. Requirements: [docs/REQUIREMENTS.md](../docs/REQUIREMENTS.md). Decisions and invariants: [docs/DESIGN.md](../docs/DESIGN.md).

Topic rules live in `.github/instructions/*.instructions.md`, matched by the `applyTo` glob in each file's frontmatter. Before creating, editing or reviewing changes to a matching file, explicitly read every matching instruction file; do not assume the runtime injects its body (#15, L-041). Procedures live in `.github/skills/`. Read-only review profiles live in `.github/agents/`; routing and report contract in [docs/review-agents.md](../docs/review-agents.md).

## Layout

Pure Kotlin/JVM `:core` owns domain logic (`core/src/main/kotlin`); Android `:app` owns Compose + Material 3, Room and platform integration (`app/src/main/kotlin`). Markdown parsing/source mapping is in `core.markdown`; the standalone Compose reader takes text and opaque source identity without storage dependencies. Source loading and the persistent offline store are separate from rendering and later reading-state/navigation. Dependencies: `gradle/libs.versions.toml`. (#3, #4, #5)

## Build and test

JDK 17 and Android SDK 36; use the wrapper. Canonical validation commands
(PR template, `pr-workflow` skill and CI link here or mirror these):
- Full gate: `.\gradlew.bat detekt :core:test testDebugUnitTest assembleDebug lintDebug assembleRelease`
- SDK-free core: `.\gradlew.bat -PcoreOnly :core:check`

CI checks: **Build**, **Core (SDK-free)**. Install/emulator and release details:
[README](../README.md), [release guide](../docs/RELEASE.md), `android-emulator` skill. (#3)

## Work flow

1. Every change belongs to a GitHub issue in this repo. Out-of-scope findings are proposed as follow-ups in your report or on the PR, not made as drive-by edits; only the owner or the coordinator files new issues (#83).
2. One issue → one branch in its own **git worktree** → one session (nested under a coordinator session for long multi-item work) → one PR into `main` with `Closes #N`.
3. Independent review runs in a **separate nested session** that drives the profiles in `.github/agents/`. The author session does not review its own PR. Findings are adjudicated on the PR.
4. Merge to `main` when the gates pass. Always aim to merge; before ending a session, explicitly flag any uncommitted, unpushed, unreviewed or unmerged work.

Commands and details: `.github/skills/pr-workflow/SKILL.md`.
Multi-item coordination and post-merge reflection: `.github/skills/coordinator/SKILL.md` (#19).

## Merge gates

- PR links its issue and completes `.github/pull_request_template.md`: validation evidence, what was **not** tested on a real device, review record.
- Build, tests, Android lint errors and Detekt pass; CI **Build** and **Core (SDK-free)** are green.
- Independent review findings are fixed, or explicitly deferred to a tracked issue.
- `docs/DESIGN.md` is updated when a decision or invariant changes.

## Parallel work

Expect other sessions working on this repo at the same time. Before starting an issue, check open PRs and branches for it and comment on the issue that you took it. Never edit another session's worktree, branch or PR; never force-push a branch you do not own; update your branch from `main` before merging; keep PRs small.

## Identity

Use only the **stop-cran** GitHub account for commits, pushes, issues, PRs, comments and reviews, even when another account is the CLI or tool default. Commit signing comes from local git config; never disable or bypass it.

## Housekeeping

- Stop Android emulators you started as soon as you no longer need them; they are memory-heavy. Never stop emulators or AVDs owned by other sessions.
- After merge, the coordinator archives the finished nested session (removing its worktree); GitHub deletes the merged head branch.
- Keep scratch files out of the repo.

## Lessons

When an instruction, skill or agent profile misled you or was missing, log it in [docs/skill-lessons.md](../docs/skill-lessons.md) in its format. Instruction changes cite the linked issue or a lesson entry, with the owner decision recorded.

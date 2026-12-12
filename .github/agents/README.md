# Review agents

Read-only review profiles for independent PR review. Run them in a **separate nested session** from the author session (see `.github/skills/pr-workflow/SKILL.md`). Each profile only reads and searches; it never edits, commits or comments on GitHub — the reviewing session posts the consolidated report as stop-cran.

## Routing

Pick every facet the diff touches; most PRs need one or two.

| Diff touches | Profile |
|---|---|
| Reading position, navigation history/back stack, session restore, Room schema/migrations, document identity | `reading-state-review` |
| Document text, fetched bytes, URL/link parsing and resolution, GitHub URLs, intents, external link handling | `content-safety-review` |
| Composables, gestures (tap/long-press/drag), edge drawer vs Back, full screen, themes, lifecycle/rotation/process death | `ui-gestures-review` |
| Network fetch, caching, offline store, refresh failure, images | `offline-network-review` |
| `.github/**` instructions, skills, agents, templates, `docs/skill-lessons.md` | `instructions-review` |

Gradle/CI-only diffs: no dedicated profile yet; the reviewer checks them against `.github/instructions/gradle-build.instructions.md`.

## Handoff (reviewer session input)

- PR number and base (`main`), issue number and its acceptance criteria.
- Facets selected from the table above, with reason.
- What the author validated and what was not tested (from the PR body).

## Report contract (every profile)

```
Facet: <profile name>
Verdict: approve | changes requested
Findings:
1. [blocker|major|minor] <file:line> — <problem>. Evidence: <what in the diff/requirements shows it>. Suggested fix: <short>.
Not checked: <what this profile could not verify, e.g. device behavior>
```

Rules: report only concrete, evidenced problems against the diff and `docs/REQUIREMENTS.md` / `docs/DESIGN.md`; no style nits; say "no findings" when there are none. The author adjudicates each finding on the PR (fixed / deferred to issue #N / rejected with reason).

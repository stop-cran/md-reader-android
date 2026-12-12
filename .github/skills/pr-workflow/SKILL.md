---
name: pr-workflow
description: Use when starting, pushing, opening, reviewing or merging work on a GitHub issue in stop-cran/md-reader-android — creates a worktree and session per issue, enforces the stop-cran identity, opens the PR, runs independent nested review and merges to main.
---

# Work item → PR → merge

Steps run in PowerShell on Windows. `<N>` is the issue number, `<PR>` the PR number. This route is the default: deviate only within the rules of `.github/copilot-instructions.md`, say why in the PR, and log what did not fit in `docs/skill-lessons.md`.

## 1. Start

- Read the issue and its parent roadmap (`gh issue view <N> -R stop-cran/md-reader-android`); its acceptance criteria are the contract.
- Check that nobody else has the item: open PRs (`gh pr list -R stop-cran/md-reader-android --search "<N>"`), remote branches, issue comments. Then comment on the issue that you started.
- Work in a dedicated worktree. In the Copilot desktop app, a nested worktree session per issue creates the worktree and branch. Manually:
  `git worktree add ..\md-reader-android-<N>-<slug> -b <N>-<slug> origin/main`
- Never reuse another session's worktree or branch.

## 2. Identity (stop-cran only)

- Commit identity and signing come from local git config selected by the remote URL. The display name is not a stop-cran marker; check e-mail and signing:
  `git config user.email` → the stop-cran address (`stop-cran@…`), `git config commit.gpgsign` → `true`.
  After the first commit: `git log -1 --format='%ae %G?'` → stop-cran address and `G`. Never pass `--no-gpg-sign` or override identity settings.
- If signing fails with "No agent running", start `gpgconf --launch gpg-agent` in a detached shell and retry. If signing waits on the passphrase prompt, the owner is away: stop and report; do not work around it.
- Before any `gh` call or push in the shell:
  ```powershell
  $env:GH_TOKEN = (gh auth token --user stop-cran)
  gh api user --jq .login   # must print stop-cran
  ```
- Built-in tools that create issues/PRs/comments may act as another account; use `gh` with the token above.

## 3. Push

`git -c credential.helper= -c "credential.helper=!gh auth git-credential" push -u origin <branch>`

## 4. Open the PR

- `gh pr create -R stop-cran/md-reader-android --base main --title "<title>" --body-file <file>`; body follows `.github/pull_request_template.md` and contains `Closes #<N>`.
- Validation evidence (#3): run `.\gradlew.bat detekt :core:test testDebugUnitTest assembleDebug lintDebug assembleRelease` and `.\gradlew.bat -PcoreOnly :core:check`; record each result, emulator evidence and real-device limitations. CI checks are **Build** and **Core (SDK-free)**.

## 5. Independent review (separate nested session)

The author session never reviews its own PR. The coordinator (or author) starts a nested session whose prompt names the PR, the issue and the facets from the routing table in `docs/review-agents.md`. That reviewer session runs as the default agent and:

1. Refreshes the base, then checks out the PR head: `git fetch origin main` followed by a separate `git fetch origin pull/<PR>/head`, then `git switch --detach FETCH_HEAD`; stop if either fetch fails. Keep the fetches separate so `FETCH_HEAD` is the PR head (#12). Records `git rev-parse HEAD` as the reviewed SHA.
2. Writes the patch outside the repo: `git diff origin/main...HEAD > $env:TEMP\pr-<PR>.patch`.
3. Invokes each selected profile in `.github/agents/` as a subagent with the handoff from `docs/review-agents.md` (patch path, head SHA, acceptance criteria, PR validation notes).
4. Consolidates the reports, adds `Reviewed: <sha>`, and posts with `gh pr review <PR> -R stop-cran/md-reader-android --comment --body-file <file>` (as stop-cran).

The author adjudicates every finding on the PR (fixed / deferred to new issue / rejected with reason). If the head changes, request a delta review of the new SHA.

## 6. Merge and clean up

- Merge only when the gates in `.github/copilot-instructions.md` hold: `gh pr merge <PR> -R stop-cran/md-reader-android --squash`. Do not pass `--delete-branch`: the repo deletes head branches on merge, and the local checkout of `main` fails inside a worktree.
- The coordinator archives the finished nested session (this removes its worktree). Only manually created worktrees are removed with `git worktree remove <path>`, run from outside them.
- Shut down any emulator this session started.
- Before ending any session, report uncommitted, unpushed, unreviewed or unmerged work explicitly.

## 7. Coordinator sessions

For multi-item work (e.g. a roadmap stage), one coordinator session creates one nested session per issue, respecting the dependencies in the roadmap, runs independent items in parallel, arranges reviews and merges, archives finished sessions and keeps the roadmap checklist current.

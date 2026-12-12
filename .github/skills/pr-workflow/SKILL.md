---
name: pr-workflow
description: Use when starting, pushing, opening, reviewing or merging work on a GitHub issue in stop-cran/md-reader-android — creates a worktree and session per issue, enforces the stop-cran identity, opens the PR, requests independent nested review and merges to main.
---

# Work item → PR → merge

Steps run in PowerShell on Windows. `<N>` is the issue number, `<slug>` a short kebab-case name.

## 1. Start

- Read the issue and its parent roadmap (`gh issue view <N> -R stop-cran/md-reader-android`); its acceptance criteria are the contract.
- Work in a dedicated worktree. In the Copilot desktop app, create a nested session (worktree workspace) per issue; it creates the worktree and branch. Manually:
  `git worktree add ..\md-reader-android-<N>-<slug> -b <N>-<slug> origin/main`
- Never reuse another session's worktree or branch.

## 2. Identity (stop-cran only)

- Commit identity and signing come from the local git config (selected by the remote URL). Before the first commit verify: `git config user.name` → `stop-cran`, and signing is enabled. Never pass `--no-gpg-sign` or override the identity.
- If signing fails with "No agent running", start `gpgconf --launch gpg-agent` in a detached shell and retry. If signing waits on the passphrase prompt, the owner is away: stop and report; do not work around it.
- Before any `gh` call or push in the shell:
  ```powershell
  $env:GH_TOKEN = (gh auth token --user stop-cran)
  gh api user --jq .login   # must print stop-cran
  ```
- Built-in tools that create issues/PRs/comments may act as a different account; use `gh` with the token above instead.

## 3. Commit and push

- Commit messages end with the trailer `Co-authored-by: Copilot App <223556219+Copilot@users.noreply.github.com>` when an agent authored the change.
- Push with the stop-cran token as the credential:
  `git -c credential.helper= -c "credential.helper=!gh auth git-credential" push -u origin <branch>`

## 4. Open the PR

- `gh pr create -R stop-cran/md-reader-android --base main --title "<title>" --body-file <file>` with a body following `.github/pull_request_template.md` and containing `Closes #<N>`.
- Validation evidence: <!-- TODO(#3): list the build/test/lint commands to run before opening a PR. -->

## 5. Independent review

- The author session does not review its own PR. The coordinator (or author) starts a **separate nested session** with the handoff in `.github/agents/README.md` and the facets from its routing table.
- The reviewer posts the consolidated report on the PR as stop-cran. The author adjudicates every finding (fixed / deferred to new issue / rejected with reason).

## 6. Merge and clean up

- Merge only when the gates in `.github/copilot-instructions.md` hold: `gh pr merge <PR> -R stop-cran/md-reader-android --squash --delete-branch`.
- Then remove the worktree (`git worktree remove <path>`), delete the local branch, shut down any emulator this session started.
- Before ending any session, report uncommitted, unpushed, unreviewed or unmerged work explicitly.

## 7. Coordinator sessions

For multi-item work (e.g. a roadmap stage), one coordinator session creates one nested session per issue, respecting dependencies listed in the roadmap, runs independent items in parallel, arranges reviews and merges, and keeps the roadmap checklist current.

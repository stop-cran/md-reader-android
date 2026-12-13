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

- **Preflight, immediately before `gh pr create`** (kickoff text or a compacted summary may be stale):
  - Re-read the issue body and comments (`gh issue view <N> -R stop-cran/md-reader-android --comments`) for its publication order and owner decisions, including any review required before publication (see [substantive guidance changes](../../../docs/review-agents.md#substantive-guidance-changes)) and any owner approval the issue requires in addition.
  - `git remote get-url origin` identifies `github.com/stop-cran/md-reader-android`; `git ls-remote --exit-code origin refs/heads/<branch>` returns exactly one ref whose full SHA is the commit you intend to publish.
  - When the issue requires review before publication: that SHA equals the reviewed SHA, the required reports name it, and `git fetch origin main` followed by `git rev-parse FETCH_HEAD` equals the base recorded with the reviewed snapshot. If either moved, reconcile and get the required review for the new head first.
  - When the issue requires owner approval before publication: the recorded approval names that SHA; otherwise obtain it for that head. If the issue requires approval after review, the approval must also come after the required reviews of that head and base.
  - If any of these reads or fetches fails or disagrees, stop and report; do not publish. (#32, L-022)
- `gh pr create -R stop-cran/md-reader-android --base main --head <branch> --title "<title>" --body-file <file>`; body follows `.github/pull_request_template.md` and contains `Closes #<N>`.
- Validation evidence (#3): run the full gate and SDK-free core commands from [Build and test](../../copilot-instructions.md#build-and-test); record each result, emulator evidence and real-device limitations. On this host, run Gradle under the limits, grant, run reports and flags in [coordinator](../coordinator/SKILL.md) step 4 (#68).
- Detekt pre-check for Kotlin changes, before each Gradle run or grant request; the limits it checks are in `kotlin-compose.instructions.md`. It prints upper bounds per changed file (`Lines` counts physical lines; `Funs` counts every `fun` word, so at 11 or more count per scope), the final newline and top-level declarations (`TopLevel` is a heuristic: it can miss a declaration that follows, on the same line, the closing `)` of a multi-line or deeply nested annotation, a qualified annotation, or an annotation whose string contains a parenthesis, and it can list column-0 words from comments or raw strings); check function length by eye. Run it from any directory in the worktree; it returns there, and it throws if `origin/main` cannot be fetched or has no merge base, rather than printing an empty table (#83):
  ```powershell
  Push-Location (git rev-parse --show-toplevel); try { git fetch -q origin main; if ($LASTEXITCODE) { throw 'git fetch origin main failed' }; $b = git merge-base origin/main HEAD; if (-not $b) { throw 'no merge base with origin/main' }
  @(git diff --name-only --diff-filter=d $b -- '*.kt') + @(git ls-files --others --exclude-standard -- '*.kt') | % { $t = [string](Get-Content -Raw -LiteralPath $_); [pscustomobject]@{ File = $_; Lines = [regex]::Matches($t, "`n").Count; Funs = [regex]::Matches($t, '\bfun\b').Count; FinalLF = $t.EndsWith("`n"); TopLevel = ([regex]::Matches($t, '(?m)^(?:@\w+(?:\((?:[^()\n]|\([^()\n]*\))*\))?\s+|\w+[ \t]+)*(?:class|object|interface)[ \t]+(\w+)') | % { $_.Groups[1].Value }) -join ',' } } | Format-Table -AutoSize } finally { Pop-Location }
  ```
- Keep evidence durable and SHA-scoped: name the full SHA each result describes, with the method (commands or steps) and the observed result, on the PR or issue. Files kept only in a session (screenshots, logs) are not durable review evidence and cannot be the sole evidence; describe what they showed. Attach media only when it adds something and contains nothing private. (#32, L-030)

## 5. Independent review (separate nested session)

For substantive guidance changes, use the additional
[two-review contract](../../../docs/review-agents.md#substantive-guidance-changes).

The author session never reviews its own PR. The coordinator (or author) starts a nested session whose prompt names the PR, the issue and the facets from the routing table in `docs/review-agents.md`. That reviewer session runs as the default agent and:

1. Refreshes the base, then checks out the PR head: `git fetch origin main` followed by a separate `git fetch origin pull/<PR>/head`, then `git switch --detach FETCH_HEAD`; stop if either fetch fails. Keep the fetches separate so `FETCH_HEAD` is the PR head (#12). Records `git rev-parse HEAD` as the reviewed SHA. For a required pre-publication review (no PR yet), fetch `origin <branch>` instead of the PR ref, `git switch --detach <full SHA>` and stop if `FETCH_HEAD` differs from it; use `issue-<N>` in the patch name and return the report for recording on the issue instead of step 4's PR post.
2. Writes the patch outside the repo: `git diff origin/main...HEAD > $env:TEMP\pr-<PR>.patch`.
3. Saves the PR body verbatim outside the repo, then invokes each selected profile in `.github/agents/` as a subagent with the handoff from `docs/review-agents.md` (patch path, head SHA, acceptance criteria, PR body snapshot). Bounded probes follow [Reviewer-session probes](../../../docs/review-agents.md#reviewer-session-probes).
4. Consolidates the reports, adds `Reviewed: <sha>`, and posts with `gh pr review <PR> -R stop-cran/md-reader-android --comment --body-file <file>` (as stop-cran). The verdict goes in the body: stop-cran also authored the PR, and GitHub does not let an author approve its own PR.

The author adjudicates every finding on the PR (fixed / deferred to issue #N / rejected with reason). If the head changes, follow [Delta review](../../../docs/review-agents.md#delta-review), including its rebase-only carry-forward conditions. After approval the author does not push to the approved head unless the coordinator or owner asks; any new head needs the review and owner confirmation its route requires. (#23, L-017)

## 6. Merge and clean up

- A failed required check blocks merge until it passes on the head being merged. Record the run link, failing step and observed error on the PR, and classify it as infrastructure (e.g. a dependency download returning HTTP 429 before code checks ran), a code finding, or unknown when the cause is not established. An infrastructure failure is not a code defect, but it is not a pass either. Do not re-run merely to get a green result: a re-run needs evidence that it can help **and** either the owner's approval for this case or an owner-approved policy for that check; record it as another observation, not a fix. (#32)
- Merge only when the gates in `.github/copilot-instructions.md` hold: `gh pr merge <PR> -R stop-cran/md-reader-android --squash --match-head-commit <full SHA the gates and any approval cover>`, so a later push cannot be merged unchecked. Do not pass `--delete-branch`: the repo deletes head branches on merge, and the local checkout of `main` fails inside a worktree.
- Owner merge approval: when a merge needs the owner's approval (substantive guidance, an issue or kickoff that requires it, or a merge outside the coordinator's delegation), whoever receives it (usually the coordinator) records it on the PR immediately as an owner-decision comment quoting the approval and naming the PR and the full head SHA it approves; a Desktop-form approval is labelled as such, per the [owner-decision policy](../../../docs/skill-lessons.md#triage-and-follow-up). Immediately before merging such a PR, check that this comment exists for the current head (`gh pr view <PR> -R stop-cran/md-reader-android --json headRefOid,comments`) and pass that SHA to `--match-head-commit`; if the comment is missing or names another head, do not merge. A session's memory or summary of an approval is not the record. (#68)
- Before archival, the coordinator collects the task-specific read-only reflection and preserves findings using [coordinator](../coordinator/SKILL.md). (#19)
- `archive_session` works only on sessions the caller created or coordinates. A session is eligible only when it is finished, its reports are recorded on the PR or issue, and it has no ongoing or persistent work, unmerged open PR, active Agent merge or automation; otherwise keep it and state why. Whoever started a reviewer session archives it at their own closeout after the PR merges or closes, not when the review is posted: a delta review may still need it, including after a rebase that does not qualify for carry-forward. A child does this for its own reviewer sessions, because the coordinator cannot archive them, and its closeout report lists each one as archived or kept with the reason (#68). Then the coordinator archives the finished nested session under the same check (this removes its worktree). Only manually created worktrees are removed with `git worktree remove <path>`, run from outside them. (#32)
- Shut down any emulator this session started.
- Before ending any session, report uncommitted, unpushed, unreviewed or unmerged work explicitly.

## 7. Coordinator sessions

Use [coordinator](../coordinator/SKILL.md) for multi-item orchestration,
child plan checks, resource coordination and post-merge reflection. (#19)

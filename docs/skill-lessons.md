# Skill and instruction lessons

Feedback log for `.github/copilot-instructions.md`, `.github/instructions/`, `.github/skills/`, `.github/agents/` and `docs/review-agents.md`. Add an entry whenever an instruction misled an agent, was missing, or a review exposed a gap. Changes to those files cite the linked issue or an entry here, with the owner decision recorded.

## Entry format

```
### L-NNN <short title> (YYYY-MM-DD)
- Skill/file: which skill, instruction or agent file.
- Observed: what happened (session/PR/issue link); distinguish actual use, read-only inspection and unverified inference.
- Expected: what should have happened.
- Proposed: concrete change to that file.
- Evidence: logs, diff, review finding.
- Owner decision: pending | accepted | modified | deferred | rejected — reason, by stop-cran, durable anchor; do not infer consent from a coordinator relay.
- Outcome: applied (PR/commit where to confirm) | not applied (pending | deferred to #N | rejected) — reason.
- Later effect (later_effect): at the next relevant edit/review, record recurrence or improvement with evidence, or unknown and why.
```

## Triage and follow-up

This policy is grounded in #19. Any session may still log a misfit from its own
task in its own PR, per the repository Lessons rule. Post-merge reflection is
read-only: the reflecting child reports evidence and the coordinator records every
substantive finding not already logged, using the entry format above. Before a
guidance PR carries an entry into this file, preserve its report on the
originating issue with a link to this destination and a pending/deferred state.
Do not lose reports when archiving sessions or use transient session files as
the only evidence.

- Classify the discrepancy before proposing a rule: instruction not followed,
  defective tool/false promise, unmet requirement despite compliance, missing
  recurring guidance, obstructive/unused rule, changed dependency, or transient
  environment/single-input fact. Correct compliance or the tool where needed;
  propose removing obstructive rules. A transient failure stays a project note.
- Defer small, inconclusive or single-use suggestions unless strong reasoning or
  risk warrants action. Prefer a second independent real use before generalizing.
  This is repository policy, not an upstream fixed two-case requirement or proof
  of causation. Reading the same text twice is not two real uses.
- Do not defer enforcing safety, identity, correctness or other hard boundaries
  to wait for recurrence. Strongly evidenced bugs likewise need no second case.
  Fix product defects on their own track; a pending guidance change is not a
  product merge prerequisite or permission to ignore an existing boundary.
- Accumulate deferred findings; create a separate guidance issue/PR when the
  evidence justifies a batch. Guidance PRs, reflections and their reviews never
  block an otherwise-ready product PR. Substantive changes, as defined in the
  [two-review contract](review-agents.md#substantive-guidance-changes), require
  the owner's explicit approval and that contract. The
  coordinator may record wording-only fixes, as defined there, without new
  substantive owner approval.
- Record the owner's decision and reason independently from outcome: approval
  does not mean applied; a deferred proposal is not rejected; an applied change
  needs an anchor where it can be confirmed. If approval came through a Desktop
  form, record that context honestly on the issue; never invent a GitHub approval.
  Record a decision as a comment on the affected issue before DESIGN, a PR, a
  lesson or a child cites it, and cite that comment; a coordinator relay is not
  itself the record. (#23, L-016)
- At the next edit/review of the affected guidance, find its earlier entries,
  including pending/deferred ones. Append a dated sub-bullet to each earlier
  entry's Later effect with the new use and recurrence/effect and an anchor, or
  "unknown" with the missing evidence. Do not rewrite an old observation or
  treat approval/merge as evidence of improvement.

## Entries

### L-001 Customization formats written without live doc access (2026-12-12)
- Skill/file: all of `.github/` added by #2.
- Observed: the authoring session for #2 could not read GitHub Copilot docs or the reference repo (tool permissions), so formats came from prior knowledge. It also shipped an identity check on `user.name`, a `README.md` inside `.github/agents/` and a review flow read-only profiles could not execute.
- Expected: formats and procedures verified against docs and the working Kanji setup.
- Proposed: independent `instructions-review` verifies formats; fix the review findings.
- Evidence: independent review on PR #11 (head `cd4f9cc`): formats verified against current docs (`applyTo`, `SKILL.md` `name`/`description`, `.agent.md` `description` + `tools`); 1 blocking + 5 should-fix + 8 nits.
- Owner decision: #16 helper and SKILL changes (live verification, review nits, fingerprint step): pending owner approval of the reviewed snapshot; the live unauthorized check is [deferred to #41][issue-16-defer-41]. Earlier: pending for the historical PR #11 fixes; a coordinator relay alone is not evidence of owner acceptance. #12: the scope comes from the issue. Aborting on a failed emulator ownership check and retrying on a new free port was chosen by stop-cran in a Desktop `ask_user` form in the #12 authoring session on 2026-12-12; that answer is not visible on GitHub. The process-and-port ownership check added after review 6311290234 is an implementation choice.
- Outcome: #16 not applied (pending owner approval and merge). Earlier: PR #11 fixes applied (second commit); historical owner acceptance remains unverified. #12 (PR #13) refreshes `origin/main` before the review fetch, adds `android-emulator/owned-emulator.ps1` (launched PID + port ownership + AVD name before any app command or `emu kill`; after review 6311350915 a qemu child is trusted only if named `qemu-system-*` and created after the launcher, its PID + creation time are recorded to a file before the boot wait, start errors/interruptions stop only that recorded pair, and a qemu surviving its launcher is stopped through the record or reported) and corrects this record.
- Later effect (2026-12-12, base `fac29bb`). Observed:
  - #12 authoring session: both repository skills appear in the available-skills list with project locations; `pr-workflow` loaded from the worktree, including the #12 edit; all five review profiles are exposed as task-tool agent types; all four path-scoped instruction mappings are listed in context.
  - Independent review session for PR #13: both repository skills loaded from the merged baseline, and the `instructions-review` profile ran.
  - Not verified: Desktop customization-screen listings, the other four review profiles running, and whether Desktop applies a scoped instruction body automatically on a matching path (only mappings were seen; bodies were read manually). The last item stays OPEN, tracked by #15.
  - Emulator helper: validated only by mocks and read-only checks against another session's emulator (only `emu avd name` sent). PENDING: a live full boot, `Stop-OwnedEmulator` on an owned instance, and a same-AVD/same-port losing launch (whether the loser exits is expected, not observed). Accepted for merge because the checks fail closed; to be run at #3's first use of the script or in a follow-up issue, with the result recorded here.
  - Live verification in #4 on 2026-12-12, scaffold base `846644b` (#16):
    process-scoped `ANDROID_AVD_HOME=D:\Copilot\md-reader-android\avd` and
    `ANDROID_EMULATOR_HOME=D:\Copilot\md-reader-android\emulator`;
    `Start-OwnedEmulator -Avd MdReader_API35 -RecordPath <this session's emulator.json> -BootTimeoutSec 600`
    returned `emulator-5554`, launcher PID 13572, qemu PID 11796, both created
    at 08:11. `Test-OwnedEmulator` returned True and `sys.boot_completed` was 1.
    A second helper start with a distinct record path rejected the running AVD
    with "AVD MdReader_API35 is already running; choose an AVD that is not running."
    The first record still verified True and boot_completed remained 1.
    This proves the preflight losing-start path, not a simultaneous AVD-lock/
    port race or cleanup after an already-launched loser; those remain unverified.
    The instance installed and displayed the #4 reader. At 08:35,
    `Stop-OwnedEmulator` completed, `adb devices` was empty and both recorded
    process identities were absent. No foreign instance was stopped.
    Later evidence includes Android system-service restarts during host memory
    pressure; boot ownership is not a guarantee of emulator performance.
    Non-blocking helper nits in #16 were left unchanged.
  - 2026-12-12, #19 inspection: read-only; no helper or loading checks were run by #19. The #4 live verification above is that use; #19 adds no new evidence.
  - 2026-12-12, #23 triage: the [#5 author reflection][ref-5-author] reports reuse of an authorized AVD after a fresh AVD timed out at a debugging prompt. That is not evidence of a losing-launch race or raw `unauthorized` handling; the latter remains unverified and is tracked in [#25][issue-25].
  - 2026-12-12, #23 guidance edit (`pr-workflow` step 5): PR #18 and PR #24 reviewer sessions used step 5 with the stop-cran comment-only route; neither reported a loading or fetch failure beyond L-010. Desktop customization listings and scoped-body application (#15) remain unverified.
  - 2026-12-12, #25: #5's fresh Play Store AVD was blocked on adb authorization, not a slow boot; see L-034 and L-040. The new checks use mocked adb/process operations only. No emulator was launched, so #16's remaining live verification and nits are unchanged.
  - 2026-12-12, #15: a fresh Desktop session saw the `applyTo` mappings but no scoped instruction bodies, before or after matching-path reads; edit triggers and platform-wide behavior are unverified. Recorded and handled in L-041.
  - 2026-12-12, #16 live verification in a coordinator-granted exclusive window. The probes dot-sourced helper blob `d05f88d` (this worktree's `owned-emulator.ps1` as committed in `b81eaf8`, rebased unchanged as `7e53290`; base `9176276` lacks it). Run 3's command line names the worktree helper. Runs 1-2 (18:08-18:17) followed that commit (17:03) with the helper unchanged, so they used the same blob by timing; their logs were not kept. The cleanup fixes after review A/B are mock-only. AVD: known-authorized `MdReader_API35` on D: with the process-scoped variables above, 1536 MB guest. Scratch probe scripts in the session folder drove the helper; an `adb` wrapper recorded every adb call.
    - Run 1: `Start-OwnedEmulator -BootTimeoutSec 600` returned `emulator-5554` (launcher 1276, qemu 23040) after 223 s. `Test-OwnedEmulator` returned True and `sys.boot_completed` was 1. A second start with a distinct record path was rejected in preflight with "AVD MdReader_API35 is already running". It sent only `devices` and `-s emulator-5554 emu avd name` and wrote no loser record. The first instance stayed owned with boot_completed=1. `Stop-OwnedEmulator` sent `emu avd name` and then `emu kill`; the serial, both recorded processes and both port listeners were gone.
    - Run 2, a staged sequential loser: a fresh boot returned `emulator-5554` (launcher 24412, qemu 7944) after 163 s. After that boot, inventory was replaced with an empty list in this probe process only, so a second same-AVD launch got past preflight. It took the next free port, `emulator-5556` (launcher 22944, qemu 25472), exited after 13 s (cause presumed AVD lock; emulator output was not captured), and the helper threw "emulator process exited". It sent no adb command to either serial and left no loser process or listener. The first instance kept ownership and boot_completed=1. After `Stop-OwnedEmulator`, `adb devices` was empty and ports 5554-5557 were free. Two of the emulator's own `emulator -kill 7944 -sleep 20` watchdogs exited by themselves.
    - Procedure gap in runs 1 and 2: each probe checked for no emulator process and an empty `adb devices` only before its first start. Free RAM (about 2.9 GB) was read once, outside the probes. Run 2's loser start had neither check, because its inventory was deliberately replaced. The coordinator requires both checks before every start, so run 3 repeated run 2 with them scripted.
    - Run 3, run 2 repeated with checks before each start: before the winner, 4864 MB was free and `adb devices` was empty. The winner returned `emulator-5554` (launcher 23120, qemu 23908) after 87 s. Before the loser, 2649 MB was free and `adb devices` listed only `emulator-5554`. The loser `emulator-5556` (launcher 22956, qemu 1600) exited after 12 s (cause presumed AVD lock; not captured), sent no adb command and left no process or listener. The winner stayed owned with `sys.boot_completed`=1. After `Stop-OwnedEmulator`, `adb devices` was empty, the recorded processes were absent and ports 5554-5557 had no listeners. Two `emulator -kill 23908 -sleep 20` watchdogs then exited by themselves; 5427 MB was free. Start and stop PIDs were reported to the coordinator. Each attempt used a new GUID record directory. Process, listener and adb absence were checked directly, not with #32's exact cleanup-check script.
    - Not run live: a simultaneous same-port/same-AVD race; unauthorized transport, debounce and its cleanup (needs owner-authorized unapproved userdata; deferred by the owner to [#41][issue-41] ([decision][issue-16-defer-41]); unverified live); Ctrl+C before the first save (mocks for the current code; an earlier in-process `PowerShell.Stop()` probe at 17:00 on the pre-commit worktree showed baseline 0 cleanups vs. 1 with the recovered launcher identity, but predates `b2fdb32`'s cleanup restructuring); the port-ownership rechecks and cleanup-time record errors (mocks).

### L-002 Coordinator reflection and separate guidance track (2026-12-12)
- Skill/file: `coordinator`, `pr-workflow`, maintenance instructions and review contract.
- Observed: read-only inspection for #19 found only a one-paragraph coordinator route and no task-specific reflection template. L-001 already separates observed loading from unverified behavior; this is precedent for evidence labeling, not proof the new workflow improves delivery.
- Expected: preserve completed-task evidence before archival without making product PRs wait for guidance work.
- Proposed: an on-demand coordinator skill, contextual read-only reflection, explicit triage/follow-up and independent substantive-guidance reviews.
- Evidence: #19 scope/acceptance; owner publication-order and installed-skill dependency decision recorded in https://github.com/stop-cran/md-reader-android/issues/19#issuecomment-7647803681; original route at commit `846644bf01946a5bc2af6ff3ce085c7d6d3d473f`, `.github/skills/pr-workflow/SKILL.md`, section 7. Filled-prompt trial (not a live child response or run) against real #3 / PR #17 events: https://github.com/stop-cran/md-reader-android/issues/19#issuecomment-7647866083. Desktop tool names and parameters in the coordinator skill were checked against exposed schemas on 2026-12-12 by the #19 author and round-1 Review A; Review B checked names only; none were executed. The `base_branch` default and owner-only repository-trust decisions come from those tool contracts; "no machine-wide parallelism limit without evidence" is author inference, not an observed failure. These are inspection/requirements evidence, not an observed reflection run.
- Owner decision: accepted — stop-cran approved the plan in a [Desktop form](https://github.com/stop-cran/md-reader-android/issues/19#issuecomment-7648130078) and approved reviewed snapshot `b37cabcf6151f2ab094977348eab0434576d1b00` [for publication](https://github.com/stop-cran/md-reader-android/issues/19#issuecomment-7648327393). The rebase onto #4 renumbered the design entry, reordered L-001 sub-bullets, reworded #19's L-001 note to say it adds no new evidence, and updated this owner-decision record ([adjudication][pr22-rebase]). Stop-cran [confirmed the rebased head](https://github.com/stop-cran/md-reader-android/pull/22#issuecomment-7648473892) `a648bafffb48adece2ada788c32bc7df6fa02ef7` in a Desktop form and [authorized merge separately](https://github.com/stop-cran/md-reader-android/pull/22#issuecomment-7648494951). These were not GitHub reviews.
- Outcome: applied — [PR #22][pr22] merged as `62231a69011185c6bb23ba880b18637ac0fa704d`. The stale pending status and incomplete rebase wording were corrected as record-only follow-up in [#23][ref-19].
- Later effect (later_effect): unknown; no subsequent use of the new route yet.
  - 2026-12-12, #23 triage: the `coordinator` skill appeared and loaded in the Desktop session at `47376343943dfafa75577022cab082d9ba44eadf`. The [#19 reflection][ref-19] and the [#5 issue back-link](https://github.com/stop-cran/md-reader-android/issues/5#issuecomment-7651138764) show the reflection and recording route in use. The end-to-end reflection-to-archive outcome and effect on delivery remain unknown; this session did not observe archival.
  - 2026-12-12, #23 guidance edit (review contract, `pr-workflow` step 5): the substantive-guidance two-review route is being used for this batch's pre-publication review; its outcome will be recorded on #23. Effect on delivery still unknown.
  - 2026-12-13, #68: the coordinator step 4 sentence against a machine-wide limit without evidence and owner approval, which this entry's evidence called author inference, is replaced by owner-approved host limits (L-049). Effect unknown.

### L-003 Tie PR-body evidence to the reviewed SHA (2026-12-12)
- Skill/file: `docs/review-agents.md`, Handoff.
- Observed: PR #18's content-safety profile lacked the validation and not-tested sections (R1). PR #24 passed the complete body to all profiles; it helped expose unsupported claims, but the reviewer reports the body was stale between pushes.
- Expected: every profile can distinguish evidence for the reviewed head from older or unverified claims.
- Proposed: require a verbatim PR body snapshot (issue validation comment before publication) alongside the patch. State the SHA the author says the evidence describes; mark unknown or mismatched evidence as such and identify which claims need reconfirmation. Have `pr-workflow` link to this handoff contract.
- Evidence: [#23 body, R1][batch]; [PR #24 initial review][pr24-initial] and [reviewer reflection][ref-24-review].
- Owner decision: pending — drafted for owner approval in this #23 batch; [#23][batch].
- Outcome: not applied (pending owner approval) — drafted in `docs/review-agents.md` Handoff and `pr-workflow` step 5.3 on the #23 branch.
- Later effect (later_effect): unknown; no revised handoff has been used.

### L-004 Use one severity mapping and classify unrun acceptance (2026-12-12)
- Skill/file: `docs/review-agents.md`, Report contract.
- Observed: two reviewer sessions mapped profile severities by hand; the first reported unrun acceptance separately without a classification rule (R2).
- Expected: consistent severity in the consolidated report and explicit disposition of each unverified acceptance item.
- Proposed: map profile `blocker`/`major`/`minor` to posted `blocking`/`should-fix`/`nit` in the report contract only. An unrun acceptance check is blocking unless the owner explicitly defers it to a tracked issue; distinguish not run from expected to fail, and give evidence for the latter.
- Evidence: [PR #18 first review, Pending items][pr18-initial]; [PR #24 reviewer, proposal a][ref-24-review]. The [#20 deferral][issue-20-owner] was a case decision, not blanket approval of the rule.
- Owner decision: pending — drafted for owner approval in this #23 batch; [#23][batch].
- Outcome: not applied (pending owner approval) — drafted in `docs/review-agents.md` Report contract as one unchanged scale (no remapping) with the unrun-acceptance rule.
- Later effect (later_effect): unknown; no review has used a revised contract.

### L-005 Define a SHA-scoped delta review (2026-12-12)
- Skill/file: `docs/review-agents.md`, Handoff and substantive review contract; `pr-workflow` links there.
- Observed: the trigger exists but the procedure is unspecified (R3). PR #18's delta report cited `d552b33` while GitHub attached it to `43554ac`; the final note reviewed `70416f6`. PR #24 reported its prior and new SHA in each delta and disclosed a direct small-facet check.
- Expected: compare exactly what changed after the last reviewed head; never silently carry a verdict to another SHA.
- Proposed: record the prior review link and both SHAs; inspect the tree diff `prior..head` and any change in base or acceptance evidence. Reroute affected facets and unresolved findings; if continuity with the earlier review cannot be established, request a full review. A comment-only confirmation for a wording-only delta must name what was checked and the new SHA; it must not waive routed review or the two-review contract for substantive guidance.
- Evidence: [#23 body, R3][batch]; [PR #18 first delta][pr18-delta] and [final delta][pr18-final]; [PR #24 final delta][pr24-final].
- Owner decision: pending — drafted for owner approval in this #23 batch; [#23][batch].
- Outcome: not applied (pending owner approval) — drafted in `docs/review-agents.md` Delta review, linked from `pr-workflow` step 5. A direct-facet exception is separate (L-006).
- Later effect (later_effect): unknown; no use of a revised procedure.
  - 2026-12-13, #68: the coordinator reports that PRs #57, #59, #63 and #58 landed after rebases by carrying earlier gate and review results forward under range-diff, compare-diff and CI checks, as the [#43 reflection][ref-43-reflection] proposed. This session did not recheck the per-PR evidence. #68 adds those conditions to Delta review (L-050).

### L-006 Do not infer a direct-review exception from a narrow delta (2026-12-12)
- Skill/file: `docs/review-agents.md`, Rules for every profile.
- Observed: PR #24 round 4 reviewed the narrow UI facet directly and disclosed the departure; current routing does not specify an exception.
- Expected: disclose who performed each check and do not claim profile execution if it did not occur.
- Proposed: keep the current profile route by default. Revisit a disclosed direct-check exception for narrowly scoped product deltas only if a second case shows the need; do not extend it to substantive guidance.
- Evidence: [PR #24 final delta][pr24-final]; [reviewer reflection, proposal g][ref-24-review].
- Owner decision: pending — no owner decision on an exception; [#23][batch].
- Outcome: not applied (deferred to #23) — one departure, no evidence that the default is obstructive.
- Later effect (later_effect): unknown; no second use.

### L-007 Let reviewer sessions test a bounded hypothesis (2026-12-12)
- Skill/file: `pr-workflow`, step 5; review contract points to the recipe without changing profiles' read-only role.
- Observed: a scratch CommonMark probe refuted a stack-overflow finding on PR #18 (R4). PR #24 reports a loopback/JVM harness (artifact), an AOSP glob comparison and a targeted Robolectric layout measurement after an out-of-sandbox attempt failed.
- Expected: where feasible, falsify a plausible finding before posting it; mark an untested hypothesis and do not present it as a measured result.
- Proposed: describe a reviewer-session-only probe: use session scratch or a detached temporary worktree at the reviewed SHA; use local SDK configuration, check RAM and other emulator activity before Gradle, and run only the targeted test or isolated harness. Record input, command, observed result and what it cannot establish; remove only the reviewer's scratch. No project changes, emulator or full gate by default.
- Evidence: [PR #18 first review, Nits][pr18-initial]; [PR #24 reviewer, bounded probes and proposal e][ref-24-review].
- Owner decision: pending — drafted for owner approval in this #23 batch; [#23][batch].
- Outcome: not applied (pending owner approval) — drafted in `docs/review-agents.md` Reviewer-session probes, limited to steps supported by observed runs.
- Later effect (later_effect): unknown; no later probe under the proposed guidance.
  - 2026-12-13, #68: in coordinated work, probes now need a grant for every Gradle run, not only for an emulator or full gate, under the host limits and invocation in coordinator step 4 (L-049). Effect unknown.
  - 2026-12-13, #83: step 5's adjudication wording now says "deferred to issue #N" (L-057); the probe recipe is unchanged. PR #84's reviewers ran host-only probes, with no Gradle or emulator, in their own scratch directories or worktrees. Review A's first delta probed the pre-check regexes, a scratch git repo and the recipe-section hash ([Review A delta][pr84-review-a-delta]). Review B's first delta probed the regexes and the HTTP recipe, and marked the merge-base path as a hypothesis, not run ([Review B delta][pr84-review-b-delta]). Both second deltas reran the pre-check, Review A's also under Windows PowerShell 5.1 and Review B's also on its fetch-failure path in a scratch repo ([Review A second delta][pr84-review-a-delta2], [Review B second delta][pr84-review-b-delta2]). These are uses within one PR; effect unknown.

### L-008 Explain comment-only review without changing identity (2026-12-12)
- Skill/file: `pr-workflow`, step 5.4.
- Observed: `--comment` worked for the stop-cran reviewer because the PR was also authored by stop-cran; the rationale was missing (R5).
- Expected: distinguish an independent session's verdict in the comment body from a GitHub approval.
- Proposed: a wording-only sentence beside `--comment`: put the verdict in the body because the shared GitHub author account cannot approve its own PR.
- Evidence: [#23 body, R5][batch]; [PR #18 final delta][pr18-final].
- Owner decision: pending — wording-only; included in this #23 batch for owner review; [#23][batch].
- Outcome: not applied (pending owner approval) — drafted in `pr-workflow` step 5.4.
- Later effect (later_effect): unknown; no wording change used yet.

### L-009 Profile consolidation needs traceable inputs (2026-12-12)
- Skill/file: `pr-workflow`, step 5.4.
- Observed: PR #18's reviewer log explicitly showed one profile being read; whether any other report was missed is unverified (R6).
- Expected: the consolidated report identifies every profile actually read and used.
- Proposed: if a later consolidation loses traceability, carry each profile's Facet, Reviewed and Verdict header into the consolidated record; do not imply a report was read from its mere existence.
- Evidence: [#23 body, R6][batch]; the [published review][pr18-initial] identifies the facets, not the log-read sequence.
- Owner decision: pending — no owner decision on a report-format addition; [#23][batch].
- Outcome: not applied (deferred to #23) — possible evidence gap, not a confirmed omission.
- Later effect (later_effect): unknown; no verified consolidation omission.

### L-010 Review checkout was blocked in Plan mode (2026-12-12)
- Skill/file: `pr-workflow`, reviewer preparation.
- Observed: checkout/fetch was reportedly blocked once in Plan mode; whether it generalizes to other sessions is unverified (R7).
- Expected: begin a review only after the exact head can be checked out and verified.
- Proposed: if reproducible, note where the reviewer exits Plan mode before checkout; do not prescribe a workaround for permission failures.
- Evidence: [#23 body, R7][batch].
- Owner decision: pending — no owner decision on a mode-specific step; [#23][batch].
- Outcome: not applied (deferred to #23) — single runtime observation.
- Later effect (later_effect): unknown; no matching-mode reproduction.

### L-011 Check host memory before launching an emulator (2026-12-12)
- Skill/file: `android-emulator`, Start; keep coordination in `coordinator`.
- Observed: #4 records an aborted boot with 2.47 GiB free and Android service restarts under pressure (A1; session artifact). #5 reports intentionally holding the heavy gate while an emulator and Gradle were active.
- Expected: distinguish low-memory conditions from AVD ownership or boot failures.
- Proposed: add a manual preflight under Start to check available host RAM and active emulator/build owners; record the conditions and coordinate when constrained. Do not make the reported 2.5 GiB a default or add `-MinFreeMemoryGiB` without more evidenced runs.
- Evidence: [#23 body, A1/A3][batch], L-001 live notes and [#5 author, E1][ref-5-author].
- Owner decision: pending — no recorded owner choice on a preflight or a threshold; [#23][batch].
- Outcome: not applied (pending) — shared resource contention recurred; only one boot failure is documented.
- Later effect (later_effect): unknown; no proposed preflight used.
  - 2026-12-12, #16: free RAM was recorded before each start in run 3 (4864 MB before the first boot, 2649 MB before the loser while one 1536 MB guest ran) and once at about 2.9 GB for runs 1-2; all three boots succeeded (87-223 s). Successful boots at these levels do not establish a threshold; L-001.
  - 2026-12-12, #32: two separate observations. #6 restarted an emulator without telling the coordinator; its timing and reason are not established, so it is not evidence of memory pressure ([#6 reflection][ref-6-reflection]). [PR #31][pr31] records a memory-constrained launch decision for #7. A per-run preflight without a threshold is proposed in L-042; effect unknown.

### L-012 Measure scrolling without conflating host and reader costs (2026-12-12)
- Skill/file: `android-emulator`, optional performance recipe.
- Observed: #4 reports 53.45% jank over 174 frames, p50 48 ms; the build type of the cited capture and the effect of host pressure are not established (A2).
- Expected: describe workload, build and host conditions before inferring reader performance.
- Proposed: verify the recipe in #20 first: use a non-debuggable build, reset frame statistics, script the workload, record host RAM and concurrent emulators, and repeat the sample. Document only what ran.
- Evidence: [#23 body, A2][batch]; [#4 validation clarification](https://github.com/stop-cran/md-reader-android/issues/4#issuecomment-7647497889); [#20 owner deferral][issue-20-owner].
- Owner decision: deferred — stop-cran moved the unpressured acceptance check to [#20][issue-20-owner]; no standing recipe was approved.
- Outcome: not applied (deferred to #20) — await comparable runs.
- Later effect (later_effect): unknown; the cited sample is not an unpressured baseline.

### L-013 Coordinate heavy jobs without a machine-wide limit (2026-12-12)
- Skill/file: `coordinator`, Coordinate resources.
- Observed: full gates and emulators overlapped across sessions on #4 (A3 and coordinator observation). On #5, local validation was targeted while CI ran the full gate. Pausing worked between turns, not for an already running Gradle command.
- Expected: agree on the owner and timing of heavy work before launch, without imposing an unsupported limit.
- Proposed: keep the coordination rule in the on-demand `coordinator` skill. Do not add a universal permission window or assume a pause interrupts an in-flight build.
- Evidence: [#23 body, A3 and Process observations][batch]; [#5 author, E1][ref-5-author]; [PR #24 reviewer][ref-24-review].
- Owner decision: accepted — stop-cran approved the coordinator workflow snapshot, including resource coordination; see L-002. No blanket resource limit was approved.
- Outcome: applied — [PR #22][pr22] supplies the scoped coordination step; no duplicate always-loaded rule.
- Later effect (later_effect): #5 reports successful sequencing, but the report does not establish that skill loading caused it or that any RAM threshold works.
  - 2026-12-12, #32: the step did not cover restarts or when a window ends; #6 restarted after reporting a stop ([#6 reflection][ref-6-reflection]). Refinement proposed in L-042; effect unknown.
  - 2026-12-13, #83: step 4 gains grant quoting and a process preflight (L-056). The #78 coordinator found a full gate already running when a targeted run was requested, and told the child not to launch the overlapping targeted run ([#78 coordinator reflection][ref-78-coord]); effect unknown.

### L-014 Re-establish state on resume (2026-12-12)
- Skill/file: `pr-workflow`, proposed Resume step.
- Observed: #4 reports a stale plan and full-gate log while two tests and one lint finding still failed (A4). Why Desktop showed no changed files is unverified. PR #24 separately reports stale validation prose between pushes.
- Expected: verify the current checkout and which revision each validation result describes; a stale plan or log is not current evidence.
- Proposed: on resume inspect worktree status, head and the refreshed base, then reconcile remaining work against issue acceptance and verify stale or missing gates on the relevant revision. Do not require signed WIP commits as a substitute for checking state.
- Evidence: [#23 body, A4][batch]; [PR #24 reviewer handoff observation][ref-24-review].
- Owner decision: pending — no recorded owner decision on a Resume step; [#23][batch].
- Outcome: not applied (pending) — stale-artifact failure recurred in a different phase; the exact Desktop cause is not established.
- Later effect (later_effect): unknown; no Resume step used.

### L-015 Separate selection and justification test limitations (2026-12-12)
- Skill/file: `kotlin-compose.instructions.md`, testing notes.
- Observed: #4's author reports a Robolectric Magnifier NPE on API 28+ and pinned the selection case to API 27; the reported justification measurement did not establish visual correctness (A5).
- Expected: tests state what graphics configuration and API they actually cover; a measurement that cannot distinguish the behavior is not evidence.
- Proposed: if the issue recurs, document Native graphics where required to measure hit boxes, the tested Magnifier limitation, and the need for visual evidence where justification cannot be measured.
- Evidence: [#23 body, A5][batch]; `docs/DESIGN.md` D-004 in [PR #18][pr18].
- Owner decision: pending — no owner decision on generalizing these limitations; [#23][batch].
- Outcome: not applied (deferred to #23) — one graphics fixture and version combination.
- Later effect (later_effect): unknown; no independent version-range check.
  - 2026-12-13, #83: this file gained the Material 3 and Detekt bullets (L-054, L-055); the #83 reflections report no recurrence of this graphics limitation; effect unknown.

### L-016 Record owner decisions before citing them (2026-12-12)
- Skill/file: `docs/skill-lessons.md`, owner-decision policy; coordinator and PR workflow link to it.
- Observed: a #4 post-approval change dropped a deferral to pending, then the final delta linked the owner decision after it was recorded on #20 (A6 and coordinator observation). #19 separately recorded Desktop approval and merge authority instead of treating either as a GitHub review.
- Expected: the affected issue carries the actual decision, reason and context before a child cites it in DESIGN, PR or a lesson.
- Proposed: clarify the affected-issue anchor and write-before-cite order in the existing owner-decision policy; point readers to it instead of restating it in each skill. Do not treat a relay as approval.
- Evidence: [#20 owner decision][issue-20-owner], [PR #18 final delta][pr18-final], [#19 publication order][issue-19-order] and L-002.
- Owner decision: pending — drafted for owner approval in this #23 batch; the cited decisions are individual cases, not approval of the policy; [#23][batch].
- Outcome: not applied (pending owner approval) — drafted in this file, Triage and follow-up (owner-decision bullet).
- Later effect (later_effect): unknown; no use of a revised policy.
  - 2026-12-13, #68: recurrence in a new form. Per the coordinator, the owner's merge approvals for PR #59 and PR #63 existed only in the coordinator's conversation and were lost after context summarization, which raised a false breach alarm. The policy covers decisions cited by a child; it did not require recording merge approvals on the PR. #68 adds that record and a pre-merge check (L-047). Not rechecked here against the coordinator's transcript.

### L-017 Do not move an approved head without a new request (2026-12-12)
- Skill/file: `pr-workflow`, push and post-approval handling.
- Observed: #4 pushed `43554ac` after approval; `70416f6` restored the deferral record with its issue link (A6). #19 separately confirmed its rebased head before authorizing merge.
- Expected: approval covers a particular SHA, not later author pushes or a rebased head.
- Proposed: record the approved SHA and, in coordinator-led work, say that the author pushes after approval only on explicit request. If that alters the head, record the new SHA and obtain the review/owner confirmation the applicable route requires.
- Evidence: [#23 body, A6][batch]; [PR #18 final delta][pr18-final]; [PR #22 rebased-head confirmation](https://github.com/stop-cran/md-reader-android/pull/22#issuecomment-7648473892).
- Owner decision: pending — drafted for owner approval in this #23 batch; prior SHA-specific approvals do not authorize the policy; [#23][batch].
- Outcome: not applied (pending owner approval) — drafted in `pr-workflow` step 5 (post-approval pushes) and `docs/review-agents.md` Delta review (one SHA per review or approval).
- Later effect (later_effect): unknown; no post-approval push under the proposed rule.
  - 2026-12-13, #68: reviews and gate results, but not approvals, may now carry to a rebased head under the rebase-only carry-forward conditions in Delta review (L-050); an owner merge approval still names one head (L-047). Effect unknown.
  - 2026-12-13, #83: this paragraph now says "deferred to issue #N" (L-057); the post-approval rule is unchanged and the #83 reflections report no post-approval push; effect unknown.

### L-018 Validate at the decoded-input and publication boundaries (2026-12-12)
- Skill/file: `kotlin-compose.instructions.md`, scoped Kotlin author guidance; `core.instructions.md`, `content-safety-review` and `offline-network-review` can link instead of copying.
- Observed: #4 review found Markdown normalization, slug and public lookup edge cases (A7). #5's first review found checks on raw rather than decoded content, first-token-only sniffing, lenient identity decoding, post-cancellation error reporting, missed length validation and clearing state before success.
- Expected: reject invalid inputs before identity or publication while preserving the last good state.
- Proposed: add one author preflight for link, identity and source/store changes: decode then validate; use strict UTF-8 for byte-derived identity; compare bytes read with `Content-Length` where applicable; check cancellation before reporting errors; preserve state until successful commit. Exercise contract-relevant cases such as leading BOM/CRLF, nested containers, Markdown beyond the first token, and slug or lookup vectors (image alt, emoji-only, duplicates, Unicode, empty and encoded input) in focused tests rather than restating parser rules in profiles.
- Evidence: [PR #18 first review][pr18-initial]; [#5 author, E3][ref-5-author] and [PR #24 first review][pr24-initial].
- Owner decision: pending — drafted for owner approval in this #23 batch; [#23][batch].
- Outcome: not applied (pending owner approval) — drafted as one bullet in `kotlin-compose.instructions.md` (`**/*.kt`, so `:core` and `:app`); profiles unchanged. After two independent reviews of `4a704a7` found that unconditional strict decoding and state retention contradicted D-006 (raw escapes for ordinary web identities) and D-004 (standalone reader discards prior content), the bullet now keeps only the decode-then-validate and cancellation reminders and links D-004/D-006/D-007 for identity, length and replacement rules. Slug vectors stay with the GitHub refinement and content-safety profile.
- Later effect (later_effect): unknown; no later author preflight use.
  - 2026-12-13, #83: this file gained the Material 3 and Detekt bullets (L-054, L-055); this bullet is unchanged and the #83 reflections report no author use of it; effect unknown.

### L-019 Key per-document state to document identity (2026-12-12)
- Skill/file: `kotlin-compose.instructions.md`, Compose state guidance.
- Observed: PR #18 found document-scoped state not consistently keyed to identity (A8).
- Expected: scroll and selection should not leak across documents; preserve reading-state requirements.
- Proposed: if the gap recurs, qualify the existing Compose state bullet with an identity key for remembered per-document state.
- Evidence: [PR #18 first review, finding 3][pr18-initial]; [#23 body, A8][batch].
- Owner decision: pending — no owner decision on a guidance addition; [#23][batch].
- Outcome: not applied (deferred to #23) — single corrected product finding; deferral does not waive state isolation.
- Later effect (later_effect): unknown; no second identity-key incident documented.
  - 2026-12-13, #83: this file gained the Material 3 and Detekt bullets (L-054, L-055); the #83 reflections report no identity-key incident; effect unknown.

### L-020 Qualify laziness and cost claims (2026-12-12)
- Skill/file: `docs/DESIGN.md` conventions.
- Observed: PR #18 called the rendering lazy without distinguishing per-block rendering from expensive work inside a large block (A9).
- Expected: state performance claims at the measured granularity and list unmeasured costs.
- Proposed: use the claim correction already evidenced in #4; consider a general DESIGN wording convention only if another overclaim appears.
- Evidence: [PR #18 first review, finding 2][pr18-initial]; [#23 body, A9][batch]; [#21][issue-21] tracks large-block performance.
- Owner decision: pending — no owner decision on a documentation convention; [#23][batch].
- Outcome: not applied (deferred to #23) — single claim; the implementation follow-up stays in #21.
- Later effect (later_effect): unknown; no separate performance-claim case.

### L-021 Keep the Compose resource lint fix case-scoped (2026-12-12)
- Skill/file: `kotlin-compose.instructions.md`.
- Observed: #4 reports `LocalContextGetResourceValueCall` for `LocalContext.current` plus `getString` (A10).
- Expected: use a resource accessor that satisfies the actual lint rule.
- Proposed: keep `LocalResources` as the case-specific fix; add a scoped lint note only if the misunderstanding recurs.
- Evidence: [#23 body, A10][batch]; underlying lint log not independently verified here.
- Owner decision: pending — no owner decision on a lint note; [#23][batch].
- Outcome: not applied (deferred to #23) — one lint case; existing resource guidance stays unchanged.
- Later effect (later_effect): unknown; no repeat or validated cross-version behavior.
  - 2026-12-13, #83: this file gained the Material 3 and Detekt bullets (L-054, L-055); the #83 reflections report no repeat of this lint case; effect unknown.

### L-022 Refresh main before opening a PR (2026-12-12)
- Skill/file: `pr-workflow`, Open the PR.
- Observed: PR #22 opened against a stale base; the approved `b37cabc` was replaced by `a648baf` after replay onto the merged #4 change.
- Expected: detect a moved base before publishing and do not substitute a different head for the reviewed one.
- Proposed: immediately before `gh pr create`, fetch `origin main` and compare it with the reviewed base. If it moved, reconcile and record the new reviewed head under the issue's approval route; do not silently rebase or reuse a stale approval.
- Evidence: [#19 author reflection, item 2][ref-19]; [PR #22 reconciliation][pr22-rebase].
- Owner decision: pending — stop-cran confirmed the #19 replay, not a standing pre-publication step; [#23][batch].
- Outcome: not applied (deferred to #23) — one evidenced stale-base opening; parallel work makes recurrence plausible but does not establish it.
- Later effect (later_effect): unknown; no second opening observed.
  - 2026-12-12, #32: no second stale-base opening observed; #25 instead published from a superseded kickoff ([#25 reflection][ref-25-reflection]). A pre-publication re-read and exact base/head check are proposed in L-043; effect unknown.
  - 2026-12-13, #83: step 4 gains the Detekt pre-check bullet (L-055); the publication preflight is unchanged and the #83 reflections report no stale-base opening; effect unknown.

### L-023 Installed methodology dependency was not discoverable (2026-12-12)
- Skill/file: `.github/instructions/ai-customization.instructions.md`.
- Observed: #19's author reported the installed package was never observed. #23's Desktop available-skills list exposes `coordinator` and `pr-workflow`, but not `ai-knowledge/skill-methodology`. This establishes absence from the observed runtimes, not absence from every installation.
- Expected: confirm the dependency is exposed before substantive authoring; lesson-only logging can proceed without it.
- Proposed: ask stop-cran to make the package available or explicitly approve a change to the dependency rule. Do not substitute a source checkout or infer permission to bypass it.
- Evidence: [#19 author reflection, item 3][ref-19]; [owner dependency decision][issue-19-order]; [#23 dependency status](https://github.com/stop-cran/md-reader-android/issues/23#issuecomment-7651165221).
- Owner decision: modified — stop-cran kept the installed-package rule and asked for the package to be copied into the local skills folder ([relayed remediation](https://github.com/stop-cran/md-reader-android/issues/23#issuecomment-7651436963); Desktop chat via the coordinator, not a GitHub approval).
- Outcome: applied (local install, outside the repo) — confirmed by the linked comment. The rule's skill name is corrected to `skill-methodology` from the `ai-knowledge` package in `ai-customization.instructions.md` on the #23 branch, pending owner approval.
- Later effect (later_effect): 2026-12-12, #23 replacement session: `skill-methodology` appeared in the available skills and loaded by name; substantive authoring proceeded under it. Discovery in sessions started before the install was not retested.

### L-024 Preserve pre-publication reviewers' own reports (2026-12-12)
- Skill/file: `pr-workflow`, pre-publication review handoff.
- Observed: #19's author reflection says the issue retained author summaries rather than the reviewers' complete reports.
- Expected: findings, limitations and reviewed SHA remain attributable after session archival.
- Proposed: if the loss recurs, prefer verbatim issue reports posted by each reviewer with verified stop-cran identity, then link them from adjudication; preserve read-only worktree behavior.
- Evidence: [#19 reflection, item 4][ref-19]; [round-one issue record](https://github.com/stop-cran/md-reader-android/issues/19#issuecomment-7648041964).
- Owner decision: pending — #23's comment-only posting instruction is batch-specific, not a general route decision; [#23][batch].
- Outcome: not applied (deferred to #23) — one historical summary-only case.
- Later effect (later_effect): unknown; no later pre-publication report retained under a revised rule.

### L-025 Carry issue-specific restrictions into kickoffs (2026-12-12)
- Skill/file: `coordinator`, child kickoff.
- Observed: #19's kickoff conflicted with its issue-specific publication order. The owner corrected the route directly in the author session and the issue records the supersession.
- Expected: requirements that override a default survive the handoff without being silently reconciled by the child.
- Proposed: quote controlling issue restrictions in kickoff when they override defaults. Keep the existing requirement to respect issue-specific publication restrictions rather than adding another branch of the workflow.
- Evidence: [#19 author reflection, item 5][ref-19]; [superseding owner decision][issue-19-order].
- Owner decision: pending — stop-cran settled the #19 publication order at the linked issue, not a general verbatim-quote requirement.
- Outcome: not applied (deferred to #23) — `coordinator` already says to respect issue-specific publication restrictions ([PR #22][pr22]); the extra kickoff instruction has one case.
- Later effect (later_effect): unknown; no second publication-order conflict reported.
  - 2026-12-12, #32: a second publication-order conflict: #25 followed its original kickoff despite a later correction ([#25 reflection][ref-25-reflection]). Pointing the child at superseding comments and re-reading the issue before publishing are proposed in L-043; effect unknown.

### L-026 Check for duplicate guidance before freezing a snapshot (2026-12-12)
- Skill/file: `.github/instructions/ai-customization.instructions.md`, single-source rule.
- Observed: two reviewers in the same #19 round found duplicate-rule problems (B-F1 and A-3). This corroborates one snapshot's defects, not two independent authoring uses.
- Expected: the author names the canonical location and links to it instead of repeating rules.
- Proposed: use a focused search across changed guidance for the affected term or invariant before freezing; add a mandatory procedure only if the existing single-source rule continues to be missed.
- Evidence: [#19 author reflection, item 6][ref-19]; [round-one reviews and adjudication](https://github.com/stop-cran/md-reader-android/issues/19#issuecomment-7648041964).
- Owner decision: pending — no owner decision on an additional check; [#23][batch].
- Outcome: not applied (deferred to #23) — existing rule, one snapshot; do not turn compliance into duplicated guidance.
- Later effect (later_effect): unknown; no later duplicate-rule incident recorded.

### L-027 A regression assertion should distinguish the old behavior (2026-12-12)
- Skill/file: `docs/review-agents.md`, validation evidence.
- Observed: PR #24's reviewer found the G test passed without its guard. A compile failure against old code is not a behavioral failure, and cost-only claims need measurement rather than a contrived regression assertion.
- Expected: reason about whether the assertion would fail on the earlier behavior, independently of renamed APIs or compile errors.
- Proposed: if repeated, add a note to review evidence: identify the old observable failure and the assertion that distinguishes it; document the limit if the old test does not compile; measure performance claims separately.
- Evidence: [PR #24 second delta, E and M][pr24-second-delta]; [reviewer reflection, False confidence and proposal b][ref-24-review].
- Owner decision: pending — no owner decision on a common review rule; [#23][batch].
- Outcome: not applied (deferred to #23) — one evidenced guard/test mismatch.
- Later effect (later_effect): unknown; no other guard removed or verified here.

### L-028 Test clipped visible bounds for layout budgets (2026-12-12)
- Skill/file: `kotlin-compose.instructions.md`, Compose testing.
- Observed: `assertIsDisplayed()` passed with only 2 dp of notice visible, and node existence passed with a 0 dp reader in a separate fixture. PR #24 author and reviewer corroborate the clipping issue; this is one product PR, not two deployments.
- Expected: a layout-budget test distinguishes usable visible area from node presence.
- Proposed: for visibility-critical reader surfaces and controls, assert clipped visible bounds against the acceptance budget. Combine relevant stress states (stored copy, refresh error, large font) in the fixture instead of using `assertIsDisplayed()` alone.
- Evidence: [PR #24 first delta, item 9][pr24-first-delta] and [second delta, J][pr24-second-delta]; [reviewer reflection, proposal c][ref-24-review]; [#5 author, E7][ref-5-author].
- Owner decision: pending — drafted for owner approval in this #23 batch; [#23][batch].
- Outcome: not applied (pending owner approval) — drafted as one scoped bullet in `kotlin-compose.instructions.md`; no general ban on existence assertions.
- Later effect (later_effect): unknown; no later layout-budget change has used the proposed rule.
  - 2026-12-13, #83: this file gained the Material 3 and Detekt bullets (L-054, L-055). #78 fixed Go to at font scale 2.0 with a regression test in `SourcesScreenTest` ([#78 reflection][ref-78-author]); whether that test asserts clipped bounds was not checked; effect unknown.

### L-029 Cover pre-31 manifest glob behavior with representative paths (2026-12-12)
- Skill/file: manifest routing tests and `content-safety-review`.
- Observed: PR #24's dot-free fixtures missed non-backtracking simple-glob behavior below API 31. Final tests added dotted, `.github` and uppercase cases on API 26 and 35. Reviewer and author report the same incident, not two independent runs exposing separate regressions.
- Expected: test the platform matcher against dotted basenames, dot directories and uppercase/mixed-case extensions; distinguish broad GitHub candidates from the bounded generic legacy route.
- Proposed: use API 26 and 35 `IntentFilter` tests for any revised policy in #26; after that use, link the maintained fixture guidance from the content-safety profile instead of reciting manifest behavior.
- Evidence: [PR #24 first delta][pr24-first-delta] and [second delta, A][pr24-second-delta]; [#5 author, E6][ref-5-author]; [PR #24 reviewer, proposal d][ref-24-review]; [#26 scope][issue-26].
- Owner decision: pending — #26 tracks product acceptance; no general guidance change is approved.
- Outcome: not applied (deferred to #26) — one evidenced routing defect, partly fixed in #24. Finish and validate routing independently of this guidance batch.
- Later effect (later_effect): unknown; the remaining API/fixture coverage is not established.

### L-030 Make the limits of live UI evidence explicit (2026-12-12)
- Skill/file: `pr-workflow`, validation evidence.
- Observed: PR #24's reviewer accepted the PR body description; screenshots remained in the author's session and were unavailable as durable evidence.
- Expected: distinguish a reported observation from evidence the reviewer could inspect.
- Proposed: when a screenshot is material to acceptance, retain it durably on the PR or issue; if text is the only available evidence, say so and identify what was not independently checked.
- Evidence: [PR #24 reviewer, Departures and proposal f][ref-24-review].
- Owner decision: pending — no recorded owner decision on a general screenshot requirement; [#23][batch].
- Outcome: not applied (deferred to #23) — one artifact-retention case; do not equate screenshots with device acceptance.
- Later effect (later_effect): unknown; no later evidence-retention check.
  - 2026-12-12, #32: no later evidence-retention case observed. #32 proposes a narrower disposition than this entry's screenshot proposal: durable, SHA-scoped written evidence on the PR or issue, with media optional (`pr-workflow` step 4). Decision pending with #32's final approval; not applied; effect unknown.
  - 2026-12-13, #83: per author reports, #75 put its screenshots on the PR with a written Material 3 judgement and #78 recorded SHA-scoped emulator slots ([#75 reflection][ref-75-author], [#78 reflection][ref-78-author]); not rechecked here. L-054 adds a chrome-specific coverage rule; its effect is unknown.

### L-031 A package-manager shadow is not API 30+ visibility evidence (2026-12-12)
- Skill/file: `content-safety-review`, external-handler validation.
- Observed: a PR #24 ShadowPackageManager check could not establish real package visibility or host-specific App Links selection.
- Expected: state what the fake proves and require platform evidence for the API 30+ behavior.
- Proposed: obtain separately installed-handler evidence under #26 and consider a profile note only after that check exists.
- Evidence: [PR #24 reviewer, False confidence][ref-24-review]; [#26 acceptance][issue-26].
- Owner decision: pending — no owner decision to generalize the profile note.
- Outcome: not applied (deferred to #26) — scoped product validation first; no real-handler check was established by Robolectric.
- Later effect (later_effect): unknown; API 30+ handler behavior is still unmeasured.

### L-032 Keep Windows build workarounds case-scoped (2026-12-12)
- Skill/file: `gradle-build.instructions.md`.
- Observed: #5 reports quoting dotted `-P` properties in PowerShell, an AGP unit-test failure after relocating `layout.buildDirectory` to D:, and an ignored local `app\build` junction that worked.
- Expected: distinguish observed local workarounds from portable repo build requirements.
- Proposed: keep them as project notes; revisit a scoped troubleshooting note if a second independent run reproduces them. Do not prescribe junctions or a drive letter.
- Evidence: [#5 author, E1][ref-5-author]; no second environment was tested here.
- Owner decision: pending — no owner decision on a repository default; [#23][batch].
- Outcome: not applied (deferred to #23) — environment-specific findings, not missing portable requirements.
- Later effect (later_effect): unknown; no evidence of transfer to another checkout or host.
  - 2026-12-13, #83: only this file's gate-weakening bullet changed ("propose a follow-up issue", L-057); the #83 reflections report no new Windows build workaround; effect unknown.

### L-033 Record cross-item interfaces before parallel work (2026-12-12)
- Skill/file: `coordinator`, Map the work; roadmap or dependent issues own the actual interface.
- Observed: #4's reader had no opening-fragment input when #5 needed it. #5 reports an approved defaulted parameter and a later `openingToken`; neither original issue stated that interface.
- Expected: discover and agree on shared seams before parallel implementation; do not silently change a sibling API.
- Proposed: when parallel issues need a shared seam, place its required behavior and ownership in the roadmap or issue and link it from kickoffs. Consider a coordinator prompt only if the gap recurs.
- Evidence: [#5 author, E2][ref-5-author]; [#4 clarification](https://github.com/stop-cran/md-reader-android/issues/4#issuecomment-7647497889) describes the then-current standalone interface.
- Owner decision: pending — author reports a case-specific parameter approval, not a recorded standing rule; [#23][batch].
- Outcome: not applied (deferred to #23) — one cross-item contract miss; product interfaces are out of scope.
- Later effect (later_effect): unknown; no new parallel seam assessed.

### L-034 Distinguish adb authorization from boot timeout (2026-12-12)
- Skill/file: `android-emulator`, owned-emulator helper.
- Observed: #5 reports a fresh Play Store AVD debugging prompt and a helper timeout; reuse of the authorized AVD worked. Raw `unauthorized` transport and the reason the old AVD trusts the host are unverified.
- Expected: diagnose the observed transport state before labeling a device as failed to boot.
- Proposed: investigate and fix the helper only in #25, with evidence of the actual unauthorized state.
- Evidence: [#5 author, E4][ref-5-author]; [#25][issue-25].
- Owner decision: deferred — the owner excluded implementation from #23; [batch scope note](https://github.com/stop-cran/md-reader-android/issues/23#issuecomment-7651165221). No detection behavior is approved here.
- Outcome: not applied (deferred to #25) — separate helper issue, record only.
- Later effect (later_effect): unknown; no raw-state reproduction in #23.
  - 2026-12-12, #25: helper change proposed in PR #29 and recorded as L-040; mock-only evidence, still no raw-state reproduction on a live emulator.
  - 2026-12-12, #16: live runs used only the known-authorized `MdReader_API35`; raw `unauthorized` was still not reproduced live. Deferred by the owner to [#41][issue-41] ([decision][issue-16-defer-41]); unverified live.

### L-035 Plan an owner touchpoint for Chrome first-run consent (2026-12-12)
- Skill/file: `android-emulator`, live Share and Inspect and drive.
- Observed: #5 encountered Chrome first-run consent and stopped for the owner. The author suggested waking the display and dumping UI to `/data/local/tmp`; a synthetic SEND does not exercise the browser Share flow.
- Expected: do not act on consent for the owner or substitute a different action for live acceptance.
- Proposed: consider a short note in the live Share procedure to schedule an owner touchpoint when consent appears, name synthetic SEND as a separate diagnostic, and only change the UI dump recipe after a representative run.
- Evidence: [#5 author, E5 and fresh-agent risks][ref-5-author].
- Owner decision: pending — the existing owner-only boundary stands; no wider recipe was approved.
- Outcome: not applied (deferred to #23) — one Chrome first-run case; no deferral of the consent boundary itself.
- Later effect (later_effect): unknown; no later Chrome or UI dump run observed.

### L-036 Verify the reflection template link before handoff (2026-12-12)
- Skill/file: `coordinator`, Reflect after merge.
- Observed: the #5 reflection kickoff named `docs/reflection-template.md`; the coordinator acknowledged the wrong path. The skill already links its adjacent `reflection-template.md`.
- Expected: use the existing template link rather than reconstructing a path from memory.
- Proposed: fix the next kickoff at the source by following the skill link; do not add a duplicate pointer elsewhere.
- Evidence: [#5 author reflection, preamble and fresh-agent risks][ref-5-author].
- Owner decision: pending — no standing rule change requested or approved; [#23][batch].
- Outcome: not applied (deferred to #23) — a handoff error, not a defective skill link.
- Later effect (later_effect): unknown; no later kickoff using the corrected path observed here.

### L-037 Distinguish ambiguous edit anchors from Compose defects (2026-12-12)
- Skill/file: author editing workflow for Compose.
- Observed: #5's author listed ambiguous patch anchors in Compose lambdas as a fresh-agent risk; no specific misapplied patch is evidenced.
- Expected: anchor an edit in the intended lambda and inspect the exact resulting diff.
- Proposed: no Compose-specific authoring rule unless a concrete failure shows ordinary patch context is insufficient.
- Evidence: [#5 author, fresh-agent risks][ref-5-author].
- Owner decision: pending — no owner rejection or approval of new guidance; [#23][batch].
- Outcome: not applied (rejected) — triage rejects adding a repo rule now; this is an unverified risk covered by ordinary editing practice, not an owner veto.
- Later effect (later_effect): unknown; no evidenced patch-target failure.

### L-038 Verify the edit after line-ending-sensitive replacement (2026-12-12)
- Skill/file: author editing workflow.
- Observed: #4 reports a PowerShell replacement with LF-only text silently did not match a CRLF file (A10).
- Expected: verify a targeted edit actually changed the intended text.
- Proposed: use the edit tool instead of LF-dependent string replacement; revisit a Windows troubleshooting note only after another evidenced occurrence.
- Evidence: [#23 body, A10][batch]; underlying edit log not independently verified here.
- Owner decision: pending — no owner decision on a repository note; [#23][batch].
- Outcome: not applied (deferred to #23) — one tool-use mistake, not a repository convention.
- Later effect (later_effect): unknown; no second mismatch observed.
  - 2026-12-13, #83: recurred in #78 per its author: `.Replace()` on a CRLF file silently matched nothing in PR-body edits, and an LF-normalized `WriteAllText` dropped a Kotlin file's final newline ([#78 reflection][ref-78-author]). L-055 covers only the final-newline check for Kotlin sources; this entry's replacement proposal stays not applied and was proposed to the coordinator as a follow-up. The same PowerShell editing-hazard family appears in #76's PR-body flattening ([#76 reflection][ref-76-author]) and the #78 coordinator's "Protect PR body formatting" ([#78 coordinator reflection][ref-78-coord]).

### L-039 Keep Robolectric journal-mode workarounds inside the fixture (2026-12-12)
- Skill/file: Android on-disk Robolectric test fixtures; `kotlin-compose.instructions.md` if it recurs.
- Observed: #5's author reports using TRUNCATE rather than WAL for on-disk test fixtures on Windows.
- Expected: distinguish a test-environment workaround from a production persistence decision.
- Proposed: keep it in the affected fixture unless a second on-disk test needs it; then document the validated scope without changing the app's default journal mode.
- Evidence: [#5 author, E1][ref-5-author]; no second environment was tested here.
- Owner decision: pending — no owner decision on a standing test rule; [#23][batch].
- Outcome: not applied (deferred to #23) — one environment-specific fixture issue.
- Later effect (later_effect): unknown; no independent reproduction.

### L-040 Unauthorized adb transport reported as boot timeout (2026-12-12)
- Skill/file: `android-emulator/SKILL.md` and `owned-emulator.ps1`.
- Observed: #25 records #5's fresh `MdReader5_API35` waiting at "Allow USB debugging?" with consistent host keys. The helper suppressed adb errors and reported a 600-second boot timeout; no acceptance step ran.
- Expected: identify unauthorized transport separately and fail promptly without claiming boot success or bypassing authentication; retain recorded-process-only cleanup.
- Proposed: classify the exact serial from adb inventory, reject `unauthorized` before boot probing, document owner-assisted authorization and known-authorized userdata, and add mock-only regression tests.
- Evidence: https://github.com/stop-cran/md-reader-android/issues/25; `owned-emulator.Tests.ps1` exercises unauthorized, missing/offline, inventory failure, boot-probe failures and launch-record cleanup without an emulator.
- Owner decision: pending for final substantive changes. #25's issue body records the owner's narrower decision (2026-12-12), relayed through the coordinator session rather than posted by stop-cran on GitHub, to reuse the already-authorized `MdReader_API35` for #5 instead of approving fresh userdata; do not infer final publication approval from that relay or the coordinator assignment.
- Outcome: not applied (pending) — proposed in the #25 branch (`.github/skills/android-emulator/owned-emulator.ps1`, `SKILL.md` and `owned-emulator.Tests.ps1`); publication awaits independent reviews, owner approval and merge. No auth setting, key or AVD userdata changed.
- Later effect (later_effect): unknown; mock regression evidence is not a subsequent real authorization/setup run or #16 live verification.
  - 2026-12-12, #16: PR #29 merged as `9176276`, so the change is in main. #16's live helper runs (L-001) used authorized userdata and did not reach the unauthorized path; its live verification is deferred by the owner to [#41][issue-41] ([decision][issue-16-defer-41]) and remains unverified live. #16 added a source-derived fingerprint command to the owner setup step (not compared with a live dialog). The record-only Outcome above is left as history.

### L-041 Scoped instruction bodies were not injected on matching reads (2026-12-12)
- Skill/file: `.github/copilot-instructions.md` (claimed that topic rules "load automatically") and the four `.github/instructions/*.instructions.md`.
- Observed: in a fresh Desktop 1.7.0 worktree session at `9176276`, the model-visible context listed the four `applyTo` mappings but none of the four bodies, both at session start and after `view` reads of `core\…\DocumentPolicy.kt` (`core/**`, `**/*.kt`), `.github\copilot-instructions.md` and `app\build.gradle.kts`. No scoped instruction file was read explicitly during the probe. The host context also carried its own note to read the listed instruction files "before making any changes to the code"; that note is host-supplied, names code changes only, and was not in this repository's guidance. Review A's parent reviewer session at `70399c8` contained the same host note. Review B's parent session listed the four mappings without bodies. Profile subagents saw less (see the profile-reach item below).
- Expected: guidance states only what the runtime does; agents read the applicable scoped rules before matching work.
- Proposed: classification — defective false promise. Replace the claim with one always-loaded explicit-read rule that covers creating, editing and reviewing matching files and does not duplicate the bodies. Profile reach: `instructions-review` subagents in Review B (`70399c8`) and Review A's delta (`8d19deb`) reported no mappings or scoped bodies; the delta subagent also lacked the `copilot-instructions.md` body and the host note. The rule may therefore reach parent sessions only; that question is split out to [#33][issue-33].
- Evidence: [experiment result][issue-15-result], including its limits: read triggers only; edit-triggered injection, other tools, sessions, Desktop versions and host-internal prompts not tested; one session does not establish platform-wide behavior. Reviewer corroboration: [Review A][issue-15-review-a], [Review B][issue-15-review-b], [Review A delta][issue-15-review-a-delta].
- Owner decision: accepted — "add a short always-loaded rule requiring agents to explicitly read applicable scoped instructions before working on matching files", keeping the four bodies scoped instead of duplicating them in always-loaded context; by stop-cran via the coordinator's Desktop `ask_user` form, recorded at [decision][issue-15-owner]. The rule spells out "working on" as creating, editing or reviewing changes; reads only for context are not covered. The result comment the owner decided on reported the host note. Profile reach is not part of this decision; see Outcome.
- Outcome: not applied (pending reviews, final owner approval and merge) — drafted in `.github/copilot-instructions.md` on the #15 branch. Profile-subagent reach: not applied (deferred to [#33][issue-33]). `docs/review-agents.md` names a scoped file only for Gradle/CI-only diffs that the reviewer session checks; only `instructions-review` names one among the profiles.
- Later effect (later_effect): unknown. For creation and edits, a later explicit read cannot be attributed to this rule rather than the host note. Guidance and Gradle/CI reviews are confounded too: `instructions-review`, `docs/review-agents.md` and handoff prompts already request those reads. A distinguishing signal is a parent reviewer session that reads `core.instructions.md` or `kotlin-compose.instructions.md` before reviewing a `core/**` or `**/*.kt` diff when its handoff did not name that file.

### L-042 Report emulator ownership at each start and stop (2026-12-12)
- Skill/file: `android-emulator`, Preflight and handoff; `coordinator`, Coordinate resources.
- Observed: #6 restarted an emulator after reporting it stopped, without telling the coordinator first ([#6 reflection][ref-6-reflection]). #5 held its full gate while other jobs occupied the host ([#5 author, E1][ref-5-author]). #32's reviews found, by inspection and mock-only probes, that `owned-emulator.ps1` can fail before writing a launch record, can leave `ChildPid` unset, warns about unproven listeners, and that one reused record path can be mistaken for an earlier attempt's.
- Expected: the coordinator knows which child holds an emulator window, sees each start and stop with the owned serial and PIDs, and does not reallocate the AVD or ports while cleanup is unresolved.
- Proposed: the per-run preflight and three end-of-attempt reports in `android-emulator` "Preflight and handoff", with cleanup confirmed only by its strict Stop-section check; the coordinator holds the window until confirmed cleanup or no launch. No fixed memory threshold.
- Evidence: [#32 body][issue-32]; [#32 Review A][issue-32-review-a] item 3 and [delta][issue-32-review-a-delta] items 2-4; [#32 Review B][issue-32-review-b] items 2-3 and [delta][issue-32-review-b-delta] items 2-3.
- Owner decision: pending — adoption of this wording awaits stop-cran's approval of the final reviewed #32 snapshot. Scope context only: the owner agreed to pursue #32 in the coordinator conversation ("Ok, agree, please proceed!"), as relayed in the [#32 body][issue-32] "Owner decision" section; that is not a decision comment on this proposal. No memory threshold was approved.
- Outcome: not applied (pending reviews, final owner approval and merge) — drafted on the #32 branch.
- Later effect (later_effect): unknown; no emulator run has used the new handoff.
  - 2026-12-12, #16 (rebased onto #32 after its runs): run 3 reported the AVD, then the start and stop serials and PIDs to the coordinator, checked memory and `adb devices` before each start, and used a new GUID record directory per attempt. It confirmed absence of the recorded processes, listeners and serial directly rather than with the exact Stop-section cleanup-check script. Runs 1-2 predate that per-start check; L-001.
  - 2026-12-13, #83: #75, #76 and #78 each reported a `0; 0; missing` cleanup check at the end of their windows ([#75 reflection][ref-75-author], [#76 reflection][ref-76-author], [#78 reflection][ref-78-author]); not rechecked here. #83's own window reported AVD, serial and PIDs to the coordinator and ended with the Stop-section check printing `0; 0; missing`. #83 also adds that a window ends only after any HTTP server the session started is reported, in its own report, separate from the attempt reports; an unresolved server is settled with the coordinator or owner and does not hold the AVD. Coordinator step 4's window-end sentence names this too (L-058; PR #84 [Review A delta][pr84-review-a-delta] item 2, [Review A second delta][pr84-review-a-delta2] item 3, and the third and fourth delta rounds). This wiring is subject to the owner's merge decision on PR #84; L-042's own owner decision stays pending. Effect unknown.

### L-043 Re-read current decisions immediately before publishing (2026-12-12)
- Skill/file: `pr-workflow`, Open the PR; `coordinator`, Arrange review and landing.
- Observed: #25 opened its guidance PR before owner approval, following its original kickoff despite a later correction ([#25 reflection][ref-25-reflection]). In #32, the first fix commit existed locally while the published branch still pointed at the previously reviewed SHA until it was pushed ([#32 Review B][issue-32-review-b], item 4).
- Expected: publication follows the current issue order and owner decisions, and publishes exactly the reviewed remote head on the recorded base.
- Proposed: the preflight in `pr-workflow` step 4, immediately before `gh pr create`: re-read the issue; always check the target `origin` and the pushed head; compare with the reviewed SHA and recorded base only when review is required before publication, and with the approved SHA only when owner approval is; stop on any failed or disagreeing read. The coordinator points the child at superseding comments.
- Evidence: [#32 body][issue-32]; [#32 Review A][issue-32-review-a] item 1 and [delta][issue-32-review-a-delta] item 5; [#32 Review B][issue-32-review-b] item 4 and [delta][issue-32-review-b-delta] item 5; L-022, L-025.
- Owner decision: pending — adoption of this wording awaits stop-cran's approval of the final reviewed #32 snapshot. Scope context only: the owner agreed to pursue #32 in the coordinator conversation ("Ok, agree, please proceed!"), as relayed in the [#32 body][issue-32] "Owner decision" section; that is not a decision comment on this proposal.
- Outcome: not applied (pending reviews, final owner approval and merge) — drafted on the #32 branch.
- Later effect (later_effect): unknown; no publication has used the new preflight.
  - 2026-12-13, #83: step 4 gains the Detekt pre-check bullet (L-055); the preflight is unchanged. #76 opened its PR from an earlier draft that cited a duplicate issue ([#76 reflection][ref-76-author]); whether it ran this preflight is not reported. Effect unknown.

### L-044 Archive reviewer sessions from the session that started them (2026-12-12)
- Skill/file: `pr-workflow`, Merge and clean up; `coordinator`, Close honestly.
- Observed: per the [#32 body][issue-32], #25's coordinator could not archive reviewer sessions the child had created; #25 archived them first. The #25 reflection does not itself document that failure; the rule rests on the `archive_session` contract (the caller must have created or coordinate the session; proactive archival only for a finished, eligible child), as both #32 reviews noted.
- Expected: each session is archived by its creator or coordinator, only when finished and eligible, after its reports and the child's reflection are durably recorded.
- Proposed: one eligibility rule in `pr-workflow` step 6 for any session; reviewer sessions archived by whoever started them once no delta review is expected; the coordinator archives the child only after its reflection is recorded or a verified reason it could not be obtained is.
- Evidence: [#32 Review A][issue-32-review-a] item 4 and [delta][issue-32-review-a-delta] item 7; [#32 Review B][issue-32-review-b] item 5.
- Owner decision: pending — adoption of this wording awaits stop-cran's approval of the final reviewed #32 snapshot. Scope context only: the owner agreed to pursue #32 in the coordinator conversation ("Ok, agree, please proceed!"), as relayed in the [#32 body][issue-32] "Owner decision" section; that is not a decision comment on this proposal.
- Outcome: not applied (pending reviews, final owner approval and merge) — drafted on the #32 branch.
- Later effect (later_effect): unknown; no archival has used the revised rule.

### L-045 Classify CI infrastructure failures without retrying to green (2026-12-12)
- Skill/file: `pr-workflow`, Merge and clean up.
- Observed: PR #27's Build failed with a Maven Central HTTP 429 while resolving detekt-cli ([PR #27 review][pr27-429]); Build and Core later passed on a different head ([PR #27 review][pr27-green]), not on a retry. #17's plugin-resolution failure was not substantiated in the records #32's reviews checked.
- Expected: record the failure precisely, separate infrastructure from code findings, and keep the PR blocked until required checks pass on the head being merged.
- Proposed: record run, failing step and observed error; classify as infrastructure, code or unknown; re-run only with evidence it can help and either case-specific owner approval or an owner-approved policy for that check, recorded as an observation. No retry or parallelism policy.
- Evidence: [#32 body][issue-32]; [#32 Review A][issue-32-review-a] item 6 and [delta][issue-32-review-a-delta] item 6; [#32 Review B][issue-32-review-b] item 6 and [delta][issue-32-review-b-delta] item 4.
- Owner decision: pending — adoption of this wording awaits stop-cran's approval of the final reviewed #32 snapshot. Scope context only: the owner agreed to pursue #32 in the coordinator conversation ("Ok, agree, please proceed!"), as relayed in the [#32 body][issue-32] "Owner decision" section; that is not a decision comment on this proposal. The issue excludes retries without evidence or owner approval.
- Outcome: not applied (pending reviews, final owner approval and merge) — drafted on the #32 branch.
- Later effect (later_effect): unknown; no CI failure has been handled under the new wording.

### L-046 Reconcile lesson outcomes at closeout (2026-12-12)
- Skill/file: `coordinator`, Close honestly.
- Observed: L-040 still said pending after its change merged in PR #29 ([#30 comment][issue-30-comment]); the correction itself is tracked in #30.
- Expected: after a merge, the lesson log reflects the applied or superseded outcome, and follow-up issues are linked.
- Proposed: at closeout, link follow-up issues, correct a pending Outcome to the merged commit or recorded disposition, and change `later_effect` only with a dated later use or an explicit unknown.
- Evidence: [#32 body][issue-32]; [#32 Review A][issue-32-review-a] item 5.
- Owner decision: pending — adoption of this wording awaits stop-cran's approval of the final reviewed #32 snapshot. Scope context only: the owner agreed to pursue #32 in the coordinator conversation ("Ok, agree, please proceed!"), as relayed in the [#32 body][issue-32] "Owner decision" section; that is not a decision comment on this proposal.
- Outcome: not applied (pending reviews, final owner approval and merge) — drafted on the #32 branch. L-040's own correction stays with #30.
- Later effect (later_effect): unknown; no closeout has used the new check.

### L-047 Record owner merge approvals on the PR (2026-12-13)
- Skill/file: `pr-workflow`, Merge and clean up (maintained rule); `coordinator`, Arrange review and landing (link).
- Observed: per the coordinator's report in the [#68 body][issue-68], the owner's real merge approvals for PR #59 and PR #63 lived only in the coordinator's conversation; after context summarization the coordinator lost them and raised a false breach alarm. Reported, not rechecked in a transcript.
- Expected: an approval survives summarization and can be checked against the exact PR and head before merge.
- Proposed: classification — missing recurring guidance (L-016 covers decisions cited by children, not merge approvals). When a merge needs the owner's approval, whoever receives it records it on the PR at once as an owner-decision comment quoting it and naming the full head SHA; before merging, check that comment for the current head, do not merge without it, and pin the merge with `--match-head-commit`.
- Evidence: [#68 body][issue-68], item 1; L-016.
- Owner decision: accepted — stop-cran selected all seven #68 items in a Desktop form that the coordinator received directly and recorded at [#68 decision][issue-68-owner]. The final wording is subject to the two reviews and the owner's merge decision.
- Outcome: not applied (pending reviews, final owner approval and merge) — drafted on the #68 branch.
- Later effect (later_effect): unknown; no merge has used the new check.

### L-048 Route child questions through the coordinator first (2026-12-13)
- Skill/file: `coordinator`, Start one child per issue and Check plans and blockers.
- Observed: per the [#68 body][issue-68], five children were blocked on `ask_user` at once with questions the coordinator could answer. The previous step 3 allowed `answer_session_input` only "from confirmed requirements", otherwise relay to the owner.
- Expected: questions within the issue's acceptance and the owner's batch request are answered by the coordinator; only genuine owner decisions reach the owner, grouped.
- Proposed: classification — rule obstructs good work. Kickoffs tell children to send scope and plan questions to the coordinator first; the coordinator answers within that authority and groups owner decisions (product behavior, scope trade-offs) for the owner; `relay_session_input` remains for pending questions it cannot answer.
- Evidence: [#68 body][issue-68], item 2.
- Owner decision: accepted — see L-047; [#68 decision][issue-68-owner].
- Outcome: not applied (pending reviews, final owner approval and merge) — drafted on the #68 branch.
- Later effect (later_effect): unknown; no kickoff has used the new instruction.

### L-049 Owner-approved host limits and coordinator Gradle conventions (2026-12-13)
- Skill/file: `coordinator`, Coordinate resources (maintained rule); `pr-workflow` step 4, `android-emulator` build line and `docs/review-agents.md` probes link to it.
- Observed: per the [#68 body][issue-68], host free memory fell to about 1.0 GiB with the emulator up and to about 1.4 GiB during one full gate. Values reported by the coordinator, not re-measured here. A full gate run under JBR 25 instead of the inherited JDK 17 failed `HttpTransportTest` as an environment error, and one session's `gradlew --stop` killed other sessions' builds because daemons are shared across worktrees ([#23 author reflection][ref-23-jdk], [#23 coordinator reflection][ref-23-stop]).
- Expected: parallel sessions keep the host responsive without each run negotiating limits anew.
- Proposed: classification — missing recurring guidance; the evidence and owner approval that step 4 required for a limit now exist. Owner-approved limits on the owner's shared Windows workstation: at most 2 concurrent Gradle runs, at most 1 full gate, no full gate while an emulator runs. Coordinator conventions from the #68 kickoff: every Gradle run by a coordinated session or its reviewer needs an explicit "granted now", requested by message naming the tasks (a reviewer through its child); a session outside coordinated work follows the limits and invocation and checks `get_sessions_status` first; run Gradle with `--no-daemon "-Dorg.gradle.jvmargs=-Xmx2g"` and the inherited JDK 17, never set `JAVA_HOME`, never run `gradlew --stop`. The override drops `-Dfile.encoding=UTF-8` from `gradle.properties`; adding it back is unrun, so it is a follow-up on #68 ([PR #71 Review B][pr71-review-b] item 7; [follow-up][issue-68-encoding]). No free-memory threshold is set. Supersedes L-013's "no machine-wide limit"; L-013's record belongs to #38 and is not edited here.
- Evidence: [#68 body][issue-68], item 3; [#23 author reflection][ref-23-jdk]; [#23 coordinator reflection][ref-23-stop]; L-013. The owner's form text for item 3 lists only the three limits; the per-run grant and the invocation are the coordinator's conventions, scoped to coordinated work by the coordinator on PR #71.
- Owner decision: accepted for the three limits — see L-047; [#68 decision][issue-68-owner]. The per-run grant and invocation are coordinator conventions, not an owner decision; the owner's merge decision on PR #71 covers their wording.
- Outcome: not applied (pending reviews, final owner approval and merge) — drafted on the #68 branch.
- Later effect (later_effect): unknown; the coordinator reports using these limits before this change, but no run has used the written rule.
  - 2026-12-13, #83: the per-run grant was used in #60, #75, #76 and #78, and grant problems were reported in each: in #60 a "granted now" crossed a later "queued" message; in #75 the coordinator says it didn't send the grant the child acted on (unresolved); in #76 several runs appeared to precede grants until the child quoted the `source_tool_call_id`, and its first run did start without an explicit "granted now"; the #78 coordinator twice read a grant missing from its visible history as a breach, without naming the child task, so these may overlap with #76's cases ([#60 reflection][ref-60-author], [#75 reflection][ref-75-author], [#76 reflection][ref-76-author], [#78 coordinator reflection][ref-78-coord]). L-056 adds grant quoting and a process preflight; effect unknown.

### L-050 Carry results forward only across a pure rebase (2026-12-13)
- Skill/file: `docs/review-agents.md`, Delta review (maintained rule); `coordinator` step 5 and `pr-workflow` step 5 link to it.
- Observed: PRs #57, #59, #63 and #58 landed after rebases onto newer `main` with earlier gate and review results carried forward, as proposed in the [#43 author reflection][ref-43-reflection]. Delta review said only that an incomparable rebase needs a full review.
- Expected: a rebase that changes nothing keeps its results; any other change reruns the gate and gets a delta review.
- Proposed: classification — missing recurring guidance. Carry forward only when `git range-diff` shows every commit as `=`, the PR diff against the new base is byte-identical to that against the old base, the base change touches none of the PR's files or the requirements, design and guidance files it must follow, and required CI is green on the new head. The author records these checks on the PR in a carry-forward note; no new reviewer note is needed, since owner item 4 carries reviews across a qualifying rebase (wording from the coordinator's input on PR #71). The file-overlap condition goes beyond the owner's form text; PR #63's owner-decision comment used it in practice ([PR #71 Review B][pr71-review-b] item 1). Owner merge approval is not carried forward (L-047).
- Evidence: [#43 reflection][ref-43-reflection]; [#68 body][issue-68], item 4; [#68 decision][issue-68-owner], item 4; L-005, L-017.
- Owner decision: accepted — see L-047; [#68 decision][issue-68-owner].
- Outcome: not applied (pending reviews, final owner approval and merge) — drafted on the #68 branch.
- Later effect (later_effect): unknown; no rebase has used the written conditions.

### L-051 Children archive their own reviewer sessions at closeout (2026-12-13)
- Skill/file: `pr-workflow`, Merge and clean up (maintained rule); `coordinator`, Close honestly (check).
- Observed: per the [#68 body][issue-68], idle reviewer sessions remain (567813b1, da112337, 749f1552, 463b6698 and the #23 review sessions); the coordinator cannot archive sessions a child created. Session states were not rechecked here. Conversely, the [#30 reflection][ref-30-reflection] reports a reviewer archived before the base moved, so its rebase-only head had no reviewer confirmation.
- Expected: no finished reviewer session outlives its creator's closeout without a stated reason, and none is archived while the PR may still need it.
- Proposed: classification — existing instruction not followed (step 6 already says whoever started a reviewer archives it), so add a compliance check: the child archives its reviewers at its closeout after the PR merges or closes, not when the review is posted, and its closeout report lists each as archived or kept with the reason; the coordinator checks that report before archiving the child. L-044 (owned by #38) is not edited here.
- Evidence: [#68 body][issue-68], item 5; [#30 reflection][ref-30-reflection]; L-044.
- Owner decision: accepted — see L-047; [#68 decision][issue-68-owner].
- Outcome: not applied (pending reviews, final owner approval and merge) — drafted on the #68 branch.
- Later effect (later_effect): unknown; no closeout has used the new report item.

### L-052 Time-box emulator windows when work is queued (2026-12-13)
- Skill/file: `coordinator`, Coordinate resources.
- Observed: per the [#68 body][issue-68], #46's emulator window ran about 26 minutes while #53's full gate waited.
- Expected: queued work is not held indefinitely by an open-ended window.
- Proposed: classification — missing recurring guidance. When work is queued behind an emulator window, the coordinator checks in after about 20 minutes and asks the child to wrap up or justify an extension. Not a hard kill: shutdown stays with the owning child.
- Evidence: [#68 body][issue-68], item 6.
- Owner decision: accepted — see L-047; [#68 decision][issue-68-owner].
- Outcome: not applied (pending reviews, final owner approval and merge) — drafted on the #68 branch.
- Later effect (later_effect): unknown; no window has used the check-in.
  - 2026-12-13, #83: per their reflections, #75's emulator window ran about 5 minutes and #76 called its window short ([#75 reflection][ref-75-author], [#76 reflection][ref-76-author]); neither reports a check-in. This rule was not exercised; effect unknown.

### L-053 Keep lesson-outcome reconciliation on the guidance track (2026-12-13)
- Skill/file: `coordinator`, Guidance track.
- Observed: #30, a docs issue, accumulated L-040, L-041 and #16 reconciliation items; the coordinator [moved them to #38][issue-38-move].
- Expected: lesson records change only through the guidance track's review, on its open issue.
- Proposed: classification — missing guidance. Reconciliation items for `docs/skill-lessons.md` go on the open guidance-track issue that owns lesson reconciliation (currently #38), not on unrelated docs or product issues.
- Evidence: [#38 comment][issue-38-move]; [#68 body][issue-68], item 7.
- Owner decision: accepted — see L-047; [#68 decision][issue-68-owner].
- Outcome: not applied (pending reviews, final owner approval and merge) — drafted on the #68 branch.
- Later effect (later_effect): unknown; no new reconciliation item has been filed under the rule.

### L-054 Material 3 judgement and scoped screenshots for chrome changes (2026-12-13)
- Skill/file: `kotlin-compose.instructions.md` (maintained rule); `ui-gestures-review` links to it.
- Observed: per the authors' reflections, #75 (PR #77) took light/dark × font scale 1.0/2.0 drawer screenshots in a window of about 5 minutes and put them on the PR with a written Material 3 judgement, so the coordinator could judge the design without a second window ([#75 reflection][ref-75-author]); #76 captured light, dark and landscape menus ([#76 reflection][ref-76-author]); #78 used SHA-scoped slots for font 2.0 and landscape ([#78 reflection][ref-78-author]). Not rechecked against the PRs here.
- Expected: a chrome change gets a reviewable design judgement and evidence for the combinations it can affect, and no more.
- Proposed: classification — missing recurring guidance (three uses). Menu and chrome changes follow Material 3; the PR records a short M3 judgement; emulator screenshots cover only the affected combinations of light/dark, font scale 1.0/2.0 and portrait/landscape, naming those skipped; screenshots supporting the judgement are attached to the PR unless private (PR #84 Review B item 9); evidence is SHA-scoped per `pr-workflow` step 4 (L-030).
- Evidence: reflections above; the Material 3 decisions from #75, #76 and #78 in `docs/DESIGN.md`.
- Owner decision: accepted — stop-cran selected "UI acceptance rule (M3 + screenshot matrix)" in a Desktop form, recorded by the coordinator at [#83 decision][issue-83-owner]; the detailed wording is the coordinator's expansion in the [#83 body][issue-83]. The final wording is subject to the two reviews and the owner's merge decision.
- Outcome: not applied (pending reviews, final owner approval and merge) — drafted on the #83 branch.
- Later effect (later_effect): unknown; no chrome change has used the rule.

### L-055 Pre-check Detekt limits and write scripted edits literally (2026-12-13)
- Skill/file: `kotlin-compose.instructions.md` (limits and editing rule); `pr-workflow` step 4 (pre-check command).
- Observed: per the authors' reflections, Detekt size rules failed at or above their thresholds in three tasks: #75 `TooManyFunctions` 12/11 then 11/11, `LargeClass` (count not reported), and `LongMethod` 60/60 ([#75 reflection][ref-75-author]); #76 `LongMethod` at 60 in `MainActivity.onCreate` ([#76 reflection][ref-76-author]); #78 `LargeClass` 600/600 in `SourcesScreenTest`, and `NewLineAtEndOfFile` after an LF-normalized `WriteAllText` ([#78 reflection][ref-78-author]). Context only: #60's first full gate failed Detekt `TooGenericExceptionThrown`, not a size rule, and its author notes a local Detekt run would have saved a gate slot ([#60 reflection][ref-60-author]); the pre-check does not cover it. #61 found no cheap `LongMethod` check before a gate, unverified as a gap ([#61 reflection][ref-61-author]). In #78 an `@"…"@` edit script turned `"?$it"` into `"?"`; it compiled and only a new unit test caught it.
- Expected: size and format failures are found before a Gradle grant is spent, and scripted edits write text literally.
- Proposed: classification — missing recurring guidance. State the effective limits and that they fail at the value; split code rather than suppress or raise a limit; scripted source edits use `@'…'@` or the edit tool (all in `kotlin-compose.instructions.md`). The pre-check command (upper bounds for lines and `fun` words, final newline, top-level declarations of changed files) is a procedure, so it lives in `pr-workflow` step 4 (PR #84 Review B item 5).
- Evidence: reflections above. The limits and test exclusions were read from `default-detekt-config.yml` in the cached detekt-core 1.23.8 jar (`LongMethod` 60 and `LargeClass` 600 without test excludes; `TooManyFunctions` 11 per scope with test excludes; `MatchingDeclarationName` and `NewLineAtEndOfFile` active); `config/detekt/detekt.yml` overrides none of them. "Fails at the value" rests on the reported 60/60, 11/11 and 600/600 failures; Detekt's source was not read. The pre-check command, after both reviews' fixes, and the `$` loss were exercised on a scratch file and a tracked change (PR validation evidence).
- Owner decision: accepted — "Detekt pre-check and editing-script hygiene", see L-054; [#83 decision][issue-83-owner].
- Outcome: not applied (pending reviews, final owner approval and merge) — drafted on the #83 branch.
- Later effect (later_effect): unknown; no Kotlin change has used the pre-check.

### L-056 Quote the grant in each run report; preflight running builds (2026-12-13)
- Skill/file: `coordinator`, Coordinate resources (maintained rule; `pr-workflow` step 4, `android-emulator` and `docs/review-agents.md` link to it).
- Observed: #60 started a run on a "granted now" that had crossed a later "queued" message ([#60 reflection][ref-60-author]). #75 acted on a forwarded grant that the coordinator says it didn't send; the diagnosis is unresolved ([#75 reflection][ref-75-author]). #76's runs appeared to precede grants until the child quoted the `source_tool_call_id` it acted on, but its first run did start without an explicit "granted now" ([#76 reflection][ref-76-author]). The #78 coordinator twice read a grant missing from its visible history as a breach, and found a full gate already running when a targeted run was requested ([#78 coordinator reflection][ref-78-coord]).
- Expected: every run is traceable to one grant, command and commit; runs do not overlap; missing visibility is not treated as a breach.
- Proposed: classification — missing recurring guidance, plus one case of the existing grant rule not followed, for which quoting the grant in every run report is the compliance check. Grant one exact command and commit, requested with that command and the full SHA; before granting, list running Java and emulator processes with their command lines, where only a wrapper's line identifies a run; a broader in-flight run stands in only if it covers the requested checks on the same commit; the child or reviewer quotes the grant (`source_tool_call_id` when shown, else its text), command and full SHA in each run report; a grant missing from the coordinator's view is resolved by asking once, without accusation, and one that matches nothing the coordinator sent is recorded as unexplained and reported to the owner (PR #84 reviews A item 8 and B item 8).
- Evidence: reflections above. The process query was exercised with and without a running `java.exe`; a live Gradle wrapper command line was not observed (no grant), the `-jar …\gradle\wrapper\gradle-wrapper.jar` form is read from `gradlew.bat`. That non-wrapper `java.exe` lines are daemons or workers is general Gradle knowledge, not observed here. A clause telling the coordinator to ask the owner when a non-wrapper line might be building was tried during review and dropped, because it named no signal the coordinator could check (PR #84 Review B delta item 5, later rounds). A `source_tool_call_id` appeared on a forwarded coordinator message received in #83.
- Owner decision: accepted — "Build-grant reporting and preflight", see L-054; [#83 decision][issue-83-owner].
- Outcome: not applied (pending reviews, final owner approval and merge) — drafted on the #83 branch.
- Later effect (later_effect): unknown; no run has used the written reporting rule.

### L-057 Children propose follow-ups; the owner or coordinator files issues (2026-12-13)
- Skill/file: `.github/copilot-instructions.md`, Work flow item 1 (maintained rule); the merge-gate line, `pr-workflow` step 5 and `gradle-build.instructions.md` no longer tell sessions to open issues.
- Observed: child sessions filed #69 and #81 without the owner's approval ([#78 coordinator reflection][ref-78-coord]); #76 filed [#79][issue-79] ("Follow-up from #76's emulator check"), which duplicated scope already routed to #78, and closed it ([#76 reflection][ref-76-author]). Item 1 said "Out-of-scope findings become new issues". No reflection blames item 1; that it prompted these filings is inference.
- Expected: only the owner or the coordinator creates work items; a child's useful finding reaches them as a proposal.
- Proposed: classification — obstructive rule: item 1 told every session to file issues, which bypasses the coordinator's and owner's control of work items. Item 1 says findings are proposed in the report or on the PR and only the owner or coordinator files new issues; the other three places say "tracked issue", "issue #N" or "propose a follow-up issue".
- Evidence: reflections above; the former item 1 text.
- Owner decision: accepted — "No unapproved follow-up issues", see L-054; [#83 decision][issue-83-owner].
- Outcome: not applied (pending reviews, final owner approval and merge) — drafted on the #83 branch.
- Later effect (later_effect): unknown; no child has run under the new item 1.

### L-058 Serve a local test document to the emulator over HTTP (2026-12-13)
- Skill/file: `android-emulator`, Serve a local test document over HTTP.
- Observed: #78 needed an `http://` recent. A host `python -m http.server` bound to 127.0.0.1, reached from the emulator through a `*.10.0.2.2.nip.io` host, worked; the server outlived its async shell and was stopped by PID after its command line was checked ([#78 reflection][ref-78-author]).
- Expected: a repeatable recipe that does not disturb existing listeners, exposes nothing beyond the host and leaves no server behind.
- Proposed: classification — missing guidance, one real use; added because the owner chose it. Serve a new GUID-named scratch folder bound to 127.0.0.1 on a Windows-assigned free port, prove the listener belongs to the started process, open `http://10.0.2.2:<port>/…`, and stop the server by its recorded PID after a command-line check, at the latest before the cleanup report that ends the emulator window or before the session ends. Its report goes to the coordinator (or the session when working alone), separate from the emulator attempt reports; an error or a non-zero listener count keeps its folder and record, and is settled with the coordinator or owner without holding the AVD. Preflight and handoff and coordinator step 4 end a window only after that report. The per-folder record, the later-shell `$dir` reset and the record guard follow PR #84 reviews A items 6-7 and B item 7. The `nip.io` long-host variant is left out: it depends on an external DNS service and served one check.
- Evidence: [#78 reflection][ref-78-author]; in #83 the first version's blocks ran on the host (ownership check `True`, document fetched, listener count 0 after stop, a foreign PID refused) and once against `MdReader_API35` with the installed app 0.1.0 (the signed f1bf385 APK did not install over it, signature mismatch): Windows assigned port 7710 and the app rendered the served document. The revised blocks ran on the host only (no new emulator slot; the `adb` line is unchanged): ownership `True`, document fetched, the stop block failed closed without `$dir` and on a record without a PID, and printed 0 with `$dir` set in a fresh shell. Details and hashes of both texts are in the PR's validation evidence.
- Owner decision: accepted — "Local HTTP test recipe for emulator", see L-054; [#83 decision][issue-83-owner].
- Outcome: not applied (pending reviews, final owner approval and merge) — drafted on the #83 branch.
- Later effect (later_effect): unknown; no later emulator check has used the recipe.

[batch]: https://github.com/stop-cran/md-reader-android/issues/23
[ref-19]: https://github.com/stop-cran/md-reader-android/issues/23#issuecomment-7648523981
[ref-24-review]: https://github.com/stop-cran/md-reader-android/issues/23#issuecomment-7650888040
[ref-5-author]: https://github.com/stop-cran/md-reader-android/issues/23#issuecomment-7650891964
[pr18]: https://github.com/stop-cran/md-reader-android/pull/18
[pr18-initial]: https://github.com/stop-cran/md-reader-android/pull/18#pullrequestreview-6311828915
[pr18-delta]: https://github.com/stop-cran/md-reader-android/pull/18#pullrequestreview-6311886787
[pr18-final]: https://github.com/stop-cran/md-reader-android/pull/18#pullrequestreview-6311933328
[pr22]: https://github.com/stop-cran/md-reader-android/pull/22
[pr22-rebase]: https://github.com/stop-cran/md-reader-android/pull/22#issuecomment-7648463244
[pr24-initial]: https://github.com/stop-cran/md-reader-android/pull/24#pullrequestreview-6312123507
[pr24-first-delta]: https://github.com/stop-cran/md-reader-android/pull/24#pullrequestreview-6312375658
[pr24-second-delta]: https://github.com/stop-cran/md-reader-android/pull/24#pullrequestreview-6312596799
[pr24-final]: https://github.com/stop-cran/md-reader-android/pull/24#pullrequestreview-6312635079
[issue-15-result]: https://github.com/stop-cran/md-reader-android/issues/15#issuecomment-7655104939
[issue-15-owner]: https://github.com/stop-cran/md-reader-android/issues/15#issuecomment-7655192594
[issue-15-review-a]: https://github.com/stop-cran/md-reader-android/issues/15#issuecomment-7655249471
[issue-15-review-b]: https://github.com/stop-cran/md-reader-android/issues/15#issuecomment-7655252539
[issue-15-review-a-delta]: https://github.com/stop-cran/md-reader-android/issues/15#issuecomment-7655322421
[issue-19-order]: https://github.com/stop-cran/md-reader-android/issues/19#issuecomment-7647803681
[issue-20-owner]: https://github.com/stop-cran/md-reader-android/issues/20#issuecomment-7648072062
[issue-21]: https://github.com/stop-cran/md-reader-android/issues/21
[issue-25]: https://github.com/stop-cran/md-reader-android/issues/25
[issue-26]: https://github.com/stop-cran/md-reader-android/issues/26
[issue-33]: https://github.com/stop-cran/md-reader-android/issues/33
[issue-41]: https://github.com/stop-cran/md-reader-android/issues/41
[issue-16-defer-41]: https://github.com/stop-cran/md-reader-android/issues/16#issuecomment-7656503690
[issue-30-comment]: https://github.com/stop-cran/md-reader-android/issues/30#issuecomment-7655015942
[issue-32]: https://github.com/stop-cran/md-reader-android/issues/32
[issue-32-review-a]: https://github.com/stop-cran/md-reader-android/issues/32#issuecomment-7655511989
[issue-32-review-b]: https://github.com/stop-cran/md-reader-android/issues/32#issuecomment-7655488472
[issue-32-review-a-delta]: https://github.com/stop-cran/md-reader-android/issues/32#issuecomment-7655629372
[issue-32-review-b-delta]: https://github.com/stop-cran/md-reader-android/issues/32#issuecomment-7655636261
[pr27-429]: https://github.com/stop-cran/md-reader-android/pull/27#pullrequestreview-6312928565
[pr27-green]: https://github.com/stop-cran/md-reader-android/pull/27#pullrequestreview-6312992377
[ref-6-reflection]: https://github.com/stop-cran/md-reader-android/issues/23#issuecomment-7653174797
[ref-25-reflection]: https://github.com/stop-cran/md-reader-android/issues/25#issuecomment-7655014939
[pr31]: https://github.com/stop-cran/md-reader-android/pull/31
[issue-68]: https://github.com/stop-cran/md-reader-android/issues/68
[issue-68-owner]: https://github.com/stop-cran/md-reader-android/issues/68#issuecomment-7674507317
[ref-30-reflection]: https://github.com/stop-cran/md-reader-android/issues/23#issuecomment-7674424112
[pr71-review-b]: https://github.com/stop-cran/md-reader-android/pull/71#pullrequestreview-6320468017
[issue-68-encoding]: https://github.com/stop-cran/md-reader-android/issues/68#issuecomment-7674739124
[ref-23-jdk]: https://github.com/stop-cran/md-reader-android/issues/23#issuecomment-7667363153
[ref-23-stop]: https://github.com/stop-cran/md-reader-android/issues/23#issuecomment-7673382779
[ref-43-reflection]: https://github.com/stop-cran/md-reader-android/issues/23#issuecomment-7673545923
[issue-38-move]: https://github.com/stop-cran/md-reader-android/issues/38#issuecomment-7674132116
[issue-83]: https://github.com/stop-cran/md-reader-android/issues/83
[issue-79]: https://github.com/stop-cran/md-reader-android/issues/79
[pr84-review-a-delta]: https://github.com/stop-cran/md-reader-android/pull/84#pullrequestreview-6322747183
[pr84-review-b-delta]: https://github.com/stop-cran/md-reader-android/pull/84#pullrequestreview-6322741684
[pr84-review-a-delta2]: https://github.com/stop-cran/md-reader-android/pull/84#pullrequestreview-6322796286
[pr84-review-b-delta2]: https://github.com/stop-cran/md-reader-android/pull/84#pullrequestreview-6322799201
[issue-83-owner]: https://github.com/stop-cran/md-reader-android/issues/83#issuecomment-7681624915
[ref-60-author]: https://github.com/stop-cran/md-reader-android/issues/23#issuecomment-7674946236
[ref-61-author]: https://github.com/stop-cran/md-reader-android/issues/23#issuecomment-7675022867
[ref-75-author]: https://github.com/stop-cran/md-reader-android/issues/23#issuecomment-7677136378
[ref-76-author]: https://github.com/stop-cran/md-reader-android/issues/23#issuecomment-7677980331
[ref-78-author]: https://github.com/stop-cran/md-reader-android/issues/23#issuecomment-7679372465
[ref-78-coord]: https://github.com/stop-cran/md-reader-android/issues/23#issuecomment-7679411507

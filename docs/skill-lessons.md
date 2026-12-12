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
- Owner decision: pending for the historical PR #11 fixes; a coordinator relay alone is not evidence of owner acceptance. #12: the scope comes from the issue. Aborting on a failed emulator ownership check and retrying on a new free port was chosen by stop-cran in a Desktop `ask_user` form in the #12 authoring session on 2026-12-12; that answer is not visible on GitHub. The process-and-port ownership check added after review 6311290234 is an implementation choice.
- Outcome: PR #11 fixes applied (second commit); historical owner acceptance remains unverified. #12 (PR #13) refreshes `origin/main` before the review fetch, adds `android-emulator/owned-emulator.ps1` (launched PID + port ownership + AVD name before any app command or `emu kill`; after review 6311350915 a qemu child is trusted only if named `qemu-system-*` and created after the launcher, its PID + creation time are recorded to a file before the boot wait, start errors/interruptions stop only that recorded pair, and a qemu surviving its launcher is stopped through the record or reported) and corrects this record.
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

### L-002 Coordinator reflection and separate guidance track (2026-12-12)
- Skill/file: `coordinator`, `pr-workflow`, maintenance instructions and review contract.
- Observed: read-only inspection for #19 found only a one-paragraph coordinator route and no task-specific reflection template. L-001 already separates observed loading from unverified behavior; this is precedent for evidence labeling, not proof the new workflow improves delivery.
- Expected: preserve completed-task evidence before archival without making product PRs wait for guidance work.
- Proposed: an on-demand coordinator skill, contextual read-only reflection, explicit triage/follow-up and independent substantive-guidance reviews.
- Evidence: #19 scope/acceptance; owner publication-order and installed-skill dependency decision recorded in https://github.com/stop-cran/md-reader-android/issues/19#issuecomment-7647803681; original route at commit `846644bf01946a5bc2af6ff3ce085c7d6d3d473f`, `.github/skills/pr-workflow/SKILL.md`, section 7. Filled-prompt trial (not a live child response or run) against real #3 / PR #17 events: https://github.com/stop-cran/md-reader-android/issues/19#issuecomment-7647866083. Desktop tool names and parameters in the coordinator skill were checked against exposed schemas on 2026-12-12 by the #19 author and round-1 Review A; Review B checked names only; none were executed. The `base_branch` default and owner-only repository-trust decisions come from those tool contracts; "no machine-wide parallelism limit without evidence" is author inference, not an observed failure. These are inspection/requirements evidence, not an observed reflection run.
- Owner decision: accepted — content of reviewed snapshot `b37cabcf6151f2ab094977348eab0434576d1b00` approved for publication by stop-cran in a Desktop form, recorded at https://github.com/stop-cran/md-reader-android/issues/19#issuecomment-7648327393 (not a GitHub review; merge not authorized there). The later rebase onto #4 only renumbers the design entry and orders L-001 sub-bullets; it awaits owner confirmation. Scope/plan approval: https://github.com/stop-cran/md-reader-android/issues/19#issuecomment-7648130078; 7647803681 records publication order and the package dependency.
- Outcome: not applied (pending) until the reviewed/approved guidance PR merges; proposed files in this branch are not evidence of deployment.
- Later effect (later_effect): unknown; no subsequent use of the new route yet.

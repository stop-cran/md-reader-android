# Skill and instruction lessons

Feedback log for `.github/copilot-instructions.md`, `.github/instructions/`, `.github/skills/`, `.github/agents/` and `docs/review-agents.md`. Add an entry whenever an instruction misled an agent, was missing, or a review exposed a gap. Changes to those files cite the linked issue or an entry here, with the owner decision recorded.

## Entry format

```
### L-NNN <short title> (YYYY-MM-DD)
- Skill/file: which skill, instruction or agent file.
- Observed: what happened (session/PR/issue link).
- Expected: what should have happened.
- Proposed: concrete change to that file.
- Evidence: logs, diff, review finding.
- Owner decision: accepted | rejected | modified — by stop-cran, link.
- Outcome: applied (PR/commit where to confirm) | not applied (pending | deferred to #N | rejected) — reason.
- Later effect: did later uses improve? (fill in later)
```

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

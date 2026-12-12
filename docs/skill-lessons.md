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
- Owner decision: pending for the historical PR #11 fixes; a coordinator relay alone is not evidence of owner acceptance. For #12, the owner-directed assignment requires the four follow-ups and evidence limited to what this session can observe; the owner selected a safe abort on AVD mismatch followed by a new free-port attempt.
- Outcome: PR #11 fixes applied (second commit); historical owner acceptance remains unverified. #12 updates the review fetch order, adds an AVD-name guard, and corrects this record.
- Later effect: live #12 authoring session on 2026-12-12 (base `fac29bb`): both repository skills (`android-emulator`, `pr-workflow`) appear in the runtime's available-skills list with project locations; invoking `pr-workflow` successfully returned its repository skill body. All five repository review agents (`content-safety-review`, `instructions-review`, `offline-network-review`, `reading-state-review`, `ui-gestures-review`) appear as callable types in the task tool. Context supplies all four path-scoped instruction mappings (`ai-customization`, `core`, `gradle-build`, `kotlin-compose`) with paths, patterns and a directive to read applicable files; the author explicitly read `ai-customization.instructions.md` before editing. This verifies session discovery and one skill load, not Desktop customization-screen listings, execution of the five agents, loading of `android-emulator`, or automatic injection of scoped instruction bodies for matching files. Those checks remain unverified; no emulator or app was launched for this documentation change.

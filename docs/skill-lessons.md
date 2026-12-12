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
- Owner decision: accepted — coordinator relayed fixes, PR #11.
- Outcome: applied in PR #11 (second commit). Not verified: that the desktop app lists these agents and skills in a live session.
- Later effect: —

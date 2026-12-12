# Skill and instruction lessons

Feedback log for `.github/copilot-instructions.md`, `.github/instructions/`, `.github/skills/` and `.github/agents/`. Add an entry whenever an instruction misled an agent, was missing, or a review exposed a gap. Instructions change only after the owner decides; the PR changing them cites the entry.

## Entry format

```
### L-NNN <short title> (YYYY-MM-DD)
- Observed: what happened (session/PR/issue link).
- Expected: what should have happened.
- Proposed: concrete change to which file.
- Evidence: logs, diff, review finding.
- Owner decision: accepted | rejected | modified — by stop-cran, link.
- Outcome: PR that applied it.
- Later effect: did the next uses improve? (fill in later)
```

## Entries

### L-001 Format claims not verified against live docs (2026-12-12)
- Observed: while writing #2, the authoring session could not access the GitHub Copilot docs or the reference repo (tool permissions), so the customization formats were written from prior knowledge.
- Expected: formats verified against current docs.
- Proposed: the independent `instructions-review` checks `applyTo` frontmatter, `SKILL.md` `name`/`description` and `.agent.md` `name`/`description`/`tools` against current GitHub Copilot docs and confirms the desktop app loads them.
- Evidence: PR for #2 "Unverified" section.
- Owner decision: pending.
- Outcome: —
- Later effect: —

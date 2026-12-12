---
applyTo: ".github/copilot-instructions.md,.github/instructions/**,.github/agents/**,.github/skills/**,.github/pull_request_template.md,.github/ISSUE_TEMPLATE/**,docs/skill-lessons.md,docs/review-agents.md"
---

# Maintaining instructions, skills and agents

- Authors/coordinators maintaining guidance use the installed `skill-methodology` skill from the `ai-knowledge` package (a package dependency, not a source repository checkout). Confirm it appears in the session's available skills; if absent, report that and ask the owner before authoring substantive changes. Ordinary runners, read-only reviewers and sessions logging a lesson entry do not need it. (#19, #23 L-023)

- Keep `.github/copilot-instructions.md` lean: only always-relevant facts. Topic rules go into an `applyTo`-scoped `.instructions.md`; procedures go into a skill.
- Do not restate generic agent behavior the runtime already provides (be careful, run tests, ask when unsure). Write only repo-specific facts, invariants and commands.
- One fact in one place; link instead of copying.
- Commands only once they exist and were run successfully. Unknowns are marked `TODO(#N)` with the issue that resolves them.
- Skills: folder `.github/skills/<name>/SKILL.md` with YAML frontmatter `name` (equals the folder name, lowercase, hyphenated) and `description` (what it does and when to use it — this is what triggers loading).
- Agents: `.github/agents/<name>.agent.md` with frontmatter `name`, `description`, and `tools`. Review profiles stay read-only (`tools: ["read", "search"]`) and follow the contract in `docs/review-agents.md`. Update its routing table when adding or removing a profile. Any `.md` file in `.github/agents/` may load as an agent, so keep non-agent docs out of that folder.
- Changes cite their evidence — the linked issue **or** a `docs/skill-lessons.md` entry — and the owner decision is recorded there.
- Review of these files uses the `instructions-review` profile.
- Substantive changes follow the [independent review contract](../../docs/review-agents.md#substantive-guidance-changes); feedback, owner decisions and follow-up use the [lesson policy](../../docs/skill-lessons.md#triage-and-follow-up). (#19)

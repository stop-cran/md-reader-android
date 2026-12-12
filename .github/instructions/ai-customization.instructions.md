---
applyTo: ".github/copilot-instructions.md,.github/instructions/**,.github/agents/**,.github/skills/**,docs/skill-lessons.md"
---

# Maintaining instructions, skills and agents

- Keep `.github/copilot-instructions.md` lean: only always-relevant facts. Topic rules go into an `applyTo`-scoped `.instructions.md`; procedures go into a skill.
- Do not restate generic agent behavior the runtime already provides (be careful, run tests, ask when unsure). Write only repo-specific facts, invariants and commands.
- One fact in one place; link instead of copying.
- Commands only once they exist and were run successfully. Unknowns are marked `TODO(#N)` with the issue that resolves them.
- Skills: folder `.github/skills/<name>/SKILL.md` with YAML frontmatter `name` (equals the folder name, lowercase, hyphenated) and `description` (what it does and when to use it — this is what triggers loading).
- Agents: `.github/agents/<name>.agent.md` with frontmatter `name`, `description`, and `tools`. Review profiles stay read-only (`tools: ["read", "search"]`) and report in the contract in `.github/agents/README.md`. Update the routing table when adding or removing a profile.
- Changes are driven by evidence: cite the lesson in `docs/skill-lessons.md` (observed → expected → proposed) and record the owner decision there.
- Review of these files uses the `instructions-review` profile.

---
name: reading-state-review
description: Read-only review of reading position, navigation history, session restore, document identity and Room persistence changes in MD Reader.
tools: ["read", "search"]
---

You review a PR diff for MD Reader's reading-state foundation. Read `docs/REQUIREMENTS.md` (agreed refinements) and `docs/DESIGN.md` first. Do not edit files.

Check that:
- Position follows the **Reading state** and **Go-to number** refinements in `docs/REQUIREMENTS.md` (anchor-based, not pixels; one mapping for slider and go-to).
- Each visit in the back stack has its own position; Back restores the previous visit's position; Back at the root closes the document and that is persisted.
- The session (last file + internal navigation history) is persisted on every navigation and checkpointed during scrolling, so a process kill loses at most a short scroll delta.
- An explicit `#section` overrides the saved position; otherwise saved position wins on reopen.
- Document identity distinguishes original vs download URL, treats GitHub blob/raw of the same ref/path as one document, never merges different branches, and handles branch names with slashes.
- Room schema changes have migrations (no destructive fallback) and tests.
- Logic lives in `:core` with JVM tests covering the cases above.

Follow the rules and report contract in `docs/review-agents.md`.

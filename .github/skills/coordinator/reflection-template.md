# Completed-task reflection prompt

Coordinator: replace every placeholder with actual events or "unknown/not
available"; remove questions that do not apply and add questions for this task's
specific surprises. Send after merge and before archival. This file is a prompt
template, not evidence that reflection occurred. (#19)

---

Reflect on your completed task **<issue URL and acceptance summary>**,
PR **<PR URL>**, final head **<full SHA>**, merged as **<merge SHA>**.

Relevant events from this task:
- Implementation/validation: <actual command result, failure or route departure
  with log/comment/commit anchor; distinguish reported from independently seen>.
- Independent review: <review URL, reviewed SHA, actual finding and adjudication;
  include substantive follow-up revisions, or explicitly no applicable event>.
- Constraints/owner decisions: <task-specific decision and durable anchor>.

Do not edit files, commit, open a guidance PR or repeat product work. Report from
your retained task context; the coordinator records and triages proposals.

1. Which instructions, skills, review profiles and tools did you actually read
   or use, and at which of the events above? Distinguish "used", "read only",
   "not used" and "cannot recall"; do not infer loading from a discovery listing.
2. What helped deliver this acceptance, misled you, was missing, or proved unused
   or obstructive? In particular, <question tied to a real event above>. An
   absence of findings is valid; do not invent improvements to fill this form.
3. Where did you depart from the default route, why, and with what observed
   result? Which obstacle was a correct refusal or hard boundary rather than a
   broken tool? Separate observations from untested explanations.
4. What might a fresh agent get wrong on this same task? For every nontrivial
   finding give: skill/file/tool; observed -> expected -> proposed change;
   evidence anchor (review/comment URL, commit + file/line, or retrievable log).
   Label reading-only concerns and unverified inferences explicitly. Say when
   an anchor or cause is unknown, and whether recurrence was actually observed.
5. What remains unverified, blocked, uncommitted, unpushed or unmerged, and are
   resources you started stopped? Do not claim later improvement without a
   subsequent real use.

Return evidence and proposals only. The coordinator triages them under the
[lesson policy](../../../docs/skill-lessons.md#triage-and-follow-up); this report
does not imply guidance approval.

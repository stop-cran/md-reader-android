---
name: coordinator
description: Use when coordinating MD Reader roadmap or work-item sessions, checking child plans, arranging independent reviews, or collecting post-merge reflections before archival. Not needed for a child implementing one product issue.
---

# Coordinate work items

Deliver issue-scoped changes through independent sessions, then preserve what
their real use teaches us. The handoff names each issue/PR, its exact revision,
review and approval state, remaining work and durable lesson records. (#19)

## Boundaries

- Guidance work follows the separate track, triage and owner-decision rules in
  the [lesson policy](../../../docs/skill-lessons.md#triage-and-follow-up). A
  child's report proposes changes; it does not authorize them.
- Coordinate only sessions you own. Never edit another session's checkout,
  change shared machine settings or take over its emulator. Stop and surface
  unavailable capabilities or owner decisions rather than claiming completion.

## Default route

This is a default, not an exhaustive list of permitted actions. Stay within the
boundaries when deviating and report what changed and why.

1. **Map the work.** Read the issue and parent roadmap; check existing PRs,
   branches and assignments using [pr-workflow](../pr-workflow/SKILL.md).
   Respect explicit issue dependencies; independent items can run in parallel.
   Keep operational todos in the session, not a second roadmap in the repo.
2. **Start one child per issue.** Use Desktop `create_session` with a dedicated
   worktree and a standalone kickoff: the user's relevant request, issue and
   acceptance, confirmed decisions, dependencies, exclusions and expected
   handoff. Distinguish suggestions from requirements. Leave `base_branch`
   unset for current main unless an explicit dependency needs a stacked branch.
   The child checks ownership and claims the issue before editing. The kickoff
   tells the child to send scope and plan questions to you with
   `send_session_message` before asking the owner, and to request a grant for
   each Gradle run under the host limits in step 4. (#68)
3. **Check plans and blockers.** Read the child's current `get_session` result
   before acting on its pending plan or question. Check scope, dependencies,
   acceptance coverage, validation and shared resources. Use the exact pending
   request ID with `respond_to_session_plan_v2`; approval must fit your delegated
   authority. Answer a child's question (a message, or `answer_session_input`
   for a pending one) when the issue's acceptance and the owner's batch request
   settle it. Collect genuine owner decisions (product behavior, scope
   trade-offs, anything outside that authority), group them, and take them to
   the owner; use `relay_session_input` for a pending question you cannot
   answer. Repository trust and external-service dialogs remain the owner's
   decisions. (#68)
4. **Coordinate resources.** Before scheduling heavy builds or an emulator,
   inspect active sessions with `get_sessions_status` and agree which child owns
   the resource, and name it in that child's session. For an emulator, also
   name its window. It ends only when the child reports confirmed cleanup or
   that nothing launched, and reports any HTTP server it started, as defined
   in [android-emulator](../android-emulator/SKILL.md) "Preflight and handoff";
   unresolved cleanup keeps the AVD and ports unavailable until you settle it
   with the child or the owner. A restart needs the window reconfirmed. A child
   running a heavy build reports when the build finishes or fails.
   **Host limits (owner-approved, #68)** for the owner's Windows workstation,
   which all sessions share: at most 2 concurrent Gradle runs, at most 1 full
   gate, and no full gate while an emulator runs. Grant runs within them.
   **Coordinator conventions (#68)** on that host: every Gradle run by a
   session you coordinate or by its reviewer, including a probe, starts only
   after your explicit "granted now" for that run. A child requests it with
   `send_session_message`, naming the exact command and full commit SHA, and
   waits; its reviewer requests through the child, which relays. A session
   outside coordinated work follows the limits and the invocation below and
   checks `get_sessions_status` for other Gradle or emulator activity before
   starting.
   **Grant integrity (#85):** Copy the worker's requested command and full SHA
   verbatim into the grant, including the command's wrapper path, quoting,
   escaping and arguments. Bind that grant to exactly one command and SHA; do
   not reconstruct, normalize or "correct" the command. If the command or SHA
   is missing, malformed or ambiguous, do not grant the run; ask the worker to
   resend the exact command and full SHA.
   Grant one exact command and commit. Before granting, list running Java and
   emulator processes:
   `Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='emulator.exe' OR Name LIKE 'qemu-system%'" | Select-Object ProcessId, CreationDate, CommandLine | Format-List`.
   Only a Gradle wrapper's command line, which names its worktree's
   `gradle-wrapper.jar` and its tasks, identifies a run; other `java.exe`
   lines (Gradle or Kotlin daemons, test workers, other tools) are not counted
   as runs.
   A broader run already in flight stands in for a requested narrower one only
   if it covers those checks on the same commit. The child or reviewer quotes,
   in every run report (start, finish or failure), the grant it ran under (the
   grant message's `source_tool_call_id` when its envelope shows one,
   otherwise its exact text), the exact command and the full commit SHA. A
   grant missing from your visible history is not by itself evidence that none
   was given: messages can cross or not be shown to you. Ask the child once for
   the grant it quoted, then correct the record without accusation. If the
   quoted grant matches nothing you sent, record it as unexplained, decide
   whether the run may finish, and report it to the owner. (#83)
   Run Gradle as
   `.\gradlew.bat --no-daemon "-Dorg.gradle.jvmargs=-Xmx2g" <tasks>` with the
   inherited JDK 17: never set `JAVA_HOME` (a JBR 25 run failed
   `HttpTransportTest` as an environment error), never run `gradlew --stop`
   (daemons are shared across worktrees, so it kills other sessions' builds).
   **Detekt-only quick check (#85):** For targeted feedback without the full
   gate, the only task is `detekt`; grant exactly this command for the
   requested full SHA:
   `.\gradlew.bat --no-daemon "-Dorg.gradle.jvmargs=-Xmx2g" detekt`.
   This invokes the root Detekt 1.23.8 task with the configuration, baseline
   and source inputs declared in the root `build.gradle.kts`. Keep the existing
   rules and limits; use the [Kotlin instruction](../../instructions/kotlin-compose.instructions.md)
   and [pre-check in `pr-workflow`](../pr-workflow/SKILL.md) for the limits and
   changed-file check. Apply the same resource preflight and host limits as
   every Gradle run. In each start, finish or failure report, identify the
   grant, exact command, full SHA and Detekt result; explicitly say that tests,
   compilation/build checks, Android lint, assembly and the full gate were not
   run.
   When other work is queued behind an emulator window, check
   in with its child after about 20 minutes and ask it to wrap up or justify an
   extension. Delegate emulator launch, validation and shutdown
   to its owning child using [android-emulator](../android-emulator/SKILL.md);
   an AVD name, port or existing process is not proof of ownership. Check each
   reported start/stop against the window; ask about an unannounced restart.
   (#32)
5. **Arrange review and landing.** Follow `pr-workflow` for identity, signed
   commits, validation, PR publication and merge gates. Use the
   [review contract](../../../docs/review-agents.md) for facets and independent
   reviewer sessions; do not make the author its own reviewer. The author
   adjudicates findings on the PR and obtains re-review when required.
   Respect issue-specific publication/approval restrictions (including pre-PR
   review of a signed snapshot). When a decision on the issue supersedes the
   kickoff, tell the child and point to that comment; the child re-reads the
   issue before publishing (`pr-workflow` step 4). Retain reports on the issue
   and link them on
   the eventual PR. If main changes, reconcile before landing and identify the
   new revision and any required re-review or gate rerun (rebase-only
   carry-forward: [Delta review](../../../docs/review-agents.md#delta-review)).
   When the owner approves a merge, record it on the PR at once as
   [pr-workflow](../pr-workflow/SKILL.md) step 6 requires. Merge only within the
   owner's delegation; an explicit no-merge instruction overrides the default.
6. **Reflect after merge, before archival.** Read the completed task's actual
   issue, PR, validation and review events. Fill in the
   [reflection template](reflection-template.md), then send it to the still-live
   child with `send_session_message`. Request a read-only report, not guidance
   edits. Do not send the same generic questionnaire without task context.
   Preserve substantive responses as described below before archiving. If the
   child is unavailable, or goes idle after the reflection turn without a report,
   record that gap on its issue, leave its effects unknown and proceed to
   archival.
7. **Close honestly.** Verify merge, resource shutdown and no uncommitted,
   unpushed or ongoing work before `archive_session` on an eligible child.
   Archive reviewer sessions and the child under the ownership and eligibility
   rule in [pr-workflow](../pr-workflow/SKILL.md) step 6, and the child only
   after its step 6 reflection or the recorded gap; an idle status alone does
   not show the reflection turn ran. Before archiving a child, check that its
   post-merge closeout report names its reviewer sessions as archived, or why
   one is kept; you cannot archive sessions the child created. (#68)
   Preserve an unmerged PR/session or unresolved work and state the blocker.
   Link follow-up issues on the completed issue. If the merge applied or
   superseded a lesson entry still marked pending, correct its Outcome to the
   merged commit or recorded disposition on the guidance track; change
   `later_effect` only as the lesson format requires (a dated later use, or an
   explicit unknown). Update the parent roadmap
   only from confirmed merged or explicitly deferred results, then report
   issue/PR links, full SHA and unresolved decisions. (#32)

## Guidance track

The coordinator, not the reflecting child, triages and records findings under
the [lesson policy](../../../docs/skill-lessons.md#triage-and-follow-up). Post
each substantive report on the completed task's issue before archival. Batch
lesson entries into their own guidance issue/worktree/PR rather than amending a
merged product branch, linking those issue comments. Lesson-outcome
reconciliation items (correcting Owner decision, Outcome or `later_effect` in
`docs/skill-lessons.md`) go on the open guidance-track issue that owns lesson
reconciliation (currently #38), not on an unrelated docs or product issue.
(#68)

Authoring improvements uses the installed methodology dependency named in the
[maintenance instructions](../../instructions/ai-customization.instructions.md),
including its handling when absent.

---
name: webharvest-agent
description: Mandatory workflow for starting, resuming, coordinating, implementing, and closing any task in the web-harvest/web-harvest repository. Use this skill before every new or continued task.
---

# WebHarvest agent operating skill

## Purpose

Work autonomously while preserving a single, evidence-backed source of truth and preventing duplicate issues, branches, PRs, commits, CI runs, and conflicting edits.

## Quiet interaction contract

The normal user wake-up message is one line: `PROJECT_REF=<project URL>`. Treat it as a complete `auto` invocation. Resolve role, project instructions, task, tracker, ledger and checks from the profile and GitHub; do not ask the user to supply routine setup details. Execute silently through inspection, implementation, verification and closeout. Do not narrate tool calls or emit raw logs. Put detailed evidence in GitHub. Send interim chat messages only for a genuine decision or material blocker. Finish with at most five short lines unless the user asks for detail.

## Required reading

Before acting, read:
1. Repository `AGENTS.md`.
2. `docs/AGENT_WORKFLOW.md`.
3. `docs/AGENT_COORDINATOR_MEMORY.md` (mandatory for Coordinators; Workers follow its role boundary).
4. `docs/AGENT_MULTI_PROJECT_PROTOCOL.md` and `.agent/project.yml`.
5. `docs/AGENT_SESSION_START.md` (WebHarvest invocation adapter).
6. Roadmap Issue #1, including the independent Release Stabilization Gate.
7. The target issue, all material comments, linked PRs and dependencies.
8. The relevant module/build/test documentation and changed source/tests.

Cursor sessions also follow `.cursor/commands/start-or-resume.md`. GitHub is the only upstream/source of truth. Never use SourceForge.

## Phase 0 — resolve project and route the session

Every new or resumed session must receive `PROJECT_REF`. For this repository, the canonical value is `https://github.com/web-harvest/web-harvest`. Resolve `.agent/project.yml` and follow the universal routing rules in `docs/AGENT_MULTI_PROJECT_PROTOCOL.md`.

- `SESSION_MODE=auto` is the default: resume this chat's verified Session ID and role; a task reference/card means Worker; with no task and no active #680 lease, attempt Coordinator election; with an active lease, route to Worker. A Worker may self-select only from the newest `COORDINATOR CHECKPOINT` whose Session ID and exact claim comment match the current valid Coordinator lease, whose `Checked at` matches its GitHub `created_at` within five minutes and is within the profile heartbeat interval, whose `Main SHA` equals live main, and which says `Dispatch state: OPEN`; a Worker slot must also be available. Missing, malformed, stale, superseded or `PAUSED` means no claim or branch; never fall back to an older `OPEN` checkpoint.
- Explicit Coordinator mode must acquire the WebHarvest #680 lease and may not override an unexpired lease without maintainer authorization.
- Worker mode never claims the Coordinator lease or writes group-level checkpoints to #680.
- A replacement chat receives a new Session ID and uses `SESSION_REF=latest-coordinator` for Coordinator recovery, or `SESSION_REF=task-owner` plus one `TASK_REF` for Worker recovery (an exact predecessor ID is also accepted). A Worker replacement needs a valid handoff or explicit maintainer transfer; it never impersonates the previous chat.
- Missing/malformed profile, unsupported adapter or unreadable ledger means read-only discovery; do not guess or mutate.
- A session is scoped to one project. A different PROJECT_REF requires handoff from this project and a new project-scoped Session ID.

Continue with Phase A after project/profile validation.

## Delivery effectiveness — mandatory for every Worker and Coordinator

- A task is one bounded outcome with explicit acceptance criteria, allowed paths, verification gates and a timebox. Default execution window is one four-hour Worker lease; split oversized work into independently verifiable milestones before claiming.
- Publish first evidence-bearing progress within 60 minutes. Every heartbeat must state completed acceptance items, changed paths, exact head SHA, actual checks/results, remaining work, blocker and next action. Empty heartbeats and commits/comments without acceptance progress do not count.
- End the task in exactly one state: `DONE`, `BLOCKED` with evidence/unblock owner/next action, or `HANDOFF` with explicit previous/next Session IDs and full branch/PR/SHA transfer data.
- `DONE` requires acceptance evidence, exact-head checks, documented self-review, merge and post-merge verification when a PR exists, canonical Issue update/closure when fully complete, and claim release. “Code complete”, “Draft PR”, “CI green” or “ready” are not completion.
- A missed 60-minute progress interval triggers Coordinator follow-up; two consecutive missed intervals mark the task `STALLED`. An open PR/unique branch remains occupied and cannot be silently reassigned.
- Coordinator closes/merges existing eligible work and resolves overdue closeouts before dispatch. Do not dispatch while a Worker awaits Coordinator action. If PR intake exceeds merged/closed PRs for two consecutive checkpoints, pause new dispatch and focus on closeout.
- Do not open placeholder Draft PRs, duplicate branches, or cosmetic PRs. Keep PR description and evidence synchronized to exact current head/base SHAs.
- Never weaken verification gates or close incomplete Issues to improve throughput metrics.

## Phase A — reconstruct state (every start and resume)

A WebHarvest Coordinator reads Issue #680 and all claim/heartbeat/checkpoint/handoff comments, validates the four-hour lease, then rebuilds all live PR/Issue/branch/check state and publishes a checkpoint before dispatch.

All #680 claims, renewals and checkpoints must follow the two-phase server timestamp stamping procedure in `docs/AGENT_WORKFLOW.md`: post with `PENDING_SERVER_TIMESTAMP`, fetch the exact comment's raw GitHub `created_at`, edit that same comment with the exact UTC value and calculated expiry, fetch again, and validate before any ownership or dispatch decision. Never hand-author a local time with a `Z` suffix. If a typed GitHub comment action exposes `created_at: null`, use the raw REST endpoint for that exact ID: `https://api.github.com/repos/web-harvest/web-harvest/issues/comments/{comment_id}`. To find the newest #680 event, page through `https://api.github.com/repos/web-harvest/web-harvest/issues/680/comments?per_page=100&page=N` until the response array is empty, then read the exact claim/checkpoint IDs individually. Do not treat a null field in the connector projection as missing server metadata; fail closed only if the raw REST response itself has no usable `created_at`. A Worker reads its project-scoped task Issue and linked PRs; it must not write group-level Coordinator events to #680.

Do not trust chat summaries, memory, stale local notes, branch names or assumptions about another agent. A new chat can recover only committed/pushed remote state and canonical GitHub records; uncommitted local edits and private reasoning are not durable.

1. Read current `main` SHA.
2. Enumerate open Issues, open PRs and remote branches (paginate fully).
3. For each relevant PR inspect:
   - issue relationship and acceptance criteria;
   - state, draft/ready status, head/base branch and exact SHAs;
   - changed file list and meaningful diff;
   - latest issue/PR comments and owner/coordination notes;
   - current Actions runs for its exact head.
4. Inspect the local repository too: current branch, HEAD, worktree/index status, uncommitted changes, all worktrees, remote refs and upstreams.
5. Build this ownership map before choosing work:

   | Issue | Active PR | Branch / head SHA | Changed paths | Owner / Session ID | Current status / next action |
   |---|---|---|---|---|---|

6. Treat every open PR as active work, including drafts, even if it has no assignee. A closed unmerged PR is not proof that its branch is safe to reuse or delete.

If the live state cannot be read, state the precise limitation. Do not guess, create a parallel task, or mutate shared state.

## Phase B — claim and collision check

Before editing or creating a branch, post a comment to the canonical issue:

```text
Agent claim — <UTC timestamp>
Session ID: <stable unique ID for this chat>
Role: <Coordinator or specialist Worker role>
Scope: <one bounded outcome>
Branch: <existing branch or “not created yet”>
Expected paths: <paths/modules>
Coordination: checked open PRs and branches; no conflicting owner found
```

Create a stable Session ID once per chat, for example `worker-core-issue-346-20261206T170000Z`; reuse it in all progress and closeout comments for that chat. A replacement chat must create a new ID and record the explicit ownership handoff.

Then:
- If the same issue/scope is already owned by an active PR/session, do not create another branch or PR.
- Continue an existing branch only when its owner explicitly transferred/confirmed ownership.
- Compare expected paths against all open PR changed-file lists. Same-file overlap is a hard stop unless both owners agree on exact non-overlapping hunks and record that agreement in GitHub.
- Shared CI workflows, Maven root/build files, action lockfiles, plugin SPI and runtime contracts require an explicit issue and ownership check.
- Never commit to another agent's branch, force-push it, or add commits to its PR by default.
- If all obvious work is active, an auto Worker may choose the next independent, ready issue in the Core-first dependency order only when the newest #680 checkpoint matches the currently valid Coordinator Session ID and exact claim comment; the Coordinator claim/lease is valid; `Checked at` matches the checkpoint comment's GitHub `created_at` within five minutes and is within the profile heartbeat interval; `Main SHA` equals live `main`; the checkpoint says `Dispatch state: OPEN`; and a Worker slot is available. Missing, malformed, stale, superseded or `PAUSED` means no self-claim or branch; never fall back to an older `OPEN` checkpoint. Do not create an issue just to get work; search for an existing canonical issue first.

## Phase C — choose the right task

1. Before claiming an auto-selected task, verify that the newest #680 checkpoint matches the currently valid Coordinator Session ID and exact claim comment; the Coordinator claim/lease is valid; `Checked at` matches the checkpoint comment's GitHub `created_at` within five minutes and is within the profile heartbeat interval; `Main SHA` equals live `main`; the checkpoint says `Dispatch state: OPEN`; and a Worker slot is available. Missing, malformed, stale, superseded or `PAUSED` means no self-claim or branch; never fall back to an older `OPEN` checkpoint. Then select one bounded, incomplete, unblocked issue with observable acceptance criteria.
2. Apply Core-first dependency order from `docs/AGENT_WORKFLOW.md`; release readiness is a separate evidence gate.
3. Keep critical correctness/security issues visible, but do not let optional adapters displace Core architecture without evidence.
4. Exclude completed, duplicate, superseded, needs-analysis, blocked and deferred work from implementation.
5. If a design or prerequisite is unclear, perform a bounded audit and update the canonical issue before coding.
6. Prefer completing an existing issue/PR over creating additional issues/PRs. Close only with acceptance and verification evidence.

## Phase D — implement with low coordination cost

- One bounded issue = one owned branch = one PR, unless a documented dependency stack is necessary.
- Branch from current `main`; use descriptive stable names. Do not create `verify2`, `rebased-final`, `main2` or similar branches.
- Keep code, tests, rebase and CI-fix iterations on the same branch.
- Inspect source/call sites/tests first; implement only after evidence and acceptance are clear.
- Batch related file edits into one logical commit. Do not use one commit/push per file. Run available local checks before pushing.
- Do not change unrelated code, shared workflows, Maven configuration, coverage/security policy or required checks opportunistically.
- Update the canonical issue with material progress, decisions, risks, branch and exact SHA.
- Keep GitHub issues, PRs, commits, skill files and docs in English.

## Phase E — CI and verification

- Read the relevant workflow definitions and determine triggers, path filters, concurrency groups, job commands, dependencies, artifacts and unique guarantees.
- Distinguish duplicate execution from intentionally independent gates. Do not infer equivalence from workflow names.
- Preserve Core tests/JaCoCo, FTP coverage, Database/H2 integration, full-reactor/static analysis, XML compatibility, Groovy/JSR-223, SBOM/OSV and action lockfile requirements.
- Never remove or weaken a gate, change required check names, or introduce workflow-level path filters on required checks without confirmed branch-protection/ruleset configuration and an approved migration.
- Concurrency groups must isolate workflow + PR/ref. A new commit may cancel only superseded runs for the same PR/workflow; never cancel another PR, release or scheduled validation.
- Report exact head SHA and run IDs. A new commit invalidates earlier exact-head verification.
- Classify each check as success, failure, queued, in progress, cancelled, skipped or unavailable. Never report non-success as success.
- For infrastructure failures, distinguish transient registry/runner/network errors from deterministic code failures; retry only within a bounded policy.

## Phase F — PR, merge and closeout

PR body must state:
- canonical issue and correct relationship (`Closes` only if all acceptance criteria are complete; otherwise `Part of`);
- evidence, scope, non-goals and changed files;
- compatibility/security implications;
- tests/commands actually run and not run;
- exact head SHA and CI status;
- self-review findings and resolution;
- remaining issue acceptance criteria and next action.

Before merge:
1. Review the complete diff and affected call sites/contracts.
2. Verify applicable required checks on the exact current head SHA.
3. Resolve substantive findings; never weaken gates to obtain green.
4. Do not merge another session's PR or claim independent review when only self-review occurred.
5. Do not publish/deploy or change branch protection without explicit maintainer authorization.

6. Do not end Phase F with a merge recommendation when routine merge is authorized. The PR-owning Worker must merge its own PR after exact-head gates, self-review and any actually enforced approval/queue requirements pass. Use an expected-head-SHA guard and verify the resulting merge commit on main.
7. A Coordinator may merge a Worker PR only after the Worker has recorded completion and an explicit merge-ready handoff in the canonical Issue/PR; Coordinator role alone never transfers branch ownership.
8. If GitHub rejects merge, record its exact response and the specific unmet rule/permission. Never invent a maintainer approval requirement or bypass branch protection. Continue independent authorized work.
9. Update the canonical Issue after merge and close it only when every acceptance criterion is evidenced as complete. A recommendation/report is not completion.

Before ending:
- inspect local status, worktrees, branch and remote refs;
- verify own PR/branch state and exact SHA;
- update the canonical issue/PR with evidence and next action;
- delete only the agent's own merged branch when safe and not used as another PR's base;
- preserve other sessions' branches and all unverified unique work;
- leave unfinished work safely resumable.


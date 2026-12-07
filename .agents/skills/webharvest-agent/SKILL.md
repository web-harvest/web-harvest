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

Resolve `PROJECT_REF` and `.agent/project.yml`, then follow the single normative lifecycle, routing, claim/lease, Coordinator recovery, WAITING, Worker takeover and ownership rules in [docs/AGENT_MULTI_PROJECT_PROTOCOL.md](../../docs/AGENT_MULTI_PROJECT_PROTOCOL.md) §§1–7. This skill does not define a parallel state machine. A same-chat continuation retains its verified Session ID; a replacement chat creates a new one. Missing/malformed profile, unsupported adapter or unreadable ledger means fail closed for ownership-changing operations.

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

A Coordinator reads the complete #680 ledger and validates the effective claim chain using raw GitHub metadata; a Worker reads its canonical task Issue/PR. Rebuild live main, open Issues/PRs, branches, changed paths and exact-head checks. Publish the appropriate session event and, for a Coordinator, a timestamp-valid checkpoint before dispatch. All claim eligibility, lease renewal, WAITING and takeover decisions follow [docs/AGENT_MULTI_PROJECT_PROTOCOL.md](../../docs/AGENT_MULTI_PROJECT_PROTOCOL.md) §§2–7.

Inspect local branch/worktree status when the execution environment provides a local checkout. A new chat can recover only committed/pushed remote state and canonical GitHub records.

## Phase B — claim and collision check

Before editing or creating a branch, satisfy the normative claim-eligibility and ownership-read-back requirements in [docs/AGENT_MULTI_PROJECT_PROTOCOL.md](../../docs/AGENT_MULTI_PROJECT_PROTOCOL.md) §§3 and 5. WebHarvest uses the canonical task Issue/PR for Worker ownership and #680 for Coordinator ownership. Do not duplicate claim templates, timestamp rules or transfer logic here.

Compare expected paths against all open PR changed-file lists. Shared CI workflows, Maven root/build files, action lockfiles, plugin SPI and runtime contracts require an explicit issue and ownership check. Never commit to another agent's branch or add commits to another PR without a verified transfer.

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

The generic distinction between PR ownership and merge authority is defined in [docs/AGENT_MULTI_PROJECT_PROTOCOL.md](../../docs/AGENT_MULTI_PROJECT_PROTOCOL.md) §5.3. Apply the following WebHarvest delivery procedure.

PR body must state:
- canonical issue and correct relationship (`Closes` only if all acceptance criteria are complete; otherwise `Part of`);
- evidence, scope, non-goals and changed files;
- compatibility/security implications;
- tests/commands actually run and not run;
- exact head SHA and CI status;
- substantive self-review findings and resolution;
- remaining Issue acceptance criteria and next action.

Before merge:
1. Review the complete diff and affected call sites/contracts.
2. Verify applicable required checks on the exact current HEAD SHA.
3. Resolve substantive findings; never weaken gates to obtain green.
4. A separate independent review is not required by default; do not claim one when only self-review occurred.
5. Do not publish/deploy or change branch protection without explicit Maintainer authorization.
6. The PR owner may merge after all exact-HEAD checks, documented self-review, substantive-finding resolution and actually enforced approval/queue requirements pass. Use an expected-head-SHA guard and verify the resulting merge commit on main.
7. A Coordinator may merge a Worker-owned PR only after the Worker records a formal merge-ready HANDOFF to that Coordinator at the exact HEAD. Coordinator role alone never transfers branch ownership.
8. If GitHub rejects merge, record its exact response and the specific unmet rule/permission. Never invent a Maintainer approval requirement or bypass branch protection.
9. Update the canonical Issue after merge and close it only when every acceptance criterion is evidenced as complete.

Before ending, inspect local status/worktrees/branch refs when available; update the canonical Issue/PR with evidence and next action; delete only the agent's own merged branch when safe; preserve all other sessions' branches and unverified unique work.

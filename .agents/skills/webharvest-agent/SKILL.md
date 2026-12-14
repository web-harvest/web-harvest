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

Resolve `PROJECT_REF` and `.agent/project.yml`, then follow the single normative lifecycle, routing, claim/lease, Coordinator recovery, WAITING, Worker takeover and ownership rules in [docs/AGENT_MULTI_PROJECT_PROTOCOL.md](../../../docs/AGENT_MULTI_PROJECT_PROTOCOL.md) §§1–7. This skill does not define a parallel state machine. Before extended inspection, every new chat MUST register `SESSION STARTED` and derive its Session ID from the server-issued GitHub comment ID under Protocol §1.1; do not require or fabricate a ChatGPT/Codex conversation ID. A same-chat continuation retains its verified Session ID; a replacement chat creates a new one. Missing/malformed profile, unsupported adapter or unreadable ledger means fail closed for ownership-changing operations.

## Delivery effectiveness — mandatory for every Worker and Coordinator

- A task is one bounded outcome with explicit acceptance criteria, allowed paths, verification gates and a timebox. WebHarvest's default Worker execution window is four hours; split oversized work into independently verifiable milestones before claiming.
- Follow the normative execution-continuity, progress, closeout and stall-recovery contract in [Protocol v3 §§5.4–5.6](../../../docs/AGENT_MULTI_PROJECT_PROTOCOL.md). WebHarvest values are a 60-minute evidence-bearing progress interval and a four-hour Worker lease.
- After valid entry validation, continue through implementation/audit, exact-revision verification, substantive self-review and terminal HANDOFF/DONE CLOSEOUT without unnecessary approval pauses. A genuine blocker is recorded as non-terminal WORKER BLOCKED; STALLED is a Coordinator classification, not a transfer.
- Coordinator scheduling is closeout-first: resolve merge-ready/close-ready work and Coordinator-owned blockers before new dispatch. Keep Dispatch PAUSED until the workflow's closeout-first conditions and the normative dispatch gate both pass.
- Do not open placeholder Draft PRs, duplicate branches or cosmetic PRs. Keep PR descriptions and evidence synchronized to exact current HEAD/base SHAs.
- Task terminal states, ownership release/transfer, occupied PR/branch behavior and merge authority are defined only in [docs/AGENT_MULTI_PROJECT_PROTOCOL.md](../../../docs/AGENT_MULTI_PROJECT_PROTOCOL.md) §§2 and 5.4–5.6.

## Phase A — reconstruct state (every start and resume)

A Coordinator reads the complete #680 ledger and validates the effective claim chain using raw GitHub metadata; a Worker reads its canonical task Issue/PR. Rebuild live main, open Issues/PRs, branches, changed paths and exact-head checks. Publish the appropriate session event and, for a Coordinator, a timestamp-valid checkpoint before dispatch. All claim eligibility, lease renewal, WAITING and takeover decisions follow [docs/AGENT_MULTI_PROJECT_PROTOCOL.md](../../../docs/AGENT_MULTI_PROJECT_PROTOCOL.md) §§2–7.

Inspect local branch/worktree status when the execution environment provides a local checkout. A new chat can recover only committed/pushed remote state and canonical GitHub records.

## Phase B — claim and collision check

Before editing or creating a branch, follow the single normative Worker lifecycle in [docs/AGENT_MULTI_PROJECT_PROTOCOL.md](../../../docs/AGENT_MULTI_PROJECT_PROTOCOL.md) §§3, 5 and 6.1:

- One SESSION STARTED event must include the exact Dispatch ID and Dispatch acknowledgement: ACCEPTED; do not post a separate Worker ACK.
- Verify exactly one applicable task-authorization path: direct Maintainer authorization, Coordinator-derived authorization backed by a standing grant, or the WebHarvest MAINTAINER CHAT APPROVAL attestation when the Task Card says BOUNDED — CHAT APPROVAL. Never require duplicate direct + derived approvals.
- Create one fresh task claim after the applicable authorization; stamp and read back its raw timestamp and lease.
- Run the one consolidated §3.8 pre-edit validator. Edit only when its result is VALID; otherwise report BLOCKED.
- After VALID, own the complete implementation/test/CI-remediation loop on the same task branch/PR. Do not pause for routine Coordinator acknowledgement or another Maintainer approval. Apply §3.7.4 for bounded path adjustments and stop only the affected delta when a reserved decision is required.

The Coordinator lease, dispatch, registration receipt, assignee or lease expiry is not task ownership. Do not duplicate claim templates, timestamp rules, authorization logic or validation loops here. Compare expected paths against open PR changed-file sets and never commit to another agent's branch without the verified transfer.
## Coordinator/Worker responsibility split

- Coordinator: task readiness, Task Scope/Write Scope, ownership/collision checks, dispatch, progress supervision, blocker routing, independent handoff review and merge readiness.
- Worker: implementation, relevant tests/docs, exact-head verification, in-scope CI diagnosis/remediation, substantive self-review and terminal handoff.
- The Worker must complete the bounded delivery loop; a failed workflow is a remediation task, not a stopping point, when a safe in-scope fix exists.
- Same-session continuation preserves Session ID, Dispatch and authorization. Reclaim only the expired lease with one fresh claim/read-back; do not repeat completed entry validation unless a material trigger requires it.
- Do not require separate Coordinator echo comments or repeated user approval for routine in-scope work. Record only material progress, path deltas, blockers, transfers and terminal evidence.

## Phase C — choose the right task

1. Apply the Core-first dependency order in `docs/AGENT_WORKFLOW.md`; release readiness is a separate evidence gate.
2. Keep critical correctness/security issues visible, but do not let optional adapters displace Core architecture without evidence.
3. Exclude completed, duplicate, superseded, needs-analysis, blocked and deferred work from implementation.
4. If a design or prerequisite is unclear, perform a bounded audit and update the canonical Issue before coding.
5. Prefer completing an existing Issue/PR over creating additional Issues/PRs. Close only with acceptance and verification evidence.

The dispatch gate and ownership eligibility are defined only in [docs/AGENT_MULTI_PROJECT_PROTOCOL.md](../../../docs/AGENT_MULTI_PROJECT_PROTOCOL.md) §§3–6.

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

The generic distinction between PR ownership and merge authority is defined exclusively in [docs/AGENT_MULTI_PROJECT_PROTOCOL.md](../../../docs/AGENT_MULTI_PROJECT_PROTOCOL.md) §5.3. Apply the following WebHarvest delivery procedure.

PR body must state:
- canonical Issue and correct relationship (`Closes` only if all acceptance criteria are complete; otherwise `Part of`);
- evidence, scope, non-goals and changed files;
- compatibility/security implications;
- tests/commands actually run and not run;
- exact HEAD SHA and CI status;
- substantive self-review findings and resolution;
- remaining Issue acceptance criteria and next action.

Before merge:
1. Review the complete diff and affected call sites/contracts.
2. Verify applicable required checks on the exact current HEAD SHA.
3. Resolve substantive findings; never weaken gates to obtain green.
5. Do not publish/deploy or change branch protection without explicit Maintainer authorization.
6. Apply the normative merge-authority and HANDOFF rule in §5.3. Use an expected-HEAD guard and verify the resulting merge commit on main.
7. If GitHub rejects merge, record its exact response and the specific unmet rule/permission. Never invent a Maintainer approval requirement or bypass branch protection.
8. Update the canonical Issue after merge and close it only when every acceptance criterion is evidenced as complete.

Before ending, run the single Protocol §3.8 closeout validator and publish exactly one terminal WORKER HANDOFF or WORKER CLOSEOUT (Outcome: DONE) using Protocol §13. Do not stop after CI success: complete substantive self-review and closeout in the same active execution when evidence is available. If blocked, publish non-terminal WORKER BLOCKED; normal claim expiry still applies and does not transfer occupied resources. Include exact final SHA, exact-head CI evidence, risks, transferred resources and explicit merge/Issue-closure authority. Do not merge or close unless separately authorized. Inspect local status/worktrees/branch refs when available; preserve all other sessions' branches and unverified unique work.

---
name: webharvest-agent
description: Mandatory workflow for starting, resuming, coordinating, implementing, and closing any task in the web-harvest/web-harvest repository. Use this skill before every new or continued task.
---

# WebHarvest agent operating skill

## Local autonomous sessions (Cursor / Grok Build)

For **single-chat** autonomous **Coordinator ↔ Worker** role switching, **roadmap-defined iterations** (often **multiple PRs**, each branched from current `main` and merged to `main`), and **GitHub-first** truth, also read [.agents/skills/webharvest-local-autonomous-session/SKILL.md](../webharvest-local-autonomous-session/SKILL.md) when `SESSION_MODE=local-autonomous-executor` or the Maintainer asks to continue autonomously without re-dispatching prompts each turn.

## Purpose

Work autonomously while preserving a single, evidence-backed source of truth and preventing duplicate issues, branches, PRs, commits, CI runs, and conflicting edits.

## Quiet interaction contract

The normal user wake-up message is one line: `PROJECT_REF=<project URL>`. Treat it as a complete `auto` invocation. Resolve role, project instructions, task, tracker, ledger and checks from the profile and GitHub; do not ask the user to supply routine setup details. Execute silently through inspection, implementation, verification and closeout. Do not narrate tool calls or emit raw logs. Put detailed evidence in GitHub. Send interim chat messages only for a genuine decision or material blocker. Finish with at most five short lines unless the user asks for detail.

## Required reading

Before acting, read:
1. Repository `AGENTS.md`.
2. `docs/AGENT_WORKFLOW.md`.
3. `docs/AGENT_COORDINATOR_MEMORY.md` (mandatory for Coordinators; Workers follow its role boundary).
4. `.agent/project.yml` and the authoritative `.agent/protocol-registry.yml`; load the selected version's registered normative document.
5. `docs/AGENT_SESSION_START.md` (WebHarvest invocation adapter).
6. Roadmap Issue #1, including the independent Release Stabilization Gate.
7. The target issue, all material comments, linked PRs and dependencies.
8. The relevant module/build/test documentation and changed source/tests.

Cursor sessions also follow `.cursor/commands/start-or-resume.md`. GitHub is the only upstream/source of truth. Never use SourceForge.

## Protocol version resolution

Every Coordinator and Worker prompt accepts optional `PROTOCOL_VERSION=vN`. Validate `.agent/protocol-registry.yml` before role routing or ownership changes. Same-chat continuation inherits its immutable Session pin; a replacement chat explicitly carries forward the predecessor's version; a genuinely new session uses a permitted explicit version or, when omitted, the registry default. Pre-registry records use only `legacy_unversioned_version`. Match the resolved version across Task Card, Dispatch, authorization, SESSION STARTED and all Worker events. Fail closed on invalid registry, unknown/non-selectable version, pilot-scope violation or mismatch. Startup output reports the resolved version and resolution source. Do not define a skill-local default or duplicate normative rules.

## Phase 0 — resolve project and route the session

Resolve `PROJECT_REF`, `.agent/project.yml` and `.agent/protocol-registry.yml`; load the registry-selected normative document, then follow its single lifecycle, routing, claim/lease, Coordinator recovery, WAITING, Worker takeover and ownership contract §§1–7. This skill does not define a parallel state machine. Before extended inspection, every genuinely new chat MUST register `SESSION STARTED` and derive its Session ID under Protocol §1.1: a dispatched Worker uses `web-harvest:session:dispatch:<exact Dispatch ID>`; a new chat without a Dispatch ID uses `web-harvest:session:gh-comment:<raw SESSION STARTED comment ID>`. Never require or fabricate a ChatGPT/Codex conversation ID. A same-chat continuation retains its verified Session ID. Worker continuation uses exactly `SAME_CHAT_RESUME` or `NEW_CHAT_REPLACEMENT`; follow the canonical packet, readiness and manual-transport rules in §5.2.1 in the normative document selected by the [protocol registry](../../../.agent/protocol-registry.yml). Missing/malformed profile, unsupported adapter or unreadable ledger means fail closed for ownership-changing operations.

## Delivery effectiveness — mandatory for every Worker and Coordinator

- A task is one bounded outcome with explicit acceptance criteria, allowed paths, verification gates and a timebox. WebHarvest's default Worker execution window is four hours; split oversized work into independently verifiable milestones before claiming.
- Follow the normative execution-continuity, progress, closeout and stall-recovery contract in §§5.4–5.6 in the normative document selected by the [protocol registry](../../../.agent/protocol-registry.yml). WebHarvest values are a 60-minute evidence-bearing progress interval and a four-hour Worker lease.
- Each Worker owns one task/branch/PR end-to-end: inspect, implement/audit, test, open/maintain the PR, remediate in-scope CI failures, verify the exact revision, self-review and deliver a terminal merge-ready HANDOFF/DONE CLOSEOUT without unnecessary approval pauses. A genuine blocker is recorded as non-terminal WORKER BLOCKED; STALLED is a Coordinator classification, not a transfer.
- Coordinator scheduling is parallel by default: dispatch independent ready tasks up to the profile's Worker limit while reviewing/merging completed PRs. A merge-ready PR does not pause unrelated work; a task-specific Coordinator decision blocks only that task and its dependents. Keep Dispatch OPEN while safe independent work and capacity exist.
- Do not open placeholder Draft PRs, duplicate branches or cosmetic PRs. Keep PR descriptions and evidence synchronized to exact current HEAD/base SHAs.
- Task terminal states, ownership release/transfer, occupied PR/branch behavior and merge authority are defined only in the normative document selected by the [protocol registry](../../../.agent/protocol-registry.yml), §§2 and 5.4–5.6.

## Phase A — reconstruct state (every start and resume)

A Coordinator reads the complete #680 ledger and validates the effective claim chain using raw GitHub metadata; it rebuilds the queue and dispatches multiple independent ready tasks up to the configured Worker limit while reviewing completed PRs. Each Worker reads its canonical task Issue/PR and owns one PR end-to-end. Rebuild live main, open Issues/PRs, branches, changed paths and exact-head checks. Publish the appropriate session event and, for a Coordinator, a timestamp-valid checkpoint before dispatch. All claim eligibility, lease renewal, WAITING and takeover decisions follow the normative document selected by the [protocol registry](../../../.agent/protocol-registry.yml), §§2–7.

For Coordinator election/recovery, apply Protocol §4.2: honor a valid exact-successor or UNASSIGNED HANDOFF first; otherwise distinguish expiry election from a separately timestamped Maintainer forced takeover; carry the monotonic Coordinator generation plus exact claim ID on every Coordinator/dispatch write; reject stale generations after full ledger read-back. Manual GitHub-only operation is logical fencing, not atomic single-writer exclusion. A Coordinator takeover never transfers Worker task/PR/branch/path ownership. In single-account mode, a forced-takeover authorization must have independently verifiable Maintainer provenance; a ChatGPT/Codex connector-authored comment is not such authorization.

Inspect local branch/worktree status when the execution environment provides a local checkout. A new chat can recover only committed/pushed remote state and canonical GitHub records.

## Phase B — claim and collision check

Before editing or creating a branch, follow the single normative Worker lifecycle in the normative document selected by the [protocol registry](../../../.agent/protocol-registry.yml), §§3, 5 and 6.1:

- One SESSION STARTED event must include the exact Dispatch ID and Dispatch acknowledgement: ACCEPTED; do not post a separate Worker ACK.
- For write-capable work, verify the exact-session Coordinator-derived authorization and its standing Maintainer grant under §3.7.2 (or a valid direct task-scoped Maintainer authorization if one is already required). The Coordinator must derive the authorization automatically for in-scope tasks; do not request routine per-task user approval. For a qualifying read-only audit, verify the Coordinator-issued READ-ONLY Dispatch under §3.8.1 instead.
- For `SAME_CHAT_RESUME`, preserve the existing valid claim; create one fresh claim only when the normative same-owner reclaim/claim rules require it. For `NEW_CHAT_REPLACEMENT`, create one fresh eligible claim after exact authorization. Stamp and read back any new claim's raw timestamp and lease.
- Run the one consolidated §3.8 pre-edit validator. Edit only when its result is VALID; otherwise report BLOCKED.

The Coordinator lease, dispatch, registration receipt, assignee or lease expiry is not task ownership. Do not duplicate claim templates, timestamp rules, authorization logic or validation loops here. Compare expected paths against open PR changed-file sets and never commit to another agent's branch without the verified transfer.
## Phase C — choose the right task

1. Apply the Core-first dependency order in `docs/AGENT_WORKFLOW.md`; release readiness is a separate evidence gate.
2. Keep critical correctness/security issues visible, but do not let optional adapters displace Core architecture without evidence.
3. Exclude completed, duplicate, superseded, needs-analysis, blocked and deferred work from implementation.
4. If a design or prerequisite is unclear, perform a bounded audit and update the canonical Issue before coding.
5. Prefer completing an existing Issue/PR over creating additional Issues/PRs. Close only with acceptance and verification evidence.

The dispatch gate and ownership eligibility are defined only in the normative document selected by the [protocol registry](../../../.agent/protocol-registry.yml), §§3–6.

## Phase D — implement with low coordination cost

- One Worker = one bounded task (tracked on its canonical Issue). For WRITE tasks, one Worker owns one branch and one PR; READ_ONLY_AUDIT tasks have neither and follow Protocol §3.8.1. Multiple bounded tasks may relate to one umbrella Issue; independent Workers may run in parallel up to the profile limit.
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

The generic distinction between PR ownership and merge authority is defined exclusively in the normative document selected by the [protocol registry](../../../.agent/protocol-registry.yml), §5.3. Apply the following WebHarvest delivery procedure.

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

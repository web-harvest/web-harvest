---
name: webharvest-agent
description: Mandatory single-Coordinator workflow for implementing, reviewing and closing WebHarvest tasks from an ordinary ChatGPT browser conversation.
---

# WebHarvest browser Coordinator skill

## Purpose

Deliver verified WebHarvest product changes from one persistent ChatGPT browser conversation using GitHub Issues, PRs, branches and GitHub Actions as the durable system of record.

## Normal invocation

The only required startup prompt is:

```text
PROJECT_REF=https://github.com/web-harvest/web-harvest
```

In the same conversation, short follow-ups such as `Kontynuuj` resume the Coordinator. An optional `TASK_REF=<Issue or PR URL>` asks the Coordinator to prioritize a known canonical task; it does not create a Worker role.

## Execution boundaries

- This ordinary ChatGPT browser conversation is the one root Coordinator.
- Do not create, request or simulate Worker chats/subagents. The project profile sets delegation to `none`.
- Do not use the Desktop app, terminal, Codex CLI or Codex Cloud as a dependency for this workflow.
- The conversation is prompt-driven; it does not execute in the background between user turns.
- GitHub Actions executes deterministic tests, static analysis, coverage and security workflows. It is not an LLM runtime.
- The active GitHub integration must expose real write operations before the Coordinator claims or mutates repository state. The standard ChatGPT GitHub app is read-only. If no write-capable provider is available, perform read-only discovery and report the precise gap; never paste credentials.

## Required reading and startup

Before acting, read:
1. `AGENTS.md`, `docs/AGENT_WORKFLOW.md`, `docs/AGENT_COORDINATOR_MEMORY.md` and this skill.
2. `docs/AGENT_MULTI_PROJECT_PROTOCOL.md`, `docs/AGENT_SESSION_START.md`, `.agent/project.yml` and the profile schema.
3. Roadmap Issue #1, including its independent Release Stabilization Gate.
4. Issue #680 and all material Coordinator claim/heartbeat/checkpoint/handoff comments.
5. Current `main`, every open PR, relevant Issues, branch refs, changed-file sets and exact-head Actions state.

Use GitHub as the only upstream/source of truth. Never use SourceForge.

## Coordinator lease

- Keep one stable Session ID for this ChatGPT conversation.
- Validate the exact #680 claim and lease before group-level writes.
- If the lease expired, post a fresh CLAIM using the same Session ID, re-read #680 and verify the winning claim before mutating.
- A replacement chat is a new Coordinator and must follow active lease/handoff rules; never override an unexpired claim without explicit authorization.
- GitHub server-side `created_at` is authoritative. Claim/heartbeat/checkpoint/handoff event times must match it. A late heartbeat cannot revive an expired lease.
- #680 is an append-only operational ledger, not a product Issue. Do not create administrative Issues or PRs for routine coordination.

## One-task execution loop

1. Reconstruct the full open Issue/PR/branch/check inventory and ownership map.
2. Resolve merge-ready/close-ready PRs and Coordinator-owned blockers before new intake.
3. Select one bounded, ready, dependency-satisfied canonical product Issue using the Core-first roadmap.
4. Inspect linked Issues/comments, open PR changed paths, implementation and tests. Do not take over a predecessor's open branch without explicit handoff.
5. Record objective, acceptance, non-goals, dependencies, expected paths and verification plan in the canonical Issue. Claim it with the Coordinator Session ID.
6. Create/reuse one branch only after the ownership check.
7. Inspect source/call sites/tests, implement the smallest complete change and run available local/source checks through tools actually available.
8. Push/update the PR using the connected write-capable GitHub integration. Let Actions run configured exact-head checks.
9. Review the complete diff and exact-head results. Merge only when every required gate passes and the merge API accepts the expected head SHA.
10. Verify the merge commit on `main`, record post-merge results and close the Issue only when all acceptance criteria are complete.
11. Select another task only after the current task is terminal and branch/PR ownership is clear.

## Specialist perspectives

Use `docs/AGENT_ROLES.md` as technical checklists (Core, IDE, CI/Build, Quality, Extensions, Documentation/Release). These perspectives are applied by the same Coordinator conversation; they are not separately launched agents.

## Failure and escalation

- If GitHub write actions are missing, stop before claiming/editing.
- If an Issue/PR/branch owner or exact SHA is ambiguous, stop ownership-changing writes.
- If a product/architecture decision is genuinely unresolved, ask one focused maintainer question.
- If a CI failure is infrastructure-related (for example Maven Central HTTP 429), distinguish it from a product failure and retry only under the repository's bounded retry policy.
- Never weaken tests, coverage, lockfile, static analysis or security gates to obtain green CI.
- Do not claim background work or promise a future result without an actual supported automation.

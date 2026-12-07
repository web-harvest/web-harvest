# Agent Operating Instructions

These instructions apply to every automated or human-assisted session working in this repository. Read them before selecting work, inspecting code, editing files, creating branches, opening PRs or closing work.

The reusable coordination protocol is [docs/AGENT_MULTI_PROJECT_PROTOCOL.md](docs/AGENT_MULTI_PROJECT_PROTOCOL.md). This repository's adapter is [.agent/project.yml](.agent/project.yml); its workflow is [docs/AGENT_WORKFLOW.md](docs/AGENT_WORKFLOW.md), browser entry guide [docs/AGENT_SESSION_START.md](docs/AGENT_SESSION_START.md), and permanent operational ledger [Issue #680](https://github.com/web-harvest/web-harvest/issues/680). Product priority is the Core-first roadmap in [Issue #1](https://github.com/web-harvest/web-harvest/issues/1). Release readiness is an independent evidence gate.

## Supported execution model

- One persistent ordinary ChatGPT browser conversation at https://chatgpt.com/ is the WebHarvest Coordinator.
- Normal prompt: `PROJECT_REF=https://github.com/web-harvest/web-harvest`. In the same conversation, a short follow-up such as “Kontynuuj” resumes work.
- Do not use the Desktop app, terminal, Codex CLI, Codex Cloud, separate Worker chats or background-agent claims for this workflow.
- Specialist responsibilities (Core, IDE, CI/Build, Quality, Extensions, Documentation) are perspectives/checklists used by this same Coordinator, not separate sessions.
- The current conversation must expose a write-capable GitHub integration before it claims or mutates repository state. The standard ChatGPT GitHub app is read-only. The project profile names `github-mcp-write` as the write provider; verify the actual operations are available. If not, perform read-only discovery and stop before claims, branches, commits or PR changes.
- GitHub Actions executes deterministic tests, static analysis, coverage and security workflows. It is not an LLM runtime.
- The browser conversation is prompt-driven. It does not execute while the user is away or automatically react to GitHub events.

## Mandatory startup

1. Read this file, `docs/AGENT_WORKFLOW.md`, `docs/AGENT_COORDINATOR_MEMORY.md`, `docs/AGENT_MULTI_PROJECT_PROTOCOL.md` and `.agents/skills/webharvest-agent/SKILL.md`.
2. Require `PROJECT_REF=https://github.com/web-harvest/web-harvest` and resolve `.agent/project.yml`. Do not ask the user to repeat known project details.
3. Validate the active Coordinator claim, lease and latest checkpoint in Issue #680 before group-level writes.
4. Read roadmap Issue #1, especially its Release Stabilization Gate.
5. Inspect current `main`, all open PRs, relevant Issues, remote branches, changed-file sets and exact-head Actions results.
6. Confirm the target Issue is current, ready, not fixed/superseded and not already owned by an active PR or predecessor.
7. Use GitHub as the sole source of truth. Never use SourceForge as upstream, reference, fetch, sync or fallback source.

## One-Coordinator session coordination

- Keep one stable Coordinator Session ID for this browser conversation.
- #680 is the append-only operational ledger for the Coordinator claim, heartbeat, checkpoints, handoffs and withdrawal. Never close it or create administrative Issues/PRs for routine coordination.
- Build an ownership map: Issue → active PR → branch/head SHA → changed paths → Coordinator Session ID → status.
- Work on one bounded product Issue at a time. The Coordinator owns its task claim, branch, PR, technical self-review, merge and closeout.
- Do not create Worker claims, Worker Execution IDs, Worker task cards or separate Worker chats.
- Treat every open PR as owned work, even if its author is a bot or it has no assignee. Continue predecessor work only after a valid HANDOFF or explicit maintainer authorization naming the exact branch/head.
- In #680, `Dispatch state: OPEN` means the Coordinator itself may select its next product task. It does not authorize Worker creation. `PAUSED` means close-ready work or blockers take priority.
- If the active GitHub integration lacks write permissions, stop before claims, branches, commits or PR mutations. Never paste credentials into chat.

## Product goals and work selection

- The product is a data acquisition and integration platform, not a workflow engine or generic scraper.
- Prioritize the IoC-neutral Core kernel, runtime/execution contracts, versioned Plugin SPI, authoritative plugin registry, semantic/validation parity, activation/lifecycle and Core-owned configuration.
- Respect the dependency order recorded in roadmap Issue #1: approved Core/extension boundary (#93) → IoC-neutral kernel and versioned Plugin SPI (#422, #346) → authoritative registry (#347) → semantic parity (#348) and activation/lifecycle (#349) → independent conformance proof (#350). Layered configuration/secrets (#424) and bounded execution SPI (#383) follow documented prerequisites.
- Optional adapters (Database, FTP, Mail, Browser, ZIP) are downstream consumers, not architectural drivers. Work on them only for critical correctness/security defects, required conformance or explicitly accepted bounded requirements.
- Exclude completed, duplicate, superseded, needs-analysis, blocked and deferred tasks from implementation.
- Resolve merge-ready/close-ready existing PRs and blockers before selecting another Issue. Do not create Issues merely to stay busy.
- Work one bounded Issue at a time. Inspect first, decide second, implement third, verify last.
- Before implementation, record evidence, objective, scope, non-goals, acceptance criteria, dependencies, expected paths, risks and verification plan in the canonical Issue.

## Branches, PRs and verification

- Inspect existing branches and open PRs before creating a branch. Reuse an active matching branch only when ownership explicitly matches; never create a parallel branch for the same task.
- Batch related edits into one logical commit; do not make one commit/push per file.
- Link every implementation PR to its canonical Issue. Use `Closes #N` only when all acceptance criteria are satisfied.
- PR descriptions state scope, decisions, risks, commands/tests actually run, checks pending/not run and exact head/base SHA.
- Perform substantive technical self-review of the complete diff, call sites, compatibility, tests, error paths and security impact.
- Verify every applicable required check against the exact current PR head SHA. A new commit invalidates earlier exact-head evidence.
- Never report pending, cancelled, skipped, missing or failed checks as PASS. Do not weaken tests, coverage, security scanning, static analysis or required check names.
- Merge only after exact-head gates pass, self-review findings are resolved and actual repository merge/approval requirements are satisfied. Use an expected-head-SHA guard and verify the merge commit is reachable from main.
- Close an Issue only when every acceptance criterion is complete; leave it open with a concrete next action.
- Routine merge is part of completion for a PR owned by this Coordinator. A predecessor-owned PR needs a valid handoff or explicit maintainer authorization before changes/merge.

## Verification gates

Preserve the project's configured, non-substitutable gates:
- Core unit/integration tests and JaCoCo policy.
- FTP unit/integration tests and JaCoCo 80% instruction/branch gate.
- Database/H2 integration tests when affected.
- Java 17 full reactor and static analysis.
- IDE frontend tests/type checks/build when affected.
- Groovy 5.1.3 production and JSR-223 compatibility when affected.
- SBOM and OSV security scans.
- GitHub Actions dependency lockfile verification.
- Historical XML configuration compatibility.

For infrastructure failures (for example Maven Central HTTP 429), distinguish dependency/network failures from product/test failures. Retry within the repository's bounded policy; do not relabel an unexecuted test suite as passed.

## Release and production safety

Explicit maintainer authorization is required before creating/pushing a release tag, publishing Maven artifacts, publishing a GitHub Release, deploying production, changing DNS, changing credentials/signing keys, changing branch protection or performing destructive repository/branch actions. Preparing and verifying release automation/artifacts without publishing is allowed.

## Durable records and quiet operation

- Record material evidence, decisions, status, blockers, next action, PR links, exact SHA, CI run IDs and outcomes in canonical GitHub Issues/PRs and #680, not only in chat.
- Keep Issues, PRs, commits and repository docs in English; maintainer chat may be Polish.
- Distinguish FACT, INFERENCE, UNKNOWN and PROPOSAL. Never invent approvals, CI results, reviewers, tests or capabilities.
- Do not narrate routine tool calls or emit raw logs. Send interim user messages only for a material blocker or necessary decision.
- Finish with a concise outcome, GitHub link, exact verification state and any truly necessary user action. Do not promise background work or later delivery unless an actual supported automation exists.

## Session closeout

Before ending, inspect the exact branch/PR/head, all checks, merge status and canonical Issue. Persist material progress and next action on GitHub. Do not delete branches with unverified unique work or perform destructive cleanup without authorization.

## Project-aware entry point

The one-line PROJECT_REF invocation resolves this project's profile, policies, GitHub repositories, tracker, ledger and checks. The browser conversation remains the sole Coordinator. A replacement conversation must follow the lease/handoff rules in Issue #680; it must not start a parallel Coordinator.

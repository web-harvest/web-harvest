# Agent Work Selection, Release Gate and PR Workflow

This workflow governs WebHarvest implementation from one persistent ChatGPT browser Coordinator. Its purpose is completed, verified product work, not session count or Worker activity.

## 1. Product objective and independent release gate

WebHarvest is a data acquisition and integration platform connecting many sources to many targets through plugins and stable runtime contracts. It is not a workflow engine or a generic web-scraper product.

Keep two workstreams distinct:
- **Product architecture and capability:** Core, Plugin SPI, registries, runtime semantics and downstream integration.
- **Release stabilization:** tests/coverage, Javadoc, compatibility, packaging, security and distribution evidence.

A release blocker must remain visible, but release work must not silently redefine product architecture priorities. Publication, tagging and production deployment require explicit maintainer authorization.

## 2. Non-negotiable engineering sequence

Inspect first. Decide second. Implement third. Verify last.

For each bounded Issue:
1. Read the canonical Issue, complete material comments, linked decisions, dependencies and related PRs.
2. Rebuild live GitHub state: main SHA, open Issues, open PRs, branches, changed-file sets and exact-head checks.
3. Establish that the task is current, ready, not duplicated/superseded and not already owned by an active PR or predecessor.
4. Record evidence, scope, non-goals, acceptance criteria, dependencies, expected paths, risks and verification plan.
5. Claim the task with the active Coordinator Session ID before editing.
6. Implement the smallest complete change and add meaningful regression/integration tests.
7. Review the complete diff and call sites, run applicable checks, push one focused PR and verify the exact head.
8. Merge only after required gates pass; verify the merge commit and post-merge checks.
9. Update/close the canonical Issue only when its full acceptance criteria are complete.

### 2.1 One browser Coordinator and task ownership

WebHarvest uses one persistent ordinary ChatGPT browser conversation at https://chatgpt.com/ as Coordinator. The normal user prompt is `PROJECT_REF=https://github.com/web-harvest/web-harvest`. The user does not open Worker chats or provide task cards.

Before editing, post a concise task claim on the canonical Issue:

```text
Coordinator task claim
Coordinator Session ID: <stable ID for this ChatGPT conversation>
Claimed at: <UTC time matching this comment's GitHub created_at>
Lease until: <UTC time; normally four hours after created_at>
Scope: <one bounded outcome>
Branch: <branch name, or not created yet>
Expected paths: <paths/modules>
Acceptance: <observable criteria>
```

The same Coordinator owns that task's branch and PR through review, merge and closeout.

- If another active PR/claim owns the same Issue/scope, do not create a second branch or PR. Continue only after valid HANDOFF or explicit maintainer authorization.
- Compare expected paths against all open PR changed-file lists. Shared Maven/CI/SPI/runtime contracts require a fresh ownership check.
- Do not create Issues merely to have work. Search for a canonical product Issue first.
- A checkpoint with `Dispatch state: OPEN` only permits this Coordinator to select its next product task; it does not authorize Worker creation. WebHarvest's configured delegation is `none`.
- If no safe task is ready, checkpoint `Dispatch state: PAUSED` and state the actual product blocker or decision.

### 2.2 Delivery cadence and completion

Coordination is measured by completed, verified outcomes.

- Resolve existing merge-ready/close-ready PRs and blockers before selecting a new task.
- Work one bounded product Issue at a time. GitHub Actions may run several verification jobs in parallel; these are CI jobs, not coding agents.
- After each material phase, update the canonical Issue/PR with changed paths, exact SHA, checks actually run, remaining acceptance items, blockers and next action.
- Renew the Coordinator lease only with a real, evidence-bearing heartbeat referencing its exact claim and posted before expiry. Do not manufacture heartbeats while idle.
- Outcomes are `DONE`, `BLOCKED` or `HANDOFF`.
- `DONE` requires acceptance evidence, merge where a PR exists, merge-commit verification, applicable post-merge checks and canonical Issue closure only when its full scope is complete.
- `BLOCKED` states exact evidence, missing capability or unresolved maintainer decision, unblock owner and smallest next action.
- `HANDOFF` names predecessor/successor Coordinator Session IDs, Issue/PR, branch/head SHA, changed paths, completed criteria, remaining work and checks.
- Do not open placeholder Draft PRs or cosmetic PRs. Batch related edits into one logical commit.

## 3. Product priority and issue triage

Core-first dependency order:
1. Approved Core/extension boundary (#93).
2. IoC-neutral kernel and versioned Plugin SPI (#422, #346).
3. Authoritative plugin registry (#347).
4. Semantic parity (#348) and activation/lifecycle (#349).
5. Independent conformance proof (#350).
6. Layered configuration/secrets (#424) and bounded execution SPI (#383), after documented prerequisites.

Prioritize Core impact, architectural dependencies, Issue readiness and observable acceptance. Optional integrations (Database, FTP, Mail, Browser, ZIP) are consumers of stable Core contracts, not design drivers. Work on them only for critical correctness/security defects, required conformance or explicitly accepted bounded requirements.

Exclude completed, duplicate, superseded, needs-analysis, blocked and deferred tasks from implementation. Do not use age, labels or convenience as the only selection signal.

## 4. Readiness model

An Issue is ready only when it has:
- a bounded outcome and observable acceptance criteria;
- scope and non-goals;
- known dependencies and blockers;
- expected modules/paths or enough detail to discover them safely;
- a verification plan appropriate to the change;
- no active conflicting PR/branch/owner.

If a prerequisite or design is unclear, perform a bounded evidence audit and update the canonical Issue before implementation. Ask the maintainer only for a genuine product/architecture decision.

## 5. Issue and lifecycle quality

- Keep Issues product-focused: behavior, architecture, defect, debt, test/quality, security/release engineering or user/contributor documentation.
- Do not create Issues/PRs for session starts, process routing, checkpoints, status reports or ordinary coordination.
- Treat Issue #680 as the operational ledger, not product backlog.
- Link implementation PRs to their canonical Issue.
- Do not close an Issue while acceptance criteria remain incomplete; leave one precise next action.

## 6. Branch and PR workflow

- Branch from current main using one descriptive, stable branch name.
- Inspect existing branches and open PRs first; reuse a matching active branch only when ownership explicitly matches.
- One bounded Issue normally maps to one branch and one PR.
- Do not create parallel branches for the same task, cosmetic follow-up PRs or retry-named branches.
- Batch related file edits into one logical commit. Keep CI/build/config changes within justified scope.
- PR body must state scope, decisions, risks, actual tests/commands, pending/not-run checks and exact head/base SHA.

## 7. Verification policy

Preserve the project's non-substitutable gates:
- Core unit/integration tests and JaCoCo policy.
- FTP unit/integration tests and JaCoCo 80% instruction/branch gate.
- Database/H2 integration tests when affected.
- Java 17 full reactor and static analysis.
- IDE frontend tests/type checks/build when affected.
- Groovy 5.1.3 production and JSR-223 compatibility when affected.
- SBOM and OSV security scans.
- GitHub Actions dependency lockfile verification.
- Historical XML configuration compatibility.

Read relevant workflow definitions and determine triggers, concurrency groups, job commands, dependencies, artifacts and unique guarantees. Never weaken a gate, change required check names or infer equivalence from similar names.

For infrastructure failures (for example Maven Central HTTP 429), distinguish dependency/network failures from product/test failures. Retry within bounded policy; do not relabel an unexecuted test suite as passed.

Every check is classified as success, failure, queued, in progress, cancelled, skipped or unavailable. A new commit invalidates prior exact-head verification.

## 8. Technical self-review and merge

- Review the entire diff, relevant call sites/contracts, compatibility, tests, error paths and security implications.
- Independent review is not required by default for ordinary bounded changes; never fabricate one.
- Resolve substantive findings before merge.
- Verify applicable checks against the exact current PR head SHA.
- Merge only after all required gates pass and repository protections/approvals are satisfied. Use an expected-head-SHA guard when available.
- Verify the resulting merge commit is reachable from main and classify post-merge checks accurately.
- If GitHub rejects merge, record its exact response and the specific missing requirement. Do not bypass protections.

## 9. Durable state and quiet interaction

- GitHub is the durable source of truth. Record decisions, evidence, status, blockers, PR links, exact SHA, CI run IDs and outcomes in canonical Issues/PRs and #680, not only in chat.
- Issue #680 uses append-only CLAIM, HEARTBEAT, CHECKPOINT, HANDOFF and CLAIM WITHDRAWN events. It stays open permanently.
- Keep Issues, PRs, commits and repository docs in English; maintainer chat may be Polish.
- Distinguish FACT, INFERENCE, UNKNOWN and PROPOSAL. Never invent approvals, CI results, reviewers, tests or capabilities.
- The ordinary ChatGPT browser Coordinator is prompt-driven and does not run in the background between turns.
- Do not narrate routine tool calls or emit raw logs. Send interim chat messages only for a material blocker or necessary decision.

## 10. Release and production safety

Explicit maintainer authorization is required before creating/pushing a release tag, publishing Maven artifacts, publishing a GitHub Release, deploying production, changing DNS, changing credentials/signing keys, changing branch protection or performing destructive repository/branch actions. Preparing and verifying release automation/artifacts without publishing is allowed.

# Agent Work Selection, Release Gate and PR Workflow

**Status:** WebHarvest project adapter to the project-neutral agent coordination protocol  
**Scope:** All agents and contributors in `web-harvest/web-harvest`  
**Source of truth:** GitHub repository, Issues, PRs, commits and CI  
**Governing product priority:** [Roadmap Issue #1 — Core-first architecture](https://github.com/web-harvest/web-harvest/issues/1); **independent delivery gate:** Release Stabilization Gate  
**Project reference:** `https://github.com/web-harvest/web-harvest`  
**Profile:** [`.agent/project.yml`](../.agent/project.yml)  
**Protocol registry:** [protocol registry](../.agent/protocol-registry.yml)  
**Mandatory entry point:** Root `AGENTS.md`

**Protocol selection:** Resolve the version and normative document through [the authoritative registry](../.agent/protocol-registry.yml). This workflow is protocol-version-neutral; numbered protocol section references refer to the selected normative document. Do not infer a version from this file or maintain a second default here. All Coordinator/Worker prompts accept optional `PROTOCOL_VERSION=vN`; omitted values on genuinely new sessions resolve through the registry.

## 1. Product objective and independent release gate

The product objective is to build a small, self-sufficient, IoC-neutral Core and a coherent versioned plugin/runtime platform. Core architecture is the primary engineering workstream. Optional integration modules (Database, FTP, Mail, Browser, ZIP) are downstream consumers and must not dominate work selection.

The Release Stabilization Gate is a separate delivery requirement: it determines whether a specific candidate may be released, but it does not redefine the product architecture or automatically make packaging/Javadoc/adapter work the next engineering task. Use the Core-first dependency order in §3 and roadmap Issue #1 to select product work. Keep release blockers visible and address critical security/correctness risks promptly.

The Gate covers:
1. **Implementation and compatibility:** reconcile unfinished in-scope functionality; close serious correctness defects; verify Core/runtime, plugins, XML compatibility, CLI and IDE; defer or retire out-of-scope work explicitly.
2. **Tests and engineering quality:** meaningful unit/integration/compatibility/packaging tests; required CI, coverage and static analysis; report narrow versus broad diagnostics honestly.
3. **Dependencies and security:** current direct/transitive dependency graph and shipped artifacts; reachability-based triage; compatibility-safe upgrades; document residual risks.
4. **Release engineering:** reproducible build/versioning; GitHub tags/releases/assets/checksums; Maven publication and consumer resolution; inspect actual artifacts and POM metadata.
5. **Documentation:** align installation, quick start, module/plugin/CLI/IDE, compatibility, changelog and migration docs with the exact candidate.
6. **Website:** update only after release facts and docs are verified; align version, features and links with the actual release.

Release-gate sequence: inventory/scope → implementation/compatibility stabilization → quality/security blockers → release build and GitHub/Maven distribution verification → documentation → website → final evidence-based GO/NO-GO. This sequence governs release sign-off, not the day-to-day Core architecture priority.

A green CI run or empty PR queue is not release readiness. GO requires evidence for the exact candidate: successful build and required tests/security checks, intended artifact contents, correct publication/resolution, and matching docs/site. Any release-critical unknown is NO-GO or requires an explicit, recorded maintainer exception.

No agent may publish a release, push a release tag, deploy Maven artifacts, alter signing credentials/keys, deploy production website changes or change DNS without explicit maintainer authorization. Preparing and testing the process/artifacts is permitted.

## 2. Non-negotiable engineering sequence

> Inspect first. Decide second. Implement third. Verify last.

GitHub is the only upstream and source of truth. SourceForge is legacy only: never fetch, sync, cite as upstream or use as fallback.

At session start:
1. Require `PROJECT_REF=https://github.com/web-harvest/web-harvest`; load `.agent/project.yml` and `../.agent/protocol-registry.yml`. The profile resolves the project identity, tracker, ledger, policies and verification gates.
2. Read `AGENTS.md` and this WebHarvest workflow.
3. Read Issue #1 and its Release Stabilization Gate.
4. Inspect current `main` SHA, open PRs and relevant CI.
5. Read target issue and all material comments, linked PRs and dependencies.
6. Revalidate issue scope and evidence against current `main`.
7. Before creating a branch, inspect existing branches and open PRs; reuse an active matching branch when scope and ownership align (§8).


### 2.1 Session startup and ownership adapter

Use the single normative state machines and ownership rules in the normative document selected by the [protocol registry](../.agent/protocol-registry.yml), §§2–7. This file supplies WebHarvest-specific startup inventory and engineering execution policy only.

At startup/resume, read the configured profile, root instructions, role catalog and current roadmap; inspect live main, Issues, PRs, branches, changed paths and exact-head checks. Build the ownership map required by the normative protocol. Resolve the WebHarvest ledger through `.agent/project.yml` (Issue #680); never infer ownership from PR authorship, assignees or branch names. Do not repeat claim eligibility, lease, heartbeat, WAITING or transfer rules here.

Before editing an existing Issue/PR/branch, satisfy the normative takeover and read-back requirements. For new work, use the configured task tracker and exact project-specific claim event prefix. If ownership or changed-path conflicts cannot be resolved, preserve the existing work and stop.

## 2.2 Delivery cadence, progress evidence and stalled work

The purpose of coordination is completed, verified work—not occupied Worker slots, claims, commits, Draft PRs or green checks in isolation. The normative execution-continuity, progress, STALLED classification, takeover and terminal-state rules live exclusively in the normative document selected by the [protocol registry](../.agent/protocol-registry.yml), §§5.4–5.6, with ownership governed by §§2–5.

**Product backlog versus coordination journal**
- Do not create Issues or PRs merely to start/resume chats, assign or monitor Workers, renew leases, record Coordinator checkpoints, report session status, or perform routine agent-process housekeeping. Record these events in the permanent [Coordinator ledger, Issue #680](https://github.com/web-harvest/web-harvest/issues/680) and keep canonical process documentation synchronized in one consolidated change when necessary.
- The normal Issue/PR backlog is for WebHarvest deliverables: product behavior, architecture, defects, technical debt, test/quality work, security/release engineering, and documentation that serves product users or contributors. Every product Issue states a concrete outcome and acceptance criteria; every PR implements or verifies that outcome.
- The Coordinator ledger is an operational control-plane record, not a product task. Keep it open, exclude it from product-roadmap/backlog counts and routine Worker task selection, and do not create duplicate management Issues. A process-policy change is maintainer-directed governance work; batch it rather than opening one Issue/PR per session or checkpoint.

**Bound each assignment**
- A Task Card states one observable outcome, explicit acceptance criteria, expected/allowed paths, dependencies, verification gates, specialist role, owner and timebox. It assigns exactly one Worker and one bounded task; for WRITE mode, exactly one branch and one PR. READ_ONLY audits use neither branch nor PR and follow Protocol §3.8.1.
- Default Worker execution window is one four-hour lease. Select work that can reach a merge/close decision within that window. Split larger work into independently verifiable milestones before claiming; do not let an umbrella issue become an indefinite assignment.
- WebHarvest's first and subsequent evidence-bearing progress interval is 60 minutes. The exact progress evidence, raw timestamp measurement, lease-renewal conditions and stalled recovery are defined only by Protocol §§5.4–5.5.
- A commit, PR creation, comment, or CI run alone is not meaningful progress unless it advances a named acceptance criterion.

**Task outcomes**
- `DONE`: every acceptance criterion and required verification is evidenced, no Coordinator action or task/PR/branch ownership transfer remains, and the canonical Issue is already closed or exact separate authorization permits the Worker to close it. A PR is not DONE merely because code is complete or CI is green.
- `HANDOFF`: implementation/audit work is ready for Coordinator action, review or merge, or resources must transfer. Record the exact successor or explicitly release resources as `UNASSIGNED — released for election` under Protocol §§3.2(4) and 13.
- `BLOCKED`: non-terminal. Record concrete evidence, current claim/expiry, preserved resources, unblock owner and next action. Do not release ownership or label the task DONE; normal lease expiry applies and does not transfer occupied resources.
- `STALLED`: Coordinator supervision classification after two missed progress intervals; it is not a Worker/session state and grants no takeover authority.

**PR and closeout discipline**
- Do not open a Draft PR as a placeholder before there is a coherent, reviewable implementation or evidence artifact. Open one PR for the bounded task, not a series of cosmetic PRs.
- The Worker owns the PR through implementation, CI remediation and merge-ready handoff. Keep its body synchronized with actual HEAD/base SHAs, changed paths, acceptance matrix, self-review and exact-head checks. Refresh stale evidence whenever HEAD or base changes.
- PR ownership and merge authority are governed exclusively by the normative document selected by the [protocol registry](../.agent/protocol-registry.yml), §5.3. This adapter adds no separate merge-eligibility or transfer rule.

**Coordinator throughput and manual dispatch adapter**
- Run a continuous delivery pipeline: review/merge completed PRs while independent Workers continue implementation. A merge-ready PR awaiting Coordinator review does not pause unrelated dispatch.
- Do not dispatch a conflicting task while its path/resource owner awaits a Coordinator decision/action. A task-specific wait blocks only that task and its dependent work, not the entire queue. Never exceed the profile's Worker limit.
- Treat Dispatch state OPEN only as queue eligibility. For manual transport, record `READY_FOR_MAINTAINER_START`, the exact Task Card/Dispatch ID and the acknowledgement expected in `SESSION STARTED`. Do not label it SENT or ACKNOWLEDGED: WebHarvest has no agent-runtime delivery receipt or cross-chat wake-up adapter.
- The Maintainer must open the Worker chat and provide the Task Card. A GitHub comment or Actions run is not proof that another chat was started, notified or resumed.
- A direct Maintainer task card/reference bypasses auto-selection only, not ownership, readiness or changed-path checks. For replacement work, use the continuation Dispatch and takeover path in Protocol §5.5.
- If the Worker fails to progress, follow Protocol §5.5; do not duplicate a Worker or take over an occupied Issue/PR/branch without the explicit authority required by Protocol §§3.7 and 5.2.
- Keep Dispatch OPEN while independent ready tasks and Worker capacity exist and the Coordinator checkpoint/authorization gates are valid. PAUSE for a concrete global blocker, invalid Coordinator state, exhausted capacity or unresolved cross-task collision—not merely because a PR awaits review.
- Each coordination cycle must end with at least one of: verified merge/Issue close; blocker removed; stalled task classified and recovery action recorded; or a checkpoint explaining why no safe closeout action is currently possible. “Reviewed the queue” is not an outcome.
- Each Worker owns one active task and one PR end-to-end. Reuse a Worker chat for another task only after terminal handoff/closeout and claim release. Never give one Worker multiple active tasks.
- Track opened versus merged/closed PRs, open Draft count and age, Issues closed, stalled assignments and exact-head CI failures at each material checkpoint. If the review/merge backlog exceeds the Coordinator's sustainable capacity for two consecutive checkpoints, reassess intake size and review cadence; pause only when capacity is genuinely saturated. Do not pause independent Workers merely because PRs are awaiting review.
- Do not optimize metrics by weakening gates, closing incomplete Issues, deleting unique branches or splitting work into cosmetic PRs.

## 2.3 Session registry adapter

The generic lifecycle, event meanings and observer contract are defined exclusively in the normative document selected by the [protocol registry](../.agent/protocol-registry.yml), §§2 and 7. WebHarvest stores the append-only Coordinator ledger in Issue #680; its event prefixes are declared in `.agent/project.yml`. This section adds no alternative lifecycle or ownership semantics.

## 3. Product priority and issue triage

Product architecture priority and issue-severity labels are separate dimensions. A P0 label does not automatically make an optional adapter the next engineering task.

**Core-first product priority:**

1. **Kernel independence (#422):** plain-Java composition, runtime-owned lifecycle, no mandatory IoC container or framework types in the kernel, independent Core runtimes, and XML compatibility isolated at an adapter boundary.
2. **Core/extension boundary (#93):** retain only the minimal self-sufficient execution primitives in Core; Database, FTP, Mail, Browser and ZIP remain optional integrations unless source-backed workflow semantics prove otherwise.
3. **Versioned Plugin SPI (#346):** stable provider identity, descriptor/version compatibility, XML bindings, typed configuration, capability contracts and lifecycle.
4. **Authoritative registry (#347):** deterministic immutable generations shared by discovery, dispatch, metadata and validation; explicit enablement/authorization; safe provider lifecycle.
5. **Semantic parity and policy (#348, #349):** Core-owned capability projection, consistent validation/runtime snapshots, permission enforcement and resource/lifecycle isolation.
6. **Independent conformance (#350):** out-of-tree plugin proof against the exact Core contract/artifact.
7. **Core configuration/execution contracts (#424, #383):** layered parameter/secret contexts and technology-neutral bounded/partitioned execution, ordered by their prerequisites.

Optional integration modules are downstream consumers of Core contracts. Adapter-specific enhancements must not displace the Core queue. Work on an adapter is justified when it fixes a critical correctness/security regression, proves a required Core contract, or is explicitly approved as a bounded independent requirement.

Issue labels retain their impact meaning:

| Label | Meaning | Scheduling |
|---|---|---|
| `priority:P0` | Critical security exposure, data loss/corruption, or severe release blocker with evidence | Immediate risk triage; implementation still respects architectural dependencies |
| `priority:P1` | Core/runtime correctness, compatibility, serious security remediation, verified active Gate blocker | First implementation queue |
| `priority:P2` | Normal maintenance, CI, dependency hygiene, release/docs work not currently blocking | After P0/P1 |
| `priority:P3` | Later product, IDE or plugin capabilities not blocking current Core milestones | Later |
| `priority:P4` | Proposal/exploration without accepted contract | Backlog; never auto-implement |

Priority describes impact, not effort, age, readiness or wording. Gate dependency and Core architectural dependency order work within a priority. Never invent priority.

## 4. Readiness model

Use exactly one readiness classification:
- `status:ready`: bounded scope, current evidence, acceptance criteria, dependencies and verification plan exist.
- `status:needs-analysis`: audit, reproduction, design comparison or maintainer decision is required.
- `status:blocked`: concrete prerequisite prevents progress; name the unblock condition.
- `status:deferred`: intentionally outside current delivery horizon; state reconsideration trigger.

High priority does not imply ready. Never create implementation PRs for needs-analysis, blocked or deferred issues.

## 5. Type and area metadata

Use applicable `type:bug`, `type:security`, `type:feature`, `type:maintenance`, `type:audit`, `type:docs`, `type:architecture` and existing `area:*` labels. Do not create labels ad hoc. If labels are unavailable, record a **provisional** priority/readiness classification in the issue body and report the missing label; body fields do not mean GitHub labels were applied. Issue forms collect triage metadata but do not automatically apply labels.

## 6. Issue quality and lifecycle

Before marking ready, an issue must contain:
1. Objective/problem and intended outcome.
2. Evidence (paths, call sites, reproduction, CI); distinguish FACT/INFERENCE/UNKNOWN/PROPOSAL.
3. Scope and explicit non-goals.
4. Observable acceptance criteria.
5. Dependencies and related issues/PRs.
6. Verification plan, including manual checks.
7. Compatibility/security risks or "none identified".
8. Gate workstream and release impact/dependency.

For every open issue, inspect body, comments, linked PRs, current `main` and evidence:
- Close completed only when all acceptance criteria are satisfied; cite fixing PR/commit and verification.
- Close duplicates/obsolete/superseded only with reason and canonical links.
- Retain historical decision records only while they have a real unresolved deliverable.
- Rewrite/split partially completed work; do not close because a related PR merged.
- Never mass-close or bulk-relabel without individual verification.

## 7. Work selection algorithm

1. Inspect current `main`, open PRs, required checks and relevant issue activity.
2. Build the queue from verified priority/readiness metadata and the Core-first dependency order in §3.
3. Select the earliest incomplete, unblocked Core architectural prerequisite with concrete acceptance criteria. Do not select FTP/Database/Mail/Browser/ZIP work merely because it is easier, newer or already familiar.
4. Keep critical correctness/security defects visible. A narrow adapter fix may proceed when it protects runtime correctness or validates a Core contract, but it must not become an open-ended adapter workstream.
5. Exclude completed, duplicate, superseded, blocked, deferred and needs-analysis work from implementation selection.
6. Reconfirm one bounded issue against current `main`; inspect its body, comments, linked PRs, implementation call sites and tests.
7. If the next architectural step is underspecified, perform a bounded evidence-first analysis and update the canonical issue/roadmap before coding.
8. Deliver and close complete issues with exact-head CI evidence. Prefer real acceptance/closure over creating additional PRs or splitting work into cosmetic increments.

Do not select solely by age, convenience, title prefix, issue count pressure, adapter availability or the presence of a P0 label. Do not let a large umbrella issue monopolize all engineering capacity when independent Core milestones can be completed. Before any auto-selected Worker claim, apply the explicit dispatch gate in §2.2; a missing or stale `OPEN` checkpoint is a fail-closed pause.

## 8. Branch and PR workflow

- Use a short-lived branch from current `main`; one bounded issue per PR by default.
- One bounded task = one branch = one PR, unless a documented architectural dependency requires a PR stack.
- Implementation, test, CI-fix and rebase iterations stay on the same branch.
- Names such as `verify2`, `verify3`, `rebased-final`, `main2` and similar are not justification for new branches.
- A new branch requires a genuinely new work scope or a deliberate split of independent changes.
- Before reusing an existing branch, verify its scope, current SHA, work ownership and related PRs.
- An agent must not overwrite or delete branches belonging to another active session.
- Before editing, record the ownership claim in the canonical issue and compare expected paths with every open PR's changed-file set.
- Same-file overlap is prohibited unless both owners agree on exact non-overlapping hunks and record the agreement in GitHub.
- Batch all related changes into one logical commit. Prefer useful local verification when available, but do not make a local checkout, local build tool or local network a prerequisite when a supported remote editing/commit path and configured GitHub Actions can validate the exact PR HEAD. Follow the mandatory environment discovery and fallback policy in the normative document selected by the [protocol registry](../.agent/protocol-registry.yml), §9.1.
- Task/branch/PR ownership and transfer are governed exclusively by the normative document selected by the [protocol registry](../.agent/protocol-registry.yml), §5. Other sessions must not push to an owned branch without a valid transfer and read-back.
- Never create a PR for work already represented by an open PR or canonical issue; update the existing thread instead.
- PR body states issue link, problem/evidence, scope/non-goals, implementation, compatibility/security risks, tests/commands actually run, skipped/pending/environment-limited checks and exact head SHA.
- Use `Closes #N` only when the PR fully satisfies the issue.
- Update the canonical issue with PR link, status, dependencies, evidence and next action.

## 9. Technical self-review, verification and merge

### 9.0 Remote Core verification path

For changes affecting `webharvest-core/**`, the active `.github/workflows/semantic-core-ci.yml` is the primary remote verification path when local Maven/build execution is unavailable or impractical. On the inspected `main` workflow revision it:

- runs for pull requests targeting `main` when the changed paths include `webharvest-core/**`, `pom.xml`, `checkstyle.xml`, `spotbugs-include.xml` or the workflow itself;
- provisions Ubuntu, Temurin Java 17 and Maven caching;
- runs `mvn --batch-mode --no-transfer-progress -U -Dquality=true -pl webharvest-core -am verify`;
- performs independent Checkstyle/Failsafe diagnostics on failure and checks/uploads JaCoCo diagnostics;
- runs the Groovy 5.1.3 production dependency/runtime and JSR-223 checks for PRs targeting `main`; and
- supports `workflow_dispatch`.

Workers MUST re-read the workflow on the current base/PR revision because its triggers and commands can change. A successful run proves only the checks actually executed by that run; it does not automatically satisfy unrelated reactor, FTP, database, SBOM/OSV, lockfile, XML compatibility or release gates. Verify every applicable gate separately against the exact PR HEAD. If the PR trigger does not execute, diagnose the trigger/permissions and use manual dispatch only when available. GitHub Actions is a CI/build/test executor, not a ChatGPT Worker/session runtime.


Before requesting merge, the PR owner performs and records a substantive technical self-review proportionate to the change:
- Read the complete diff and inspect affected call sites/contracts.
- Check error paths, resource lifecycle, concurrency and security implications where relevant.
- Check API/XML/plugin/runtime compatibility and packaging effects where relevant.
- Confirm tests exercise behavior rather than merely implementation details.
- Inspect generated artifacts/configuration changes and ensure no secrets or unrelated files.
- Record findings and their resolution in the PR or Issue.

For WebHarvest verification, use the exact-revision gates in `.agent/project.yml` and this workflow. A new commit invalidates earlier exact-HEAD evidence. Preserve Core/FTP coverage, H2 integration when affected, Java 17 reactor/static analysis, XML compatibility, Groovy/JSR-223, SBOM/OSV and dependency lockfile gates. Never weaken a gate to obtain green CI.

PR ownership and merge authority are governed exclusively by the normative document selected by the [protocol registry](../.agent/protocol-registry.yml), §5.3. This workflow does not define a second merge policy.

### 9.1 WebHarvest post-merge closeout evidence

After a permitted merge, record the merged PR state, merge commit SHA, reachability from the default branch, exact-head CI evidence, applicable post-merge checks, completed acceptance criteria and remaining Issue work. Close the canonical Issue only when every acceptance criterion is demonstrably complete. Update the Coordinator checkpoint when acting as Coordinator.

Escalate unresolved product/architecture choices, high-risk security judgment, release publication, production deployment, destructive actions or missing authorization to the Maintainer. Do not bypass branch protection, approvals, required checks or merge queues.

## 10. Fire-and-forget CI cadence

1. Batch related changes and run useful available local/source checks when practical; local checks are not a prerequisite when configured GitHub Actions provide the authoritative exact-HEAD verification. Follow the normative document selected by the [protocol registry](../.agent/protocol-registry.yml), §9.1.
2. After a commit/PR, record exact SHA and run links when available.
3. Continue independent work rather than polling/waiting on unrelated Actions.
4. Revisit runs at merge, Gate-completion and closeout decision points.
5. Classify queued/in-progress/success/failure/cancelled/skipped accurately.
6. Never merge or declare a gate satisfied without successful evidence.

## 11. Dependency and security work

- No blanket dependency upgrades.
- Establish current direct/transitive/test dependency trees and actual shipped runtime packaging.
- Map vulnerable dependency use sites and exploit preconditions; classify reachable, conditionally reachable, not reachable or unknown.
- Check fixed versions and Java/runtime compatibility before migration.
- Separate library families into focused PRs; compare effective POMs and resolved trees.
- Keep residual findings visible until verified remediation.

## 12. Durable records and communication

- Issues, PRs, commits and repository docs are English; maintainer coordination in chat may be Polish.
- Record decisions, evidence, blockers, tests, status and next action in GitHub, not only in chat.
- Never invent reviewers, approvals, CI results, labels, milestones, tests or capabilities.
- If a tool/permission is unavailable, state the limitation and continue safe independent work.

### Quiet user-facing operation

- The normal user invocation is a single `PROJECT_REF=<project URL>` line. `SESSION_MODE=auto` is implicit; all project-specific setup, role selection, task discovery and verification are resolved from the profile and canonical records.
- Do not narrate routine tool calls, file reads, searches, CI polling or implementation steps in chat. Do not emit raw logs or console transcripts. Keep technical evidence and coordination history in GitHub.
- Send an interim message only when a genuine decision or material blocker requires user input. Do not ask for information already present in the project profile, Issues, PRs or ledger.
- Continue through the authorized execution and verification steps; do not stop at an audit, proposal, recommendation or “ready” status.
- End with no more than five short lines: outcome, relevant GitHub link, exact verification state and any truly necessary user action. Expand only when requested.

## 13. Required preflight and closeout

Before implementation:
- [ ] Read `AGENTS.md`, this workflow and roadmap #1 Gate.
- [ ] Inspect current `main`, open PRs, target issue/comments and linked work.
- [ ] Confirm issue validity, priority, readiness, Gate workstream/dependency and release impact.
- [ ] Confirm evidence, scope, non-goals, acceptance and verification plan.
- [ ] Inspect existing branches/PRs for the same work; reuse a matching active branch or justify a new one (§8).
- [ ] Build the issue → PR → branch/SHA → changed paths → owner/status map.
- [ ] Post or refresh the GitHub ownership claim before editing; confirm no conflicting claim or changed-file overlap.

Before merge/closeout:
- [ ] Exact current PR head SHA recorded.
- [ ] Applicable required checks succeeded on that SHA.
- [ ] Technical self-review performed and substantive findings resolved.
- [ ] Acceptance criteria demonstrated with evidence.
- [ ] Canonical issue updated with status, results, dependencies and next action.
- [ ] Any release/production action has explicit maintainer authorization.

Before ending every session:
- [ ] Inspect branches and PRs created or used in the session.
- [ ] Inspect local worktrees, working tree and uncommitted changes.
- [ ] Verify whether each own branch is merged, superseded or still needed.
- [ ] Delete the agent's own merged branch when it is not the base of another active PR.
- [ ] Leave unfinished work safely continuable; do not delete other sessions' branches or unverified unique work.
- [ ] Update the canonical issue/PR with current owner, branch/head SHA, changed paths, exact CI state and next action.

## 14. Session roles and group coordination

The role catalog is maintained in [AGENT_ROLES.md](AGENT_ROLES.md); the operator procedure and copy-ready prompts are in [AGENT_SESSION_START.md](AGENT_SESSION_START.md). Resolve routing, recovery and session state exclusively through the normative document selected by the [protocol registry](../.agent/protocol-registry.yml), §4. WebHarvest's Coordinator ledger is Issue #680; this section defines only local role boundaries and task-card fields.

**Coordinator responsibilities**
- Reconstruct the live queue from GitHub; do not rely on other chats' summaries.
- Review and integrate completed PRs concurrently with dispatch and execution of independent ready tasks; a merge-ready PR does not pause unrelated implementation.
- Produce task cards only for ready, bounded, independent work. Include issue, objective, acceptance, allowed/expected paths, dependencies, exclusions, branch expectation and verification.
- Maintain a group-level view of issue → PR → branch/SHA → changed paths → owner + Session ID → status.
- Do not silently take over a Worker branch or PR. Takeover requires the valid owner HANDOFF or the exact Maintainer authorization path in the normative document selected by the [protocol registry](../.agent/protocol-registry.yml), §5.2, followed by a fresh claim and complete read-back. Otherwise preserve the occupied resources and continue Coordinator queue/review work; do not switch this Coordinator session into Worker ownership without first handing off the Coordinator role and lease.
- The Coordinator does not spawn or message ChatGPT conversations. The maintainer starts each Worker chat and pastes the exact project-aware prompt and its Task Card/Dispatch. Start several independent Workers up to the profile limit; never claim that a prompt was sent or a chat activated.

### Coordinator control plane and Worker delivery ownership

The normative delivery model is §4.3 in the normative document selected by the [protocol registry](../.agent/protocol-registry.yml). The Coordinator executes control-plane work directly: queue reconstruction, task decomposition, authorization, dispatch, ledger/checkpoints, cross-task dependencies, independent PR review and merge/closeout decisions. It assigns every independent bounded deliverable to a separate Worker by default. Each Worker owns its task and PR end-to-end, including in-scope CI remediation, until merge-ready handoff. The Maintainer starts each chat and pastes its complete prompt; prompt delivery remains manual copy/paste.

**Worker responsibilities**
- Start from the assigned task card when supplied; revalidate it against live GitHub state.
- Own one bounded task/branch/PR. Do not broaden scope or self-assign a second task before closeout.
- Report material checkpoints and exact SHA/CI state in the canonical issue/PR, always including the stable Session ID and specialist role.
- On completion, leave a concise handoff/closeout record so the Coordinator can refresh the queue and issue another task card.

**Task card format**
```text
WEBHARVEST TASK CARD
Mode: <WRITE | READ_ONLY_AUDIT>
Task identity: <stable bounded task identifier>
Role: <Core Engineer | IDE Engineer | CI/Build Engineer | Quality/Test Engineer | Extensions Engineer | Documentation/Release Engineer>
Issue: #<number> — <title>
Dispatch ID: <server-issued ledger comment ID>
Worker Session ID: <derived from the exact Dispatch ID>
Coordinator Session ID: <currently valid Coordinator Session>
Objective: <one bounded outcome>
Acceptance: <observable criteria>
Expected paths: <exact write allowlist>
Dependencies: <issues/PRs or none>
Do not touch: <active PR paths/shared contracts>
Verification: <required tests/checks and CI gates>
Base SHA: <exact starting main SHA>
Branch: <reuse existing branch or proposed new branch; NONE for READ_ONLY_AUDIT>
PR: <existing PR URL or NONE; create exactly one PR for WRITE; NONE for READ_ONLY_AUDIT>
Timebox: <default one four-hour Worker lease, or a smaller explicit window>
First progress due: <within the configured Worker heartbeat interval>
```

**Claims, race resolution and expiry**

All claim eligibility, raw timestamp ordering, predecessor authorization, heartbeat renewal, invalid-claim reporting and ownership transfer are governed exclusively by the normative document selected by the [protocol registry](../.agent/protocol-registry.yml), §§2–5. WebHarvest uses Issue #680 for Coordinator ownership and the canonical task Issue/PR for Worker ownership; configured lease duration is four hours and heartbeat interval is 60 minutes. Do not define a second claim format or alternate validity rule in this adapter.

**Concurrency limits**
- Default operating mode: one Coordinator plus at most three actively claimed Workers, matching `.agent/project.yml`. Do not exceed the profile limit. Any future increase or decrease requires an explicit maintainer-approved profile change after evidence that changed-file, contract and CI boundaries are independent.
- Keep one active implementation task per Worker. Do not create a new PR just because another chat is available.
- Existing PR/branch ownership and merge authority follow the normative document selected by the [protocol registry](../.agent/protocol-registry.yml), §5; this workflow defines only the WebHarvest delivery gates and task priority.

## 15. Project-aware ChatGPT session adapter

The universal routing and recovery state machine is defined exclusively in the normative document selected by the [protocol registry](../.agent/protocol-registry.yml), §§1–7. WebHarvest's canonical project reference is `https://github.com/web-harvest/web-harvest`; the profile selects the Coordinator ledger (#680), four-hour ownership leases, 60-minute heartbeat interval, role catalog and maximum of two active Worker sessions.

Use [AGENT_SESSION_START.md](AGENT_SESSION_START.md) only for copy-ready WebHarvest invocation examples. It must not redefine routing, WAITING, claim eligibility or ownership transfer.

## 16. Codex and multi-agent execution environments

The same role catalog and task-card contract apply when work is run through Codex rather than separate ChatGPT browser chats.

- Prefer Codex app/CLI agent orchestration for sustained parallel coding when available: use one coordinator/root agent and a small number of specialist subagents, with isolated worktrees for independent changes.
- Every subagent must read root `AGENTS.md`, this workflow, the role catalog and its assigned issue. A subagent is still a Worker and must claim the canonical GitHub issue before editing.
- Isolated worktrees prevent accidental local working-tree overlap; they do not prevent two agents from choosing the same GitHub issue, editing the same remote branch, changing the same shared contract, or opening duplicate PRs.
- The root Coordinator assigns task cards, tracks agent status and integrates results. It must not combine conflicting diffs blindly.
- Use multi-agent execution only for independent bounded tasks. Keep sequential dependencies in one agent and assign shared Maven/CI/SPI files to a single owner.
- Review each agent's complete diff and exact-head CI before merge. Do not treat a subagent's self-review as an independent review.
- The OpenAI Multi-agent API is a separate developer integration, not a feature that an ordinary ChatGPT chat can enable by prompt alone.

Official references:
- [Codex with a ChatGPT plan](https://help.openai.com/en/articles/11369540-using-codex-with-your-chatgpt-plan)
- [ChatGPT Work and Codex](https://help.openai.com/en/articles/20001275-chatgpt-work-and-codex)
- [OpenAI Multi-agent orchestration](https://developers.openai.com/api/docs/guides/agents-api/multi-agent)

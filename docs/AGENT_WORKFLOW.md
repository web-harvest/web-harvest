# Agent Work Selection, Release Gate and PR Workflow

**Status:** WebHarvest project adapter to the project-neutral agent coordination protocol  
**Scope:** All agents and contributors in `web-harvest/web-harvest`  
**Source of truth:** GitHub repository, Issues, PRs, commits and CI  
**Governing product priority:** [Roadmap Issue #1 — Core-first architecture](https://github.com/web-harvest/web-harvest/issues/1); **independent delivery gate:** Release Stabilization Gate  
**Project reference:** `https://github.com/web-harvest/web-harvest`  
**Profile:** [`.agent/project.yml`](../.agent/project.yml)  
**Generic protocol:** [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md)  
**Mandatory entry point:** Root `AGENTS.md`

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
1. Require `PROJECT_REF=https://github.com/web-harvest/web-harvest`; load `.agent/project.yml` and `docs/AGENT_MULTI_PROJECT_PROTOCOL.md`. The profile resolves the project identity, tracker, ledger, policies and verification gates.
2. Read `AGENTS.md` and this WebHarvest workflow.
3. Read Issue #1 and its Release Stabilization Gate.
4. Inspect current `main` SHA, open PRs and relevant CI.
5. Read target issue and all material comments, linked PRs and dependencies.
6. Revalidate issue scope and evidence against current `main`.
7. Before creating a branch, inspect existing branches and open PRs; reuse an active matching branch when scope and ownership align (§8).


### 2.1 Session startup, resume and ownership handshake

Every agent session must reconstruct the current repository state before selecting or continuing work. A previous chat summary, local note, remembered branch name or assumption that another agent has finished is not evidence of current ownership.

**Startup/resume inventory**

1. Read `PROJECT_REF` and the selected project's profile; for this pilot resolve `.agent/project.yml`. Then read `AGENTS.md`, this workflow, `docs/AGENT_MULTI_PROJECT_PROTOCOL.md` and `.agents/skills/webharvest-agent/SKILL.md`. Cursor sessions also read `.cursor/commands/start-or-resume.md`.
2. Read roadmap Issue #1 and its Release Stabilization Gate.
3. Read the current `main` SHA; enumerate open issues, open PRs and active branches. Inspect PR head/base SHAs, draft/state, linked issues, changed paths, latest comments and relevant Actions runs.
4. Reconcile any previously used issue/PR/branch against the live state. Continue only if it is still open, not superseded, and the session's ownership is explicit.
5. Build an ownership map: `issue → PR → head branch/SHA → changed paths → owner + Session ID → status`. An open PR is active ownership even if no human assignee is set.

**Claim before editing**

- Post a GitHub comment on the canonical issue before implementation. Use this compact record:

  ```text
  Agent claim
  Session ID: <stable unique ID for this chat>
  Claimed at: <UTC ISO-8601 matching this comment's GitHub created_at>
  Lease until: <UTC ISO-8601; normally four hours after created_at>
  Role: <Coordinator or specialist Worker role>
  Scope: <one bounded outcome>
  Branch: <branch name, or “not created yet”>
  Expected paths: <paths/modules>
  Coordination: checked open PRs and branches; no conflicting owner found
  ```

- Keep the claim current with evidence-bearing progress, Session ID, role, branch/head SHA, PR link, verification and next action. Every lease-renewing progress/heartbeat comment must name the exact original claim comment ID, declare its own event time and new expiry, and be posted before the current lease expires; a late heartbeat cannot revive it.
- If another session already has an active PR or claim for the same issue/scope, do not create a second branch or PR. Continue only on the same branch when ownership has explicitly been transferred; otherwise select independent work.
- Different issues may proceed in parallel only when their changed files, shared contracts, build configuration and CI ownership do not overlap. Same-file overlap is a hard stop until the owners agree on exact non-overlapping hunks and record that agreement in GitHub.
- If all obvious tasks are active, an auto Worker may select the next independent, unblocked, ready issue using §7 only when every condition in the full Explicit dispatch gate in §2.2 below is satisfied. Otherwise remain unclaimed and await a direct assignment. Do not create a new issue simply to obtain work. Search for a canonical issue first; create one only for a proven missing deliverable.
- Do not use stale labels or branch names as proof of ownership. Inspect latest comments and live PR/branch state. If ownership cannot be established, preserve the work and choose another task.

**Resume rules**

- Re-check the exact branch SHA and working tree before continuing. Never assume a previous local edit was pushed or a previous CI result still applies.
- **Durable recovery boundary:** a replacement chat can resume only from committed/pushed GitHub state and canonical Issue/PR/ledger records. Uncommitted local files, unpushed commits and private chat reasoning are not available to a new chat. Before a planned context transition, persist material changes and record exact branch/head SHA, completed acceptance items, pending exact-head checks, blockers and next action. After unexpected loss, start from the last verified remote SHA; do not reconstruct uncommitted work from memory.
- If the branch is merged, closed, deleted, or superseded, stop editing it and reconcile the issue/PR before selecting further work.
- If the branch moved unexpectedly, another agent pushed, or files overlap, stop and coordinate; do not force-push or rewrite another session's commits.
- One issue/PR owner is responsible for batching related edits, exact-head verification and closeout. Other sessions must not add commits to that PR by default.
- A replacement Worker uses `SESSION_MODE=resume`, one canonical `TASK_REF` and `SESSION_REF=task-owner` (or the exact predecessor ID). Resolve one unique predecessor claim, linked branch and exact head from the task records; never infer ownership from PR authorship/assignee. A valid HANDOFF transfers ownership. Without HANDOFF, require explicit maintainer transfer authorization and record old/new Session IDs plus the exact branch/head on the canonical task record before editing. An expired Worker lease alone does not transfer an open PR or branch.

## 2.2 Delivery cadence, progress evidence and stalled work

The purpose of coordination is completed, verified work—not occupied Worker slots, claims, commits, Draft PRs or green checks in isolation.

**Product backlog versus coordination journal**
- Do not create Issues or PRs merely to start/resume chats, assign or monitor Workers, renew leases, record Coordinator checkpoints, report session status, or perform routine agent-process housekeeping. Record these events in the permanent [Coordinator ledger, Issue #680](https://github.com/web-harvest/web-harvest/issues/680) and keep the canonical process documentation synchronized in one consolidated change when necessary.
- The normal Issue/PR backlog is for WebHarvest deliverables: product behavior, architecture, defects, technical debt, test/quality work, security/release engineering, and documentation that serves product users or contributors. Every such Issue must state a concrete outcome and acceptance criteria; every PR must implement or verify that outcome.
- The Coordinator ledger is an operational control-plane record, not a product task. Keep it open, exclude it from product-roadmap/backlog counts and routine Worker task selection, and do not create duplicate management Issues. A process-policy change is maintainer-directed governance work; batch it rather than opening one Issue/PR per session or checkpoint.

**Bound each assignment**
- A task card must state one observable outcome, explicit acceptance criteria, expected paths, dependencies, verification gates, owner and a timebox.
- Default Worker execution window is one four-hour lease. Select work that can reach a merge/close decision within that window. If the true scope is larger, split it before claiming into independently verifiable milestones; do not let an umbrella issue become an indefinite assignment.
- A Worker must publish its first evidence-bearing progress update within 60 minutes of claiming. Renew the lease at the configured cadence only with a real progress update, not an empty heartbeat.
- Every progress update states: completed acceptance items; changed paths and exact head SHA; checks actually run and their result; remaining acceptance items; blocker (if any); one next action and expected completion/checkpoint time.
- A commit, PR creation, comment, or CI run alone is not meaningful progress unless it advances a named acceptance criterion.

**Completion states are exclusive**
- `DONE`: every acceptance criterion is evidenced; the PR is merged (or no PR was needed); merge commit is verified on `main`; applicable post-merge checks are classified; the canonical Issue is closed only if its full scope is complete.
- `BLOCKED`: progress cannot continue because of a specific external prerequisite, reproducible failure, unavailable permission/tool, or unresolved maintainer decision. State the exact evidence, owner of the unblock action, and smallest next action. Continue independent work; do not relabel ordinary unfinished work as blocked.
- `HANDOFF`: ownership is explicitly transferred. Name previous and next Session IDs, issue/PR, branch, exact head SHA, changed paths, completed criteria, remaining work, checks and risks. A checkpoint or expired lease is not a handoff.
- “Code complete”, “PR opened”, “CI green”, “ready for review” and “awaiting merge” are intermediate states, never `DONE`.

**Draft PR and closeout discipline**
- Do not open a Draft PR as a placeholder before there is a coherent, reviewable implementation or evidence artifact. Prefer local verification before the first push; open one PR for the bounded task, not a series of cosmetic PRs.
- Once a PR exists, keep its body synchronized with the actual head SHA, base SHA, changed paths, acceptance matrix, self-review and exact-head checks. Refresh stale evidence whenever the head or base changes.
- A Worker owning a merge-ready PR must complete self-review, satisfy exact-head gates, merge with an expected-head-SHA guard, verify the merge commit and update/close the canonical Issue. Do not wait for the Coordinator to perform the Worker’s own closeout.
- If the Worker cannot merge, record GitHub’s exact rejection and the smallest unblock action. The Coordinator may act only after explicit merge-ready handoff under the ownership rules.

**Stall detection and recovery**
- A claim is expected to receive evidence-bearing progress at least once per 60-minute heartbeat interval. One missed interval triggers a Coordinator status request on the canonical Issue/PR; two consecutive missed intervals mark the task `STALLED` in the ledger/checkpoint.
- A stalled task is not automatically abandoned. An open PR or unique unmerged branch remains occupied. Do not create a duplicate task/branch or silently take it over.
- The Coordinator records the last verified SHA, last meaningful progress timestamp, missing acceptance items, status request and next review time. If the owner does not respond, continue other independent work and request maintainer-directed transfer only when reassignment is genuinely necessary.
- A Worker that discovers it cannot finish within its timebox must narrow to a safe, independently verifiable outcome or post `BLOCKED` with evidence and a concrete recovery plan. Do not keep extending a lease with no measurable progress.

**Coordinator throughput rules**
- Before dispatching any new task, act on existing merge-ready/close-ready PRs, overdue Worker closeouts, stale PR metadata and blockers that the Coordinator can resolve.
- Do not dispatch a new Worker while an existing Worker is waiting for a Coordinator action, or while a merge-ready PR can be safely integrated. Never exceed the profile’s Worker limit.
- Every Coordinator checkpoint must state `Dispatch state: OPEN` or `PAUSED`, identify the Coordinator `Session ID` and exact Coordinator claim comment ID, and include a `Checked at` matching its own GitHub `created_at`. Default to `PAUSED`; set `OPEN` only after a fresh queue/ownership/CI review confirms that no merge-ready, close-ready or Coordinator-owned unblock action is waiting and the active Worker limit has capacity.
- A Worker without an explicit task card/reference may self-select only from the newest `COORDINATOR CHECKPOINT` in #680 when it explicitly says `Dispatch state: OPEN`, names the currently valid Coordinator Session ID and exact claim comment, and that Coordinator lease is still valid. `Checked at` must match the checkpoint comment's GitHub `created_at` within five minutes and be no older than the configured Coordinator heartbeat interval; `Main SHA` must equal live main. No later claim, handoff or withdrawal may supersede that Coordinator claim. If the newest checkpoint is missing, malformed, invalid, stale, unlinked to the current claim or `PAUSED`, fail closed; never fall back to an older `OPEN` checkpoint. Explicit maintainer TASK_CARD/TASK_REF is a direct assignment, but does not bypass active ownership, readiness or changed-path checks.
- Each coordination cycle must end with at least one of: a verified merge/Issue close; a blocker removed; a stalled task explicitly classified and followed up; or a checkpoint showing why no safe closeout action is currently possible. “Reviewed the queue” is not an outcome.
- Prefer reusing a Worker chat for its next task only after the previous task reaches a terminal state and its claim is released. Never give one Worker multiple active tasks.
- Track opened versus merged/closed PRs, open Draft count and age, issues closed, stalled assignments, and exact-head CI failures at each material checkpoint. If opened work exceeds completed work across two consecutive checkpoints, stop new dispatch and focus exclusively on closeout until the trend reverses.
- Do not optimize the metrics by weakening gates, closing incomplete Issues, deleting unique branches, or splitting work into cosmetic PRs.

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
- Batch all related changes into one logical commit; do not push one commit per file or use repeated pushes as a substitute for local verification.
- One PR owner controls commits, rebase, CI-fix iterations and merge readiness. Other sessions must not push to that branch without explicit ownership transfer.
- Never create a PR for work already represented by an open PR or canonical issue; update the existing thread instead.
- PR body states issue link, problem/evidence, scope/non-goals, implementation, compatibility/security risks, tests/commands actually run, skipped/pending/environment-limited checks and exact head SHA.
- Use `Closes #N` only when the PR fully satisfies the issue.
- Update the canonical issue with PR link, status, dependencies, evidence and next action.

## 9. Technical self-review, verification and merge

For ordinary bounded FF work, a separate independent reviewer is **not required by default**. The implementing agent performs a documented technical self-review. This is not independent review and must never be represented as such.

Self-review checklist, proportionate to risk:
- Read the complete diff and inspect affected call sites/contracts.
- Check error paths, resource lifecycle, concurrency and security implications where relevant.
- Check API/XML/plugin/runtime compatibility and packaging effects where relevant.
- Confirm tests exercise behavior rather than merely implementation details.
- Inspect generated artifacts/configuration changes and ensure no secrets or unrelated files.
- Record findings and their resolution in the PR or issue.

Escalate to the maintainer when the change entails unresolved product/architecture choices, high-risk security judgment, release publication, production deployment, destructive actions or missing authorization. Do not require a second reviewer merely because one is unavailable.

Before merge:
- Verify all applicable required checks on the exact current PR head SHA. A new commit invalidates earlier verification.
- Resolve substantive findings; no unresolved correctness/security blocker.
- Do not merge with failing, pending or missing required checks.
- Preserve coverage, tests, security scans and static-analysis gates. Never weaken them to get green CI.
- Branch protection is deferred; do not enable/change it without explicit authorization.

### 9.1 Autonomous merge and completion contract

For ordinary bounded Fire-and-Forget work, **merge is an execution step, not a recommendation to the maintainer**. The session that owns the PR must continue through merge and post-merge verification when all conditions below are met:

1. The PR is open, targets the intended default branch, and its exact current head SHA has been reviewed.
2. All applicable required checks are completed successfully on that exact SHA; no pending, missing, skipped-required or failed gate is treated as green.
3. The owner completed and recorded substantive technical self-review; no unresolved correctness, security, compatibility or scope blocker remains.
4. Any repository-enforced approval or merge-queue requirement is actually satisfied.
5. The configured GitHub operation is available and the session has authority under this workflow.

When all five conditions hold, merge the PR using the repository's permitted merge method and an expected-head-SHA guard. Do not stop at "ready", "recommended", "awaiting maintainer merge" or a similar status. A maintainer does not need to repeat authorization for routine merges already permitted by this policy.

**Ownership boundary:** a Worker merges the PR it owns. A Coordinator may merge a Worker PR only after the owner has recorded completion and an explicit handoff/merge-ready transfer in the canonical Issue or PR. Coordinator status alone does not transfer branch ownership. Never push to or rewrite another session's branch.

If merge is rejected, do not simulate success or merely recommend a human action. Capture GitHub's exact rejection, identify the specific unsatisfied rule/permission/check, record the smallest unblock action and continue other independent work. Do not bypass branch protection, approvals, required checks or merge queues.

**Post-merge definition of done:** re-fetch the PR and verify merged=true, capture the merge commit SHA, verify that commit is reachable from the default branch and that required post-merge checks are accurately classified. Update the canonical Issue with the merge commit, exact-head CI evidence, completed acceptance criteria and remaining work. Close the Issue only when every acceptance criterion is demonstrably complete; otherwise leave it open with a bounded next action. Update the Coordinator checkpoint when acting as Coordinator.

A session must not end while a safe, authorized next action remains in its assigned scope. Reports summarize completed outcomes; they are not substitutes for performing them.


## 10. Fire-and-forget CI cadence

1. Batch related changes and run available local/source checks before pushing; avoid avoidable push-triggered CI fan-out.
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

The role catalog is maintained in [AGENT_ROLES.md](AGENT_ROLES.md); the operator procedure and copy-ready prompts are in [AGENT_SESSION_START.md](AGENT_SESSION_START.md). Every session declares one active role after resolving the WebHarvest project profile. In `SESSION_MODE=auto`, the #680 lease elects one Coordinator per project; a valid active lease routes additional sessions to Worker mode. Explicit mode overrides follow the generic protocol and cannot bypass an unexpired lease.

**Coordinator responsibilities**
- Reconstruct the live queue from GitHub; do not rely on other chats' summaries.
- Prioritize verifying and closing existing PRs/issues before dispatching additional implementation.
- Produce task cards only for ready, bounded, independent work. Include issue, objective, acceptance, allowed/expected paths, dependencies, exclusions, branch expectation and verification.
- Maintain a group-level view of issue → PR → branch/SHA → changed paths → owner + Session ID → status.
- Do not silently take over a Worker branch or PR. If implementation is needed, claim a separate bounded issue as a Worker or record an explicit handoff.
- The Coordinator does not spawn or message ChatGPT conversations. The maintainer starts chats and pastes the same project-aware wake-up prompt plus a task card when desired.

**Worker responsibilities**
- Start from the assigned task card when supplied; revalidate it against live GitHub state.
- Own one bounded task/branch/PR. Do not broaden scope or self-assign a second task before closeout.
- Report material checkpoints and exact SHA/CI state in the canonical issue/PR, always including the stable Session ID and specialist role.
- On completion, leave a concise handoff/closeout record so the Coordinator can refresh the queue and issue another task card.

**Task card format**
```text
WEBHARVEST TASK CARD
Role: <Core Engineer | IDE Engineer | CI/Build Engineer | Quality/Test Engineer | Extensions Engineer | Documentation/Release Engineer>
Issue: #<number> — <title>
Objective: <one bounded outcome>
Acceptance: <observable criteria>
Expected paths: <paths>
Dependencies: <issues/PRs or none>
Do not touch: <active PR paths/shared contracts>
Verification: <required tests/checks>
Timebox: <default one four-hour Worker lease, or a smaller explicit window>
First progress due: <within the configured Worker heartbeat interval>
Branch: <reuse existing branch or proposed new branch>
```

**Claims, race resolution and expiry**
- A GitHub issue comment is an advisory claim, not an atomic lock. GitHub does not provide a compare-and-swap operation for comments; do not describe this process as a transactional lock.
- After posting a claim, re-read the complete issue comments and relevant open PRs before editing. Among eligible claims that overlap on the same task/scope, the earliest valid GitHub `created_at` wins; use the lower numeric comment ID only when both available timestamps are equal. A later claimant does not edit; it withdraws only its exact losing claim and names the winning claim. A successor may supersede an active predecessor only with separate explicit maintainer authorization naming that exact predecessor claim. If event times or ownership order cannot be established, stop.
- If timestamps are equal or order cannot be established, neither session edits until the Coordinator resolves the conflict.
- GitHub's server-side comment `created_at` is authoritative. A `CLAIM` must declare `Claimed at` matching its own `created_at` within five minutes. A `HEARTBEAT`/lease-renewing `PROGRESS` must declare `Heartbeat at`/`Progress at`, reference the exact claim comment it renews, and be posted before that claim's currently effective expiry; a late event cannot revive an expired claim. `CHECKPOINT` uses `Checked at` matching its own `created_at` and never renews a lease. `HANDOFF`/`CLAIM WITHDRAWN` name the exact claim comment closed and use `Ended at`/`Withdrawn at` matching their own `created_at`. Every declared `Lease until` equals event `created_at + configured lease duration` within five minutes. A persistent `Started at` is informational only, never claim/heartbeat time. Missing or malformed event time, claim reference or expiry cannot establish/renew a lease: fetch raw GitHub metadata, then stop ownership-changing writes if it remains unavailable. Session IDs are opaque and embedded timestamps are not lease evidence. Future-dated or materially inconsistent event/expiry fields invalidate that event for routing; they do not release an open PR or unique branch.

### Two-phase GitHub server timestamp stamping (mandatory)

Never calculate a ledger event timestamp from the browser's local clock, a model time estimate, a Session ID, or a guessed UTC offset. Never put a local wall-clock value behind a Z suffix.

Because the server-generated created_at is known only after posting, every lease-bearing event and every Coordinator checkpoint must use this two-phase procedure:

1. Post the event comment with the applicable event-time field set to the literal PENDING_SERVER_TIMESTAMP. For a CLAIM/HEARTBEAT/PROGRESS, also set Lease until: PENDING_SERVER_TIMESTAMP. A pending event is invalid and grants no ownership or dispatch permission.
2. Fetch that exact comment from GitHub and read its raw server created_at value. Use the UTC timestamp exactly as returned, including the Z suffix.
3. Edit the same comment (do not create a replacement event): set Claimed at, Heartbeat at, Progress at, Checked at, Ended at or Withdrawn at to that exact created_at. For a lease-bearing event, calculate Lease until as raw created_at plus the configured lease duration.
4. Fetch the exact comment again. Confirm its immutable server created_at, declared event time and calculated expiry agree within five minutes. Confirm no later claim, handoff or withdrawal supersedes the event.
5. Only after this read-back validation may the claim, heartbeat or checkpoint be used for ownership, Worker routing or group-level writes.

If the adapter omits created_at, retrieve the raw GitHub REST comment object by comment ID. If the timestamp cannot be read or the same comment cannot be updated and verified, fail closed: do not claim work, dispatch Workers or mutate shared coordination state. Never repair a bad timestamp by editing an older event into a new event; append a fresh event instead.

A pending or invalid CHECKPOINT is not an OPEN dispatch gate. A valid checkpoint never renews a Coordinator lease. A lease is always computed from the exact claim/heartbeat event's server created_at, not from the checkpoint time.

- Claims include `Lease until: <UTC timestamp>`, normally four hours after the GitHub comment creation time. A valid heartbeat can extend only the exact claim it references and only when posted before the existing expiry. An expired Worker lease frees a chat slot, not the associated open PR or unique branch. A task with no active PR, no branch advancement and no recent work evidence may be classified stale after live GitHub verification; reassign it with a fresh claim rather than assuming its old branch was transferred.
- An open PR is active ownership regardless of claim expiry. A branch with unique unmerged work is not abandoned merely because its claim expired.
- Ownership transfer requires a valid HANDOFF from the previous owner naming the exact claim and successor Session ID, or separate explicit maintainer direction naming the exact task/claim and branch/head, followed by a fresh claim from the new owner. Expiry alone is not a handoff and never authorizes reuse of an active PR or unique branch.

**Concurrency limits**
- Default operating mode: one Coordinator plus at most two actively claimed Workers. Do not exceed the profile limit; any increase requires an explicit maintainer-approved profile change after evidence that changed-file, contract and CI boundaries are independent.
- Keep one active implementation task per Worker. Do not create a new PR just because another chat is available.
- Existing PR owners continue to own their PRs; the Coordinator may audit readiness but must not push to their branches. Merge authority follows the existing exact-head checks and maintainer authorization rules.

## 15. Project-aware ChatGPT session control

ChatGPT conversations are independent user-facing sessions. A repository agent cannot create another chat, switch its role, deliver a message to it, or inspect its private working context. The maintainer starts chats manually. Every chat uses the same [project-neutral wake-up prompt](AGENT_MULTI_PROJECT_PROTOCOL.md) and supplies `PROJECT_REF`; optional `TASK_REF`, `TASK_CARD` or `SESSION_REF` identify task/recovery context.

For this WebHarvest pilot, the only required input is `PROJECT_REF=https://github.com/web-harvest/web-harvest`; SESSION_MODE defaults to `auto`. The profile `.agent/project.yml` routes an eligible session to Coordinator election when no live lease exists; once a Coordinator lease is active, new auto-routed sessions become Workers. A Worker without an explicit assignment may self-select only when the profile enables it, a slot is available, and the newest Coordinator checkpoint matches the currently valid Coordinator Session ID and exact claim comment, has a valid live lease, a `Checked at` within the configured heartbeat interval matching the comment's GitHub `created_at`, a `Main SHA` equal to live main, and explicitly says `Dispatch state: OPEN`; otherwise it remains unclaimed. A same-chat Coordinator resume retains its Session ID but must reacquire an expired lease before group-level writes. Explicit `coordinator`, `worker`, `resume` and `audit` overrides remain available. All modes use the same universal prompt; the Worker role catalog is project-specific.

The WebHarvest profile permits up to two concurrently active Worker sessions. This count uses unexpired Worker claims/heartbeats, not the number of open PRs: expired claims free a chat slot, while the associated open PR and branch remain occupied and cannot be reassigned. The maintainer still opens chats manually. The universal prompt does not create, message, pause or terminate other conversations. A session must not switch projects without handing off its current project's work and creating a new project-scoped Session ID.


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

## 2.3 Mandatory session registry and visible startup reports

Every agent session, including idle Workers and failed/aborted startups, must register in the project ledger #680. Follow the project-neutral protocol section “Mandatory session observability and status journal”. The ledger indexes session lifecycle only; Worker task claims, progress, evidence and closeouts remain on the canonical task Issue.

No session may silently stop after routing. It must publish STARTED, ROUTED, and then ACTIVE, IDLE, WAITING or BLOCKED; update status on material transitions; and publish HANDOFF or CLOSED before ending. An IDLE Worker is expected when Dispatch is PAUSED and must explicitly report the reason without claiming a task. An explicit Coordinator-recovery session blocked only by an unexpired predecessor lease must instead publish non-terminal WAITING_FOR_COORDINATOR_LEASE, remain open, and retry the ledger/lease check when the same chat is resumed; it must not route as Worker or publish CLOSED. Session heartbeats are observability only and never renew task or Coordinator leases. The Coordinator must include a latest-per-Session-ID inventory in each material checkpoint and reconcile claimed tasks against live Issues, PRs, branches and exact-head CI.

The session event prefixes are configured in .agent/project.yml. All events use GitHub server created_at; if the connector omits it, retrieve raw comment metadata. If event read-back fails, report registration as UNVERIFIED in chat and do not claim the session is visible to other agents.

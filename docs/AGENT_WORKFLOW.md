# Agent Work Selection, Release Gate and PR Workflow

**Status:** Maintainer operating policy  
**Scope:** All agents and contributors in `web-harvest/web-harvest`  
**Source of truth:** GitHub repository, Issues, PRs, commits and CI  
**Governing product priority:** [Roadmap Issue #1 — Core-first architecture](https://github.com/web-harvest/web-harvest/issues/1); **independent delivery gate:** Release Stabilization Gate  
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
1. Read `AGENTS.md` and this workflow.
2. Read Issue #1 and its Release Stabilization Gate.
3. Inspect current `main` SHA, open PRs and relevant CI.
4. Read target issue and all material comments, linked PRs and dependencies.
5. Revalidate issue scope and evidence against current `main`.
6. Before creating a branch, inspect existing branches and open PRs; reuse an active matching branch when scope and ownership align (§8).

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

Do not select solely by age, convenience, title prefix, issue count pressure, adapter availability or the presence of a P0 label. Do not let a large umbrella issue monopolize all engineering capacity when independent Core milestones can be completed.

## 8. Branch and PR workflow

- Use a short-lived branch from current `main`; one bounded issue per PR by default.
- One bounded task = one branch = one PR, unless a documented architectural dependency requires a PR stack.
- Implementation, test, CI-fix and rebase iterations stay on the same branch.
- Names such as `verify2`, `verify3`, `rebased-final`, `main2` and similar are not justification for new branches.
- A new branch requires a genuinely new work scope or a deliberate split of independent changes.
- Before reusing an existing branch, verify its scope, current SHA, work ownership and related PRs.
- An agent must not overwrite or delete branches belonging to another active session.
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

## 10. Fire-and-forget CI cadence

1. After a commit/PR, record exact SHA and run links when available.
2. Continue independent work rather than polling/waiting on unrelated Actions.
3. Revisit runs at merge, Gate-completion and closeout decision points.
4. Classify queued/in-progress/success/failure/cancelled/skipped accurately.
5. Never merge or declare a gate satisfied without successful evidence.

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

## 13. Required preflight and closeout

Before implementation:
- [ ] Read `AGENTS.md`, this workflow and roadmap #1 Gate.
- [ ] Inspect current `main`, open PRs, target issue/comments and linked work.
- [ ] Confirm issue validity, priority, readiness, Gate workstream/dependency and release impact.
- [ ] Confirm evidence, scope, non-goals, acceptance and verification plan.
- [ ] Inspect existing branches/PRs for the same work; reuse a matching active branch or justify a new one (§8).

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

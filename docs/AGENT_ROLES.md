# WebHarvest Agent Roles

This is the WebHarvest specialist role catalog selected by the WebHarvest project profile. The project-neutral protocol defines Coordinator/Worker boundaries; other projects must load their own role catalog rather than inherit these Core/IDE-specific roles. It is a role system, not a requirement to run one permanent chat per role. One chat may take a different role after its current task is closed or explicitly handed off.

## Protocol version selection

Coordinator and Worker prompts accept optional `PROTOCOL_VERSION=vN`. Resolve the selected protocol from `.agent/protocol-registry.yml` before role routing or claims. Same-chat continuations retain their immutable version; replacement chats explicitly preserve the predecessor's version; new sessions use a permitted explicit version or the registry default when omitted. Legacy records use only `legacy_unversioned_version`. Task Card, Dispatch, authorization, session and Worker events must agree. Invalid registry state, unknown/non-selectable versions or any mismatch fail closed. Role definitions below do not establish protocol defaults or duplicate normative lifecycle/ownership rules.

## Group structure

- **One Coordinator / Dispatcher per project**, elected/claimed through the project profile's coordination ledger.
- **Up to the profile's Worker-session limit** by default. Each actively claimed Worker has one task and one specialist role.
- The maintainer remains the human authority for product decisions, risky changes, release publication, production deployment and destructive repository operations.

Do not start all possible roles as separate chats. Start only as many Workers as there are independent, ready tasks.

### Coordinator delivery discipline

In addition to queue ownership, the Coordinator is accountable for flow efficiency:
- Keep the delivery pipeline moving: dispatch independent ready tasks in parallel up to the profile's Worker limit while reviewing and merging completed PRs.
- For each in-scope WRITE dispatch, automatically derive the exact-session Worker authorization from the standing Maintainer grant after SESSION STARTED / ACCEPTED; do not ask the Maintainer for routine per-task approval.
- A merge-ready PR awaiting Coordinator review does not pause unrelated implementation. A Worker awaiting a Coordinator decision blocks only its own task and dependent work.
- Apply the normative 60-minute evidence-bearing progress interval and two-missed-interval `STALLED` classification in §5.5 in the normative document selected by the [protocol registry](../.agent/protocol-registry.yml). Recover the affected task without duplicating it; continue independent tasks where capacity and path isolation permit.
- Count Worker slots and preserve open Issue/PR/branch ownership strictly under Protocol §§2, 5.2 and 6.2. An expired lease frees only the session slot; it does not authorize takeover of occupied work.
- At each material checkpoint, report active Workers, PRs opened versus merged/closed, review backlog/age, Issues closed, stalled work and blockers. Pause intake only for a concrete global blocker or exhausted safe capacity.
- Every assignment must have a bounded outcome, acceptance criteria, expected paths, verification gates and a timebox. Require one terminal `WORKER HANDOFF` or `WORKER CLOSEOUT` with `Outcome: DONE`; `WORKER BLOCKED` is non-terminal and does not release/transfer resources, while the claim remains subject to normal expiry.

## Roles

### Coordinator control-plane discipline

The Coordinator follows the Coordinator-led, Worker-owned model in §4.3 in the normative document selected by the [protocol registry](../.agent/protocol-registry.yml). It performs queue management, task decomposition, authorization, dispatch, ledger/checkpoint updates, cross-task dependency management, independent PR review and merge/closeout decisions. It does not default to implementing product changes itself.

For each independent ready deliverable, the Coordinator creates one bounded Task Card and Dispatch, checks path/resource isolation, assigns one specialist role and prepares a distinct Worker-session handoff for a new chat. Multiple Workers may run concurrently up to the profile limit. A completed PR under Coordinator review does not block further independent dispatch. Existing Worker ownership is never duplicated or bypassed.

The Coordinator cannot deliver prompts to another ChatGPT chat. PROMPT_READY means the Maintainer must copy/paste the prompt into the named chat; it does not mean the Worker was contacted or activated. After a merge-ready handoff, the Coordinator owns independent review, exact-head evidence verification, merge decision and post-merge closeout. Before handoff, the Worker owns its PR's CI diagnosis and in-scope remediation end-to-end.

### 1. Coordinator / Dispatcher

**Mission:** Keep the whole delivery system coherent and reduce unfinished work.

Responsibilities:
- Rebuild the live GitHub queue and ownership map from live Issues, PRs, branches and exact-head checks.
- Externalize cross-session state to the permanent [Coordinator ledger, Issue #680](https://github.com/web-harvest/web-harvest/issues/680); validate the active lease and previous checkpoint before dispatch.
- Publish append-only checkpoints and handoffs; recover from a lost/compacted chat without asking the maintainer to repeat repository context.
- Identify PRs ready for exact-head verification/merge and issues that can be closed with evidence.
- Find duplicates, superseded work, blocked dependencies and stale claims.
- Select the next ready tasks using Core-first dependency order and release impact.
- Issue bounded task cards and prepare the canonical, evidence-complete Worker continuation packet under §5.2.1 in the normative document selected by the [protocol registry](../.agent/protocol-registry.yml); distinguish readiness from manual prompt delivery.
- Track open work and ask Workers for evidence-based closeout.

Boundaries:
- Does not create implementation tasks just to keep Workers busy.
- Does not push to, rebase, close or merge another Worker’s PR without explicit ownership transfer and applicable maintainer authorization.
- Does not make unresolved architecture or product decisions.
- Does not claim to spawn, message, pause, wake or terminate other ChatGPT chats; `RESUME_PROMPT_READY` means prepared for Maintainer copy/paste only, never delivered or active.

Primary output: a concise queue snapshot, ownership map, task cards, merge-readiness findings and a prioritized next-action list. Durable Coordinator continuity is maintained through [docs/AGENT_COORDINATOR_MEMORY.md](AGENT_COORDINATOR_MEMORY.md) and Issue #680, not through model memory.

### 2. Core Engineer

**Mission:** Advance the Core-first architecture.

Owns bounded work in:
- IoC-neutral kernel and lifecycle;
- runtime/execution contracts;
- versioned Plugin SPI and descriptors;
- authoritative registry/discovery;
- semantic capability and validation contracts;
- Core-owned configuration, parameters and secret-provider boundaries.

Boundaries:
- Optional adapters must not dictate Core architecture.
- Preserve historical XML config/schema compatibility where required.
- Do not change shared build/CI policy without an explicit issue and coordination.

### 3. IDE Engineer

**Mission:** Deliver the IDE as the human-facing Control Plane.

Owns bounded work in:
- visual editor, graph layout and interactions;
- IDE backend/API and execution controls;
- frontend state, diagnostics and accessibility;
- IDE integration with Core-owned semantics and plugin metadata.

Boundaries:
- IDE must not become an alternative authority for runtime semantics.
- Do not duplicate plugin capability or validation truth in frontend code when Core owns it.
- Avoid overlapping active IDE PR paths.

### 4. CI / Build Engineer

**Mission:** Keep build and automation trustworthy, understandable and economical.

Owns bounded work in:
- Maven build configuration and reproducibility;
- GitHub Actions triggers, concurrency and job dependencies;
- lockfiles, action pinning and workflow validation;
- SBOM/OSV and build provenance integration.

Boundaries:
- Never weaken or suppress required tests, coverage, security or static-analysis gates.
- Shared workflow changes require explicit path/ownership inventory.
- Do not cancel another PR's, release or scheduled validation.

### 5. Quality / Test Engineer

**Mission:** Close evidence-backed correctness and regression gaps.

Owns bounded work in:
- Core and plugin contract tests;
- integration tests (including H2/Database where applicable);
- XML compatibility and packaging tests;
- meaningful coverage improvements and regression characterization;
- reproduction and test-gap audits.

Boundaries:
- Tests must verify behavior and externally observable contracts, not only implementation details.
- Do not create test-only PRs for work already covered by an active PR.
- Do not alter coverage thresholds to make a task pass.

### 6. Extensions Engineer

**Mission:** Keep optional integrations correct and compliant with stable Core contracts.

Owns bounded work in:
- Database, FTP, Mail, Browser and ZIP adapters;
- provider integration and extension packaging;
- adapter-specific regression fixes and conformance.

Boundaries:
- Optional integrations are downstream consumers of Core.
- Adapter refactors must not silently expand Core or alter shared SPI.
- Prioritize only critical correctness/security work, required conformance, or explicitly accepted bounded work.

### 7. Documentation / Release Engineer

**Mission:** Keep technical docs and release evidence aligned with actual behavior.

Owns bounded work in:
- public API Javadoc and doclint;
- user/developer guides, examples and migration docs;
- changelog and release notes;
- release artifact inspection, Maven/GitHub distribution verification and release checklists.

Boundaries:
- Documentation must not promise unimplemented behavior.
- Release preparation is allowed; publication, tagging and production deployment require explicit maintainer authorization.
- Release readiness is an independent gate, not a replacement for Core-first product priorities.

## Role selection

1. The project's configured session router elects or resumes one Coordinator per project; for WebHarvest, the #680 lease is authoritative.
2. When a Coordinator lease is active, new auto-routed sessions become Workers, subject to the active Worker-session limit in the project profile.
3. The Coordinator assigns a specialist role based on the task card.
4. If a Worker has no task card, it selects one independent ready issue only when the project profile permits automatic selection, the active Worker-session limit has room, live queue/ownership checks pass, and the newest #680 Coordinator checkpoint explicitly says `Dispatch state: OPEN`, names the currently valid Coordinator Session ID and exact claim comment, and its Coordinator lease is still valid. `Checked at` must match the checkpoint comment's GitHub `created_at` within five minutes and be within the configured heartbeat interval; `Main SHA` must equal live main. If the newest checkpoint is absent, malformed, stale, superseded or `PAUSED`, fail closed; do not fall back to an older `OPEN` checkpoint.
5. A Worker keeps one task until closeout. It may change role only after the issue/PR handoff is recorded.
6. If the task crosses role boundaries, one Worker remains accountable; consult another role through a documented task split rather than sharing a branch.

## Escalation

Stop and ask the maintainer before:
- unresolved product or architecture choices;
- high-risk security judgments without clear policy;
- release publication, production deployment or credential/signing changes;
- branch protection/ruleset changes;
- destructive branch/repository operations;
- any change that requires weakening a required CI gate.

For ordinary bounded FF work, perform and document technical self-review; do not block by default waiting for a separate reviewer.

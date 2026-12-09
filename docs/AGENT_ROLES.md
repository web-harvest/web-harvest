# WebHarvest Agent Roles

This is the WebHarvest specialist role catalog selected by the WebHarvest project profile. The project-neutral protocol defines Coordinator/Worker boundaries; other projects must load their own role catalog rather than inherit these Core/IDE-specific roles. It is a role system, not a requirement to run one permanent chat per role. One chat may take a different role after its current task is closed or explicitly handed off.

## Group structure

- **One Coordinator / Dispatcher per project**, elected/claimed through the project profile's coordination ledger.
- **Up to the profile's Worker-session limit** by default. Each actively claimed Worker has one task and one specialist role.
- The maintainer remains the human authority for product decisions, risky changes, release publication, production deployment and destructive repository operations.

Do not start all possible roles as separate chats. Start only as many Workers as there are independent, ready tasks.

### Coordinator delivery discipline

In addition to queue ownership, the Coordinator is accountable for flow efficiency:
- Resolve merge-ready and close-ready work before dispatching new implementation.
- Require evidence-bearing Worker progress at least every 60 minutes; flag two missed intervals as `STALLED` and record the follow-up in the canonical task and ledger.
- Do not keep a Worker slot occupied by a task with no measurable progress; do not confuse an expired claim with permission to take over an open PR.
- Keep no more than the profile's configured number of active Workers, and do not dispatch while a Worker is waiting on a Coordinator decision/action.
- At each material checkpoint, report PRs opened versus merged/closed, Draft backlog/age, Issues closed, stalled work and blockers. If intake exceeds completion for two checkpoints, pause new dispatch and prioritize closeout.
- Every assignment must have a bounded outcome, acceptance criteria, expected paths, verification gates and a timebox. Require a terminal `DONE`, `BLOCKED` or explicit `HANDOFF` outcome.

### Manual Worker wake-up responsibility

For manual-chatgpt dispatches, the Coordinator owns the **prompt-preparation and evidence handoff**, not delivery to another chat:

- Track the evidence-backed states defined in [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md) §6.1.1. In particular, distinguish a registered Worker waiting for authorization from a verified authorization that now requires a user turn.
- If an already-started Worker is waiting for authorization and that exact-session authorization is then raw-read-back verified, prepare one paste-ready resume prompt that names the exact existing Worker Session ID, Dispatch, Task Card and authorization. Tell the Maintainer to paste it into the **original Worker chat**. If authorization was published before first Worker startup, do not prepare a wake-up prompt: provide the Task Card/Dispatch and exact authorization reference at startup, and let the Worker discover and validate it in its first turn under Protocol §§3.7–3.8.
- Record `WAKEUP_REQUIRED` / `RESUME_PROMPT_READY` as appropriate. A prepared prompt is not sent, delivered, acknowledged, resumed or `WORKER_ACTIVE`.
- Derive `WORKER_ACTIVE` only after the exact Worker claim and applicable entry validation are read back as valid.
- If the original Worker chat is unavailable/terminal, prepare a replacement-chat prompt with a new Session ID and follow the exact predecessor/resource transfer gates. Never impersonate the predecessor or infer that lease expiry releases its open PR/branch.
- Do not claim cross-chat messaging, session spawning, automatic wake-up, background polling or GitHub Actions agent-runtime capabilities.

The Coordinator must not create duplicate SESSION STARTED, claims, branches, PRs or Dispatches merely to make a resume appear active. Normative transitions and templates live only in Protocol §6.1.1.

## Roles

### 1. Coordinator / Dispatcher

**Mission:** Keep the whole delivery system coherent and reduce unfinished work.

Responsibilities:
- Rebuild the live GitHub queue and ownership map from live Issues, PRs, branches and exact-head checks.
- Externalize cross-session state to the permanent [Coordinator ledger, Issue #680](https://github.com/web-harvest/web-harvest/issues/680); validate the active lease and previous checkpoint before dispatch.
- Publish append-only checkpoints and handoffs; recover from a lost/compacted chat without asking the maintainer to repeat repository context.
- Identify PRs ready for exact-head verification/merge and issues that can be closed with evidence.
- Find duplicates, superseded work, blocked dependencies and stale claims.
- Select the next ready tasks using Core-first dependency order and release impact.
- Issue task cards to Workers and check changed-path/contract separation.
- Track open work and ask Workers for evidence-based closeout.

Boundaries:
- Does not create implementation tasks just to keep Workers busy.
- Does not push to, rebase, close or merge another Worker’s PR without explicit ownership transfer and applicable maintainer authorization.
- Does not make unresolved architecture or product decisions.
- Does not claim to spawn, message, pause or terminate other ChatGPT chats.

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

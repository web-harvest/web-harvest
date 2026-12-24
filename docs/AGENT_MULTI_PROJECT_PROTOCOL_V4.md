# WebHarvest Agent Coordination Protocol v4

**Status:** DRAFT — not selectable  
**Protocol registry:** [`.agent/protocol-registry.yml`](../.agent/protocol-registry.yml)  
**Inherited baseline:** [Protocol v3](AGENT_MULTI_PROJECT_PROTOCOL.md)  
**Activation rule:** V4 has no operational authority until its registry lifecycle is explicitly advanced and the Maintainer approves activation after a bounded pilot.

This document defines Protocol v4 as a separately versioned protocol. It inherits the complete V3 coordination, ownership, fencing, recovery, validation, safety and closeout contract by normative reference, with the V4 additions and overrides in this document. The V3 normative file remains immutable. If an inherited V3 clause conflicts with an explicit V4 rule below, the V4 rule governs V4 sessions only. Do not copy or independently redefine inherited state machines in project adapters.

## 1. Scope and compatibility

V4 is a project-neutral agent coordination protocol for GitHub-controlled, Free-first work. It retains the V3 guarantees and limitations, including:

- session identity and lifecycle are separate from task/branch/PR ownership;
- raw GitHub timestamps, append-only evidence and two-phase timestamp stamping govern claims and ownership events;
- Coordinator generation plus exact claim ID form the logical fencing token;
- HANDOFF precedence, expiry, forced takeover, stale-event rejection and generation-0 legacy transition remain in force;
- Coordinator ownership never implies Worker task, PR, branch, path or merge ownership;
- GitHub comments are advisory and do not provide atomic mutual exclusion; manual operation must not claim hard single-writer fencing;
- write-capable assignments require exact-session authorization, a fresh eligible Worker claim and one consolidated pre-edit validation;
- exact-head CI, self-review, terminal handoff and Maintainer merge/release boundaries remain mandatory.

The full inherited clauses are the current merged [Protocol v3 normative contract](AGENT_MULTI_PROJECT_PROTOCOL.md). V4 sessions MUST apply that contract together with the additions below. Historical V3 records are immutable and remain governed by their recorded V3 authority.

## 2. Authoritative protocol registry

### 2.1 Single source of truth

The project profile MUST identify exactly one registry path, normally `.agent/protocol-registry.yml`. The registry is the sole authority for:

- the default protocol for genuinely new sessions;
- the fallback version for pre-registry records that contain no version;
- each registered version's normative document, lifecycle, selectability, compatibility and optional pilot scope.

Project profiles, skills, prompts, startup instructions and provider adapters MUST NOT define a competing default or independent protocol-version truth. They may point to the registry but MUST NOT override it.

The initial WebHarvest registry is:

- `default_version: v3`;
- `legacy_unversioned_version: v3`;
- V3: `ACTIVE`, selectable, normative path `docs/AGENT_MULTI_PROJECT_PROTOCOL.md`;
- V4: `DRAFT`, not selectable, normative path `docs/AGENT_MULTI_PROJECT_PROTOCOL_V4.md`.

V4's DRAFT state is intentional. The existence of this document, an explicit prompt value, or a Worker assignment does not activate V4.

### 2.2 Registry validation and fail-closed behavior

Before any ownership-changing operation, the resolver MUST validate the complete registry. At minimum:

1. The registry exists, parses under the supported schema and has one supported `schema_version`.
2. YAML duplicate keys, duplicate version identifiers, duplicate defaults, malformed fields and contradictory values are rejected.
3. `default_version` and `legacy_unversioned_version` each identify exactly one registered version.
4. The default identifies a version whose lifecycle is `ACTIVE` and whose `selectable` value is true.
5. Every version has one normative path, a recognized lifecycle status, an explicit selectability value and a compatibility declaration.
6. `DRAFT` and `RETIRED` MUST have `selectable: false`.
7. `PILOT` may be selectable only when a non-empty, explicit, bounded `pilot_scope` is present and the requested task/session is inside that scope.
8. `ACTIVE` may be selectable and is the only lifecycle state eligible to become the default.
9. `DEPRECATED` is not selectable for new sessions or assignments; it remains readable only for already pinned sessions/tasks and explicitly permitted continuation.
10. Unknown versions, unknown lifecycle states, missing normative documents, invalid lifecycle/selectability combinations, invalid pilot scope, absent registry or any ambiguity MUST fail closed.

A fail-closed result prohibits claims, dispatch, authorization, branch/file writes, PR changes and other ownership-changing operations. Read-only diagnosis may report the precise registry defect. Never guess a default, silently fall back to V3, or infer a version from a filename or prompt style.

### 2.3 Lifecycle transitions

The lifecycle is:

`DRAFT → PILOT → ACTIVE → DEPRECATED → RETIRED`

A version may enter `PILOT` only with an explicitly bounded pilot scope, named eligible sessions/tasks, acceptance criteria and an expiry/review condition. DRAFT and RETIRED are never selectable. A DEPRECATED version is retained for pinned work, not new assignments. The registry default may point only to one ACTIVE/selectable version.

Changing `default_version` affects genuinely new sessions and assignments only. It MUST NOT rewrite historical events, re-pin an active session, alter an existing Dispatch, or silently change a replacement chat's protocol.

## 3. Prompt and session version resolver

### 3.1 Input contract

Canonical Coordinator and Worker prompts MUST accept the optional input:

`PROTOCOL_VERSION=vN`

The input is optional for a genuinely new session. If present, it must be a single well-formed version identifier registered in the authoritative registry. Repeated, malformed, contradictory or unknown values fail closed.

### 3.2 Resolution order

Resolve the version before role routing, claim, authorization, dispatch or any ownership-changing operation, using this order:

1. **Same-chat continuation:** inherit the immutable version already pinned to the exact Session ID. An explicit different version is a hard mismatch. Never re-resolve an existing session against the current default.
2. **New-chat replacement/continuation:** the replacement prompt MUST explicitly carry the predecessor's recorded version. It does not inherit a newly changed default. The predecessor's version and transfer authority must match the replacement Task Card/Dispatch.
3. **Genuinely new session with explicit input:** accept the explicit `PROTOCOL_VERSION=vN` only if that version is registered, selectable for the requested task and permitted by lifecycle/pilot scope.
4. **Genuinely new session without explicit input:** resolve to the validated registry `default_version`.
5. **Pre-registry historical record without a version field:** resolve only through `legacy_unversioned_version`. Never use the current default to reinterpret a historical record.

No lower-priority source may override a higher-priority source. In particular, a prompt cannot override a pinned continuation, and a Task Card cannot make a DRAFT/non-selectable version selectable.

### 3.3 Cross-record consistency

The resolved version MUST match the protocol version recorded in all applicable authority and task records:

- SESSION STARTED / ACCEPTED;
- Coordinator CLAIM, HEARTBEAT, CHECKPOINT, HANDOFF and recovery records;
- Task Card and Dispatch;
- direct or Coordinator-derived task authorization;
- Worker CLAIM, HEARTBEAT, PROGRESS, BLOCKED, HANDOFF and CLOSEOUT;
- review and terminal disposition records.

For a dispatched Worker, the SESSION STARTED receipt, Task Card, Dispatch, exact-session authorization and Worker claim MUST all identify the same version. A missing required pin, mismatch, invalid lifecycle state or ambiguous record is a hard blocker. Never silently upgrade or downgrade a session/task.

### 3.4 Startup result

Every startup/resume MUST make the resolution observable before ownership-changing work. Emit a compact result containing:

- requested `PROTOCOL_VERSION` or `OMITTED`;
- resolved version;
- resolution source: `PINNED_CONTINUATION`, `EXPLICIT_PROMPT`, `REGISTRY_DEFAULT` or `LEGACY_UNVERSIONED_FALLBACK`;
- registry path and validation result;
- lifecycle and selectability for this task;
- matching Task Card/Dispatch/authorization version, or the exact mismatch.

A successful result does not itself grant task ownership or write authority. The inherited V3 ownership and authorization gates still apply.

## 4. Free-first execution and provider-neutral receipts

### 4.1 Active V4 transport

The only active V4 AI execution transport is an ordinary ChatGPT Free conversation with manual Maintainer copy/paste of prompts and handoffs. Do not require or invoke:

- OpenAI API keys, paid API usage, paid Codex Cloud, paid Copilot or paid overage;
- external model APIs or paid agent services;
- Cursor Cloud Agents or any other future remote provider. Local Cursor sessions continue under the ACTIVE Protocol v3 default; this DRAFT v4 transport rule does not activate v4.

Manual chat creation is an explicit human boundary. No agent may claim that GitHub Actions creates, wakes, messages, resumes or background-polls ChatGPT sessions.

### 4.2 GitHub control plane

GitHub Issues, PRs, comments, commits and Actions remain the durable source of truth. GitHub Actions may perform deterministic validation, CI, labels, metadata updates and status reporting with least privilege. Actions are not an AI runtime and MUST NOT grant task ownership, authorize a Worker, dispatch AI, merge a PR or close an Issue.

### 4.3 Provider-neutral dispatch/receipt boundary

V4 defines a provider-neutral contract only; the active implementation remains manual ChatGPT. A future provider adapter may exchange a dispatch request and receipt with these logical fields:

**Dispatch request**
- project/repository identity;
- exact task, Task Card and Dispatch IDs;
- exact Session ID and role;
- immutable `PROTOCOL_VERSION`;
- Coordinator generation and fencing token;
- exact authorization reference;
- allowed paths, base SHA, branch/PR boundary and exclusions;
- acceptance criteria and verification requirements.

**Receipt**
- exact Dispatch ID and Session ID;
- accepted/rejected result and reason;
- echoed immutable protocol version;
- provider identifier and execution mode;
- start/terminal event references;
- final branch, PR and exact HEAD when applicable;
- exact-head CI evidence and handoff status.

A receipt is evidence of transport/processing only. It is not a task claim, Maintainer authorization, ownership transfer, CI result or merge permission. Any future provider must satisfy the same V3/V4 identity, version pinning, claim, allowlist, CI, review and Maintainer boundaries before activation. Provider credentials, account connections, secrets and billing are outside V4 and require separate authorization.

## 5. Project adapters and prompt templates

Project adapters MUST:

1. expose the registry path from the project profile;
2. accept optional `PROTOCOL_VERSION=vN` in Coordinator and Worker startup prompts;
3. run the resolver before selecting the normative protocol or attempting a claim;
4. display the resolved version and resolution source in startup output;
5. include the resolved version in every new event/Task Card/Dispatch/authorization;
6. keep protocol semantics in the selected normative document rather than duplicating claim, lifecycle, fencing or takeover rules in adapters.

A project may retain compatibility pointers for older tools, but those pointers MUST resolve through the registry and MUST NOT establish a second default or activate a non-selectable version.

## 6. Activation and migration

V4 activation requires all of the following:

1. Registry and resolver behavior is reviewed against the acceptance criteria.
2. A bounded V4 pilot scope is explicitly recorded and V4 is changed from DRAFT to PILOT with `selectable: true` only for that scope.
3. The pilot uses non-overlapping tasks and verifies startup resolution, immutable continuation pinning, legacy fallback, cross-record mismatch rejection, exact claims, fencing, CI and closeout.
4. The pilot is independently reviewed and all blockers are resolved.
5. The Maintainer explicitly authorizes V4 activation.
6. The registry changes V4 to ACTIVE/selectable and changes the default only in that authorized activation event.

Until then, V3 remains ACTIVE/default and V4 remains DRAFT/non-selectable. A Worker implementing this V4 foundation task is itself pinned to V3.

Historical V3 records remain unchanged. Pre-registry records use the registry's `legacy_unversioned_version`; they are never reinterpreted using a later default. Replacement sessions explicitly carry forward the predecessor's immutable version.

## 7. Conformance checklist

A V4 implementation is conformant only when:

- one validated registry is the sole version source;
- V3 remains ACTIVE/default until explicit activation;
- V4 is DRAFT/non-selectable initially;
- omitted version on a new session resolves to the registry default;
- explicit version is lifecycle/scope checked;
- same-chat continuation is immutable;
- replacement sessions explicitly preserve predecessor version;
- legacy records use only the legacy fallback;
- Task Card, Dispatch, authorization, session and Worker events agree;
- startup exposes version and resolution source;
- invalid registry/version/mismatch fails closed;
- V3 normative content remains untouched;
- Free-first manual ChatGPT is the only active AI transport;
- provider-neutral receipts do not confer authority;
- inherited V3 fencing, ownership, CI, review and Maintainer boundaries remain intact.

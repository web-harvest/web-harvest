# Multi-Project Agent Coordination Protocol

**Protocol version:** 3  
**Purpose:** The single normative source for project-neutral agent session lifecycle, ownership, routing, recovery, dispatch, handoff and closeout.  
**Project adapter:** The selected project's profile and local operating documents supply only repository/provider-specific values and procedures.

This document is the sole normative state machine and authority contract. Project-specific documents MUST link here rather than restate or redefine lifecycle, claim eligibility, lease validity, recovery, validation or ownership-transfer rules. If a local adapter conflicts with this document, this document wins; the adapter must be corrected.

## v2 → v3 migration

Protocol v3 defines two bounded Worker paths. A write-capable task uses SESSION STARTED, independently authenticated MAINTAINER AUTHORIZATION, a fresh TASK CLAIM, and terminal WORKER HANDOFF/WORKER CLOSEOUT. A strictly read-only audit uses SESSION STARTED, a valid Coordinator-issued READ-ONLY DISPATCH, a fresh TASK CLAIM, and terminal WORKER HANDOFF/WORKER CLOSEOUT; it does not require a separate Maintainer authorization. Both paths use one consolidated entry validator and one closeout validator. No separate Worker ACK, ROUTED, ACTIVE or routine STATUS event is required.

This is a forward-only migration. Existing v2 events, separate ACKs, claims, authorizations, timestamps, leases and handoffs remain historical evidence and are not rewritten, invalidated or reinterpreted. Existing verified Session IDs remain valid. New sessions and assignments follow v3; a v2 history is read using its original event meanings, then continued with v3 events. The ownership, raw-author authentication, fail-closed and append-only guarantees are unchanged.

## 1. Invocation and identity

Every invocation identifies exactly one project:

```text
PROJECT_REF=<canonical project anchor URL or owner/repository>
SESSION_MODE=auto | coordinator | worker | resume | audit
SESSION_REF=<exact predecessor Session ID | latest-coordinator | task-owner>
TASK_REF=<one canonical task reference>
TASK_CARD=<one bounded task card>
```

`SESSION_MODE` defaults to `auto`. `latest-coordinator` is a lookup selector valid only with `SESSION_MODE=resume` and no `TASK_REF`. `task-owner` is a lookup selector valid only with `SESSION_MODE=resume` and exactly one `TASK_REF`. Selectors are not Session IDs. A replacement chat always creates a new Session ID and never impersonates its predecessor.

A message containing only `PROJECT_REF=<value>` is a complete normal invocation in `auto` mode. Resolve the profile, load the required project instructions, route the chat and execute the authorized work; do not ask for routine setup details already present in the profile. Optional mode/task/session inputs are for explicit exceptions only.

A same-chat continuation is not recovery: retain the verified Session ID and role, re-read live ownership and continue under the rules below. Do not invent a new Session ID or claim merely because the user resumed the same chat.

A session is project-scoped. Do not reuse Session IDs, claims, task records, branches or decisions across projects.

### 1.1 Server-backed Session ID bootstrap

A project Session ID is a protocol identifier, not a ChatGPT, Codex or browser conversation identifier. The runtime may not expose a stable chat ID; that limitation MUST NOT block startup, and agents MUST NOT fabricate an environment-issued ID or use an unverified local clock/random value.

For every genuinely new chat (Coordinator or Worker), establish its Session ID before extended inspection and before any ownership-changing operation:

1. On the configured project session ledger, post one SESSION STARTED event using Session ID: PENDING_SERVER_ID and Started at: PENDING_SERVER_TIMESTAMP. Include project ID, canonical PROJECT_REF, invocation mode, task reference (or NONE), exact Dispatch ID (or NONE), and Dispatch acknowledgement: ACCEPTED for a dispatched Worker (otherwise NOT_APPLICABLE). This single event is both session registration and dispatch receipt; do not post a separate Worker ACK. It grants no task, branch, PR or lease ownership.
2. Fetch that exact comment through the raw GitHub REST API. Read its immutable numeric comment ID and raw `created_at`; do not rely on a typed connector projection if it omits either field.
3. Derive the canonical Session ID from the server-issued dispatch when the chat accepts a Task Card: `<project.id>:session:dispatch:<Dispatch ID>` (WebHarvest: `web-harvest:session:dispatch:<Dispatch ID>`). For a new session without a Dispatch ID, use `<project.id>:session:gh-comment:<comment-id>`. The Dispatch ID or GitHub comment ID is the server-issued identity seed; never invent a timestamp/random identifier. Existing verified Session IDs remain valid.
4. Edit the same `SESSION STARTED` comment, replacing the placeholders with the derived Session ID and the exact raw `created_at` UTC timestamp. Fetch the comment again and verify its ID, project/repository, author, unchanged raw `created_at`, Session ID and declared start time.
5. Only after this read-back may the session validate the applicable authority path and attempt a claim. For write-capable work this includes the independent Maintainer authorization; for a qualifying read-only audit it includes the valid Coordinator-issued Dispatch under §6.1 and §3.8.1. A successful manual Worker does not need separate SESSION ROUTED, SESSION STATUS: ACTIVE or ACK events; the Coordinator derives ACTIVE from the verified start/dispatch receipt, applicable authority, claim and matching validator. Use the same Session ID for every later event in this chat.
6. A continuation in the same chat reuses the already verified Session ID and MUST NOT create another `SESSION STARTED` event. A replacement/new chat creates its own event and therefore a different Session ID; it never reuses or impersonates the predecessor.

If the ledger cannot be written, the comment ID or raw timestamp cannot be read, or the same comment cannot be updated and verified, remain read-only for identity- or ownership-dependent operations and report the exact missing capability. Do not fall back to a timestamp-shaped or model-invented Session ID.

Existing sessions with previously registered Session IDs remain valid; this rule applies when bootstrapping new chats and does not rewrite historical events.

## 2. The two independent state machines

Session lifecycle and resource ownership are separate state machines. Neither state is evidence of the other.

### 2.1 Session lifecycle

```text
STARTED → ROUTED → ACTIVE | IDLE | WAITING | BLOCKED
                         ↕ status updates while the session remains open
                    HANDOFF | CLOSED
```

- **STARTED** registers the chat before extended inspection. It does not claim a task or lease.
- **ROUTED** records the role and routing decision after live state has been inspected. It does not claim a task or lease.
- **ACTIVE** means the session is currently working within its authorized scope. It does not prove that a resource lease exists.
- **IDLE** means no task is currently being worked. It does not release, transfer or abandon an existing Issue, PR or branch.
- **WAITING** is non-terminal. For explicit Coordinator recovery blocked by an active predecessor lease, use the exact status `WAITING_FOR_COORDINATOR_LEASE`. Keep the same chat/session open.
- **BLOCKED** records a concrete blocker, its evidence, the unblock owner and next action.
- **HANDOFF** ends the current session by explicitly transferring its remaining work/ownership to a named successor or releasing it for election where permitted.
- **CLOSED** ends the session only after explicitly accounting for every resource it owned: released, transferred, expired, superseded, or retained as occupied work with its exact Issue/PR/branch/HEAD and next owner/action recorded.

A session may publish status updates among ACTIVE, IDLE, WAITING and BLOCKED while it remains open. HANDOFF and CLOSED are terminal lifecycle events. A session must not disappear silently.

**Session telemetry is not ownership:**
- SESSION HEARTBEAT records session liveness/progress only; it never renews a Coordinator or Worker ownership lease.
- SESSION ACTIVE does not prove a valid claim or lease.
- CHECKPOINT does not renew, release or transfer a lease.
- IDLE does not release an existing PR, branch or task.
- WAITING is non-terminal and must not be rewritten as Worker/IDLE or CLOSED merely because the lease is active.
- CLOSED requires a terminal session event and explicit accounting for all owned resources.

### 2.2 Resource ownership

Each ownership claim is scoped to a specific resource and role. Track task ownership, branch ownership, PR ownership and merge authority separately; one does not automatically imply the others.

```text
UNCLAIMED → CLAIMED → RENEWED → RELEASED | EXPIRED | SUPERSEDED
```

- **UNCLAIMED:** no valid current claim is established.
- **CLAIMED:** a claim passed eligibility, timestamp, ordering and read-back validation.
- **RENEWED:** a valid HEARTBEAT/lease-renewing PROGRESS extended the exact claim before its prior expiry. It remains the same claim chain.
- **RELEASED:** the exact effective claim was explicitly closed by a valid HANDOFF. CLAIM WITHDRAWN applies only to an invalid/losing claim; it cannot release the effective owner's claim.
- **EXPIRED:** the effective lease reached its expiry without a valid renewal. Expiry releases only the time-bounded session slot; it does not transfer an open Issue, PR or unique branch.
- **SUPERSEDED:** the exact claim was replaced by a valid, authorized successor claim or transfer. An invalid claim cannot supersede or block a valid owner.

A resource may have different ownership states at the same time: a Worker session lease can be EXPIRED while its open PR and unique branch remain occupied by the recorded former owner. Do not collapse these into one generic “owner” field. RELEASED, EXPIRED or SUPERSEDED may follow either CLAIMED or RENEWED; renewal is not required before a terminal ownership transition.

## 3. Authoritative claim validation

### 3.1 Required claim record

Every Coordinator or Worker claim MUST identify:

```text
<PROJECT-SPECIFIC CLAIM EVENT PREFIX>

Project ID: <profile project.id>
Session ID: <stable ID for this chat>
Role: <Coordinator or specialist Worker role>
Scope: <exact project/task/resource scope>
Previous claim: #<ledger/task comment ID> | NONE
Claimed at: PENDING_SERVER_TIMESTAMP
Lease until: PENDING_SERVER_TIMESTAMP
Transfer authority: NONE | HANDOFF #<ID> | Maintainer authorization <exact source>
Supersedes claim: #<exact effective predecessor claim ID> | NONE
```

The claim must also identify the canonical task/Issue, repository, branch and exact HEAD when those resources already exist. For a Coordinator-wide claim, scope is the project coordination role and the configured ledger. The previous claim field points to the exact effective predecessor claim, not merely the last comment or a session status event.

### 3.2 When a claim is eligible

A claim is valid only if it was permitted by the ownership state that existed when the claim comment was created. Its own text cannot create its authority.

A new claim is eligible only when one of these conditions is true:

1. No previous effective claim exists for the exact scope, and no existing Issue/PR/unique branch in that scope is already occupied by an untransferred owner. If existing work is present, the takeover rules in §5.2 apply.
2. The exact effective predecessor lease had already expired at the new claim's raw GitHub `created_at`, and no valid HANDOFF or later valid claim names another successor.
3. A valid HANDOFF from the effective owner names this new Session ID as successor.
4. A valid HANDOFF explicitly says `UNASSIGNED — released for election`, and a full ledger read confirms no later valid claim exists.
5. A separate, earlier Maintainer authorization explicitly names the exact effective predecessor claim to be replaced. The new claim must cite that authorization and the exact predecessor claim.

**An overlapping claim is invalid** when it was created before the effective predecessor lease expired and there was no valid HANDOFF or earlier independent Maintainer authorization naming that exact predecessor claim. Its declared future expiry does not make it valid later. It cannot become effective merely because the predecessor subsequently expires.

A claim cannot authorize itself. Text inside the claim such as “maintainer authorized”, “supersedes”, or a reference to an unrelated authorization is not proof. The authorization must be a separate, independently authored instruction/comment that predates the new claim and identifies the exact predecessor claim. A HANDOFF to another Session ID cannot be reused. A named successor cannot transfer its right to a different session except by a new valid HANDOFF or separate Maintainer authorization.

### 3.3 Ordering and competing claims

After every ownership-changing event, fetch and re-read the complete applicable ledger/task ownership thread and verify the winning claim.

- Exclude invalid claims from ownership ordering; preserve them in history and report them as invalid.
- Among competing claims that were independently eligible, order by raw GitHub comment `created_at`, earliest first. If timestamps are exactly equal, the lower numeric comment ID wins.
- Never substitute a declared timestamp, local clock, Session ID, comment-list order or connector display order for raw `created_at`.
- If a raw timestamp is unavailable, fetch the raw GitHub comment object by ID. If it remains unavailable, or if the event chain/order is ambiguous, fail closed: do not claim, renew, transfer, dispatch, edit a shared branch or perform group-level writes.
- A later heartbeat renews only the exact claim it references. It cannot displace an already valid successor or revive an expired/superseded claim.

### 3.4 HEARTBEAT and expiry

An ownership HEARTBEAT (or explicitly lease-renewing PROGRESS) MUST identify the exact claim comment it renews, its own event time, and the new expiry.

- It is valid only when created before the claim's currently effective expiry and while that claim remains the effective, unreleased claim.
- Its effective expiry is its raw GitHub `created_at` plus the configured lease duration.
- A late heartbeat cannot revive an expired lease.
- A heartbeat referring to a different, missing, released or superseded claim cannot renew ownership.
- A session heartbeat is not an ownership heartbeat.
- A CHECKPOINT is never a heartbeat and never changes ownership state.

### 3.5 Two-phase server timestamp stamping — mandatory

Never derive a GitHub event timestamp from a browser clock, model estimate, Session ID or guessed UTC offset. For every claim, ownership heartbeat/progress, checkpoint and ownership handoff/release event:

1. Post the event with its applicable event-time field set to the literal `PENDING_SERVER_TIMESTAMP`. For claims and lease-renewing events, set `Lease until: PENDING_SERVER_TIMESTAMP` too. A pending event grants no authority.
2. Fetch that exact comment's raw GitHub REST representation and read its server `created_at`. A typed connector projection may return `created_at: null`; that is a projection limitation, not evidence that the raw GitHub object lacks the timestamp. Fetch the exact comment by ID using `GET /repos/{owner}/{repo}/issues/comments/{comment_id}`. When establishing the newest ledger event, paginate `GET /repos/{owner}/{repo}/issues/{ledger_issue_number}/comments?per_page=100&page=N` until the response array is empty; inspect every page for later claims, handoffs, withdrawals and checkpoints, then re-fetch the exact winning claim/checkpoint by ID. Do not infer the timestamp from `updated_at`, local time or another comment.
3. Edit the same comment, setting its event-time field to that exact UTC value. For a lease-bearing claim/heartbeat/progress event only, calculate lease expiry as raw `created_at` plus the configured lease duration. A checkpoint, session event or release/handoff event does not acquire or extend a lease and has no lease expiry unless it explicitly renews ownership.
4. Fetch the exact comment again. Verify immutable `created_at`, declared event time and expiry. Confirm the full chain still permits the event.
5. Re-read the complete ledger/task thread and verify the resulting effective owner before any ownership-dependent action.

If a typed connector omits `created_at`, continue with the raw REST fallback above. Fail closed only if the raw GitHub representation itself omits/nulls `created_at`, cannot be fetched/read, or the exact comment cannot be updated and verified. Never repair an invalid old event by changing its historical meaning; append a fresh event.

### 3.6 Invalid-claim report

Do not delete or rewrite an invalid claim. Add a new audit entry to the relevant ledger/checkpoint or canonical task thread using this exact structure:

```text
INVALID CLAIM REPORT

Project / scope: <project and exact ownership scope>
Invalid claim: #<comment ID>
Session ID / role: <as recorded in the claim>
Raw GitHub created_at: <exact timestamp or UNAVAILABLE>
Effective predecessor claim: #<ID> (Session ID: <ID>)
Predecessor effective expiry: <exact timestamp>
Required authorization: <HANDOFF or independent Maintainer authorization naming exact predecessor>
Authorization evidence found: <exact link/ID or NONE>
Validity: INVALID — <specific rule and timestamp comparison>
Ownership consequence: claim does not own, renew, supersede or block election for this scope
Preserved history: <links to original claim and predecessor>
Checked by: <Session ID>
```

A correction is a new event linked to the source events. Never edit old comments, timestamps or claims to change their historical meaning.

### 3.7 Maintainer-authorized task ownership transfer

A `MAINTAINER AUTHORIZATION` is an independent, task-scoped authority event. It is not a claim, heartbeat, dispatch receipt, Coordinator checkpoint, or transfer of the project-wide Coordinator lease. It grants only the exact task/resource scope stated in the event, and only to the exact named successor Session ID.

**Authorization authenticity is mandatory.** The accepting agent MUST fetch the raw GitHub comment and use its `user.login` as the author identity; never trust an author name, role or permission asserted in the comment body, and never treat `author_association` alone as proof. Independently query the repository collaborator permission for that exact login. Accept only `admin` or `maintain`. If the provider cannot expose collaborator permission, an exact GitHub login in the project's explicit `work_tracking.task_authorization.maintainer_allowlist` may be used instead. An absent/empty allowlist, unresolvable author, unavailable permission with no matching allowlist entry, or a returned permission below `admin`/`maintain` MUST fail closed: the authorization is invalid and no successor claim or edit is permitted.

A Coordinator role or lease does not confer Maintainer authority. A Coordinator may author a `MAINTAINER AUTHORIZATION` only when its raw GitHub author identity independently passes the same `admin`/`maintain` permission check (or the configured allowlist fallback when permission cannot be exposed). Otherwise it may request that a Maintainer publish the authorization, but MUST NOT create, approve or self-assert one.

A Maintainer authorization MUST be posted by the Maintainer on the canonical task Issue (or its canonical PR when the task is tracked there) **before** the successor's claim is created. It MUST identify:

For a **first assignment only**, the Maintainer may publish and fully timestamp-verify the authorization before the Worker chat is opened. This is safe when the Task Card already has a server-issued Dispatch ID: §1.1 deterministically derives the dispatched Worker Session ID as `<project.id>:session:dispatch:<Dispatch ID>`, so the authorization can name that exact future Session ID before the chat exists. It MUST state `Predecessor task owner: NONE` and `Predecessor claim: NONE`; it does not authorize displacement of any existing owner or resource. The Worker must later register that same derived Session ID from the exact Dispatch, then independently discover and validate the already-published authorization. The claim is still a separate later event, after both the authorization and SESSION STARTED. This pre-start ordering exception does not apply to replacement/takeover, where the successor SESSION STARTED must exist before the separate transfer authorization is published.

- Repository and canonical task/Issue, with a precise objective and allowed path/resource scope.
- Exact Dispatch ID and Task Card reference/version when applicable.
- Predecessor task owner Session ID and exact effective predecessor task claim comment ID. If the predecessor is a Coordinator that received the task/resources through a valid prior Worker HANDOFF and created no task-scoped claim, name that exact HANDOFF plus the historical Worker claim it released, and state that no Coordinator task claim exists. A project-wide Coordinator claim is never a task claim and must not be substituted. Use `NONE` only for a first assignment with no predecessor owner/claim.
- Exact successor Worker Session ID. A selector, role, username, or “next Worker” is insufficient.
- Current live base/default-branch SHA and, for existing work, exact PR number, branch name and HEAD SHA. State `PR: NONE` and `Branch: NONE` explicitly when no such resources exist.
- Explicit authorization scope, prohibited actions, merge authority, and whether task ownership alone or specific existing PR/branch/path resources are transferred.
- `Authorization timestamp: PENDING_SERVER_TIMESTAMP`, author/authority, and status.

The authorization itself MUST use the two-phase server timestamp procedure in §3.5: publish the pending event, read its raw GitHub `created_at` by exact comment ID, update that same comment with the immutable timestamp, then read it back and verify the same ID, author, timestamp, successor identity and scope. The authorization is eligible only after this verification. The successor claim MUST be a separate later comment whose raw `created_at` is later than the authorization's raw `created_at`.

The authorization must state the predecessor condition explicitly:

- `Predecessor task owner: NONE` and `Predecessor claim: NONE` for a first assignment where no task owner/claim exists; or
- the exact predecessor Session ID and effective task claim ID being superseded/transferred; or
- when the predecessor Coordinator received resources by HANDOFF and has no task-scoped claim, the exact Coordinator Session ID, HANDOFF comment ID and released historical Worker claim ID. The Coordinator's separate project lease is identified only as coordination context, never as the task claim.

A project-wide Coordinator claim or lease is never a predecessor task claim and never grants task, PR, branch or path ownership. Only an independently authenticated Maintainer authorization or valid owner HANDOFF can establish the task transfer described here. A read-only audit claim under §3.8.1 is a separate, non-exclusive audit scope; it is not a task transfer and cannot replace the effective task owner. A Coordinator's role does not itself permit it to issue a Maintainer authorization; the Coordinator must independently pass the author-authenticity check above. Lease expiry alone is not a transfer.

After verifying the authorization, the named successor MUST create a fresh eligible task claim on the canonical task Issue/PR. The claim cites the authorization, predecessor claim (or `NONE`), exact successor Session ID, Dispatch ID, live base SHA, and explicit resource state. The successor MUST complete the claim's own two-phase timestamp stamping and full task-thread/PR/branch read-back before editing. The authorization does not itself create a claim, branch, PR, or path write permission beyond its stated scope; a claim cannot authorize itself or be backdated to precede the authorization.

Preserve all earlier events unchanged. An authorization cannot retroactively validate an earlier claim, repair an invalid claim, or silently reinterpret an expired lease. Corrections require a new authorization event followed by a new eligible claim.

#### Illustrative example — first assignment with no PR or branch

The following is an example only; identifiers and timestamps are placeholders, not real ownership records:

```text
MAINTAINER AUTHORIZATION

Repository: example-org/example-repo
Task: Issue #123 — bounded documentation update
Dispatch ID: 456789
Task Card: Issue #99 comment #456789
Predecessor task owner: NONE
Predecessor claim: NONE
Coordinator session: example:session:gh-comment:111 (coordination only)
Successor Worker Session ID: example:session:dispatch:456789
Current base SHA: aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
Authorized scope: write-capable documentation update; no source-code or test changes
Authorized paths: docs/agent-start.md; docs/agent-roles.md
PR: NONE
Branch: NONE
Path ownership: not claimed until the fresh task claim and §3.8 VALID
Merge authority: NONE
Issue-closure authority: NONE
Authorization timestamp: PENDING_SERVER_TIMESTAMP
Status: AUTHORIZED_PENDING_TIMESTAMP_VERIFICATION
```

After the raw GitHub comment is read and the same comment is updated/read back, the authorization timestamp is replaced with its exact raw `created_at`. Only then may the named Worker post a separate claim with its own pending timestamp and lease, verify that claim, pass the complete write-capable §3.8 validator, and begin the bounded documentation edits. This write-capable documentation task may keep `PR: NONE` and `Branch: NONE`; the exact authorized paths become owned only through the valid fresh claim. Do not reinterpret it as a read-only audit or apply §3.8.1.

### 3.8 Consolidated validation — mandatory

Protocol v3 uses exactly one authoritative entry validation and one closeout validation per Worker assignment. Write-capable assignments use the pre-edit validator below; strictly read-only audits use the audit-entry validator in §3.8.1. Do not require a Maintainer authorization or run the write-capable pre-edit checklist for a read-only audit. Do not repeat the same full checklist after each event. Fetch the raw timestamp/author/permission evidence needed for the applicable authority path, then perform one complete ownership-thread + live-resource read-back at each gate.

**Pre-edit validator** — run after the fresh claim has been timestamp-stamped and read back, before any file edit. Check all of the following in one pass:

1. **Identity and dispatch:** exact Project, Task, Task Card, Dispatch ID and Session ID agree across the task card, SESSION STARTED, authorization and claim; the start event contains Dispatch acknowledgement: ACCEPTED.
2. **Raw event evidence:** raw GitHub created_at, numeric comment ID and raw user.login are fetched for the start, authorization, claim and relevant predecessor/handoff/Coordinator claim. No unresolved pending timestamp or model/local timestamp is accepted.
3. **Authorization authenticity:** authorization raw author has independently verified repository permission admin or maintain; use the exact configured allowlist only if collaborator permission is unavailable, never to override a returned lower permission. Authorization names this exact successor, Dispatch, task, predecessor and resources.
4. **Ordering and lease arithmetic:** authorization precedes the fresh claim, and the claim raw time is later than both authorization and SESSION STARTED. The normal transfer/resume order is `SESSION STARTED < authorization < claim`. A first assignment with `Predecessor task owner: NONE` and `Predecessor claim: NONE` may instead use `authorization < SESSION STARTED < claim` only when the Task Card has a server-issued Dispatch ID and the authorization names the exact Session ID deterministically derived from that Dispatch under §1.1; the authorization must be raw-timestamp-stamped/read back before startup, and no existing task/resource owner may be displaced. This exception does not apply to replacement/takeover: the successor SESSION STARTED event must precede its transfer authorization. Lease expiry equals claim raw created_at plus configured Worker lease. The predecessor HANDOFF and Coordinator lease are separately validated; a Coordinator claim is never treated as a Worker task claim.
5. **Ownership chain:** predecessor Session ID and task-level authority match the task thread. Normally cite the effective predecessor task claim; if a Coordinator received the resources through a valid HANDOFF and has no task-scoped claim, validate that exact HANDOFF and the released historical Worker claim instead. Never substitute the Coordinator project lease for a task claim or reuse a released historical claim. The complete task thread contains no later valid competing claim, HANDOFF, withdrawal or conflicting transfer. Preserve invalid/historical events without rewriting them.
6. **Live resources:** canonical Issue is open; PR state, merge state, branch ref, exact HEAD and live base SHA match the authorization and claim; branch ref equals PR head SHA; base ref equals the configured default branch's live SHA.
7. **Scope and collision:** changed paths and intended writes are within the authorized allowlist; no conflicting open PR or other owner controls those paths/resources; all prohibited actions remain excluded.
8. **Execution environment:** the Worker inspected the available local/remote editing and build capabilities and the repository's actual CI workflows before relying on an environment limitation. If an environment/tooling blocker is cited, the §9.1 mandatory evidence is present and a viable remote fallback was not overlooked.

Output exactly VALID or BLOCKED, followed by the concrete checks and evidence IDs/SHAs. Any failed, unknown or unavailable check means BLOCKED; do not edit or try to repair authority by inference. Record the compact result on the canonical task Issue/PR as one PRE-EDIT VALIDATION note. This note is evidence, not a claim or authority event.

**Closeout validator** — run once after the final commit and exact-head checks, immediately before the terminal handoff. Check:

1. The effective claim and ownership chain remain valid; no conflicting transfer/claim appeared.
2. Final commit SHA is the live PR HEAD and branch ref; base SHA is current and recorded.
3. The complete diff contains only authorized paths and PR-description metadata; no source, tests, workflows, secrets, settings, billing, runtime or branch-protection changes.
4. PR description reflects actual scope, evidence, tests/checks actually run, exact HEAD/base, remaining acceptance and risks.
5. Every applicable CI check is classified against the exact final HEAD (success/failure/queued/in-progress/cancelled/skipped/unavailable); stale-head success is not accepted.
6. Open risks/blockers and next action are explicit; PR and Issue remain open/unmerged unless separately authorized.
7. Handoff names the exact Coordinator successor, final SHA, CI evidence and transferred resources; merge authority and Issue-closure authority are explicitly NONE unless a separate exact authorization says otherwise.
8. Any environment/tooling blocker satisfies §9.1, including inspected workflow capabilities and alternatives; an unverified local-only limitation is not accepted as a terminal BLOCKED outcome.

Output VALID or BLOCKED with concrete failed checks. A BLOCKED closeout must not claim resources were transferred; state the blocker and preserve ownership. A VALID closeout is recorded in the single terminal WORKER HANDOFF/WORKER CLOSEOUT event.

### 3.8.1 Read-only audit entry validator — no separate Maintainer authorization

A Coordinator may issue a bounded read-only audit Dispatch under its valid, unexpired Coordinator claim. The Dispatch itself is the task authority for this limited path; it is not a MAINTAINER AUTHORIZATION and MUST NOT be reused to authorize implementation or repository mutation.

This rule applies to read-only Dispatches issued under this protocol revision. Existing Dispatches, claims and Maintainer authorizations created under the earlier v3 gate remain valid historical authority and are not revoked or reinterpreted; complete those assignments under their recorded Task Card/authorization contract. Do not silently downgrade an existing write-capable or authorization-gated assignment to this path.

A read-only Worker may claim and begin the audit after all checks below pass in one consolidated validation:

1. **Coordinator authority:** the Dispatch was issued by the currently effective Coordinator Session under a valid, unexpired Coordinator claim; the claim and checkpoint chain are valid at Dispatch creation.
2. **Session and Dispatch identity:** the exact Dispatch ID, Task Card, canonical task and Worker Session ID match the verified SESSION STARTED event, which contains Dispatch acknowledgement: ACCEPTED. The Session ID and raw start timestamp were read back under §1.1.
3. **Read-only boundary:** the Task Card explicitly says READ ONLY; implementation, source/test/docs/workflow edits, branch creation, commits, PR creation or modification, labels, issue-body changes, settings, releases and closures are prohibited. The allowed output is an evidence report and recommendation only. Required resource declarations are `PR: NONE`, `Branch: NONE`, `Paths: NONE`.
4. **Task and live-base check:** the canonical task is open and still matches the Dispatch objective. The Worker re-reads live default-branch SHA, task history, relevant source and tests; any supplied base SHA is refreshed before audit. A changed base does not invalidate a read-only audit if the Worker records and audits the new live SHA; it must not report findings against an obsolete base as current.
5. **Audit-scope ownership and collision:** use the dedicated scope `READ_ONLY_AUDIT:<Dispatch ID>`; it is independent of implementation/task ownership and MUST NOT supersede, transfer, renew or block the owner of the canonical Issue, PR, branch or paths. No later valid claim, handoff, withdrawal or competing audit may own the same audit scope. The Worker posts one fresh claim for this exact audit scope, stamps it under §3.5 and confirms the complete audit-scope thread. It may coexist with implementation ownership because it grants no branch, path, PR or write authority; do not inspect or alter another owner's private workspace or unmerged branch.
6. **Sensitivity and escalation:** the task is not marked sensitive/high-impact and does not request secrets, personal data extraction, production access, security-sensitive operational changes or other excluded actions. Any ambiguity, scope expansion, collision or need to write means STOP and request a separately authorized task; do not self-upgrade the Dispatch.

Record `AUDIT ENTRY VALIDATION: VALID` or `BLOCKED`, with exact Session ID, Dispatch ID, Coordinator claim/checkpoint, task claim, live main SHA, task-thread evidence and collision/sensitivity result. The note is evidence, not an authority event. Only after VALID may the Worker inspect and report within the stated read-only boundary.

A read-only audit may recommend a follow-up implementation Task Card, but MUST NOT create or dispatch it, modify the issue, or begin implementation. A follow-up write task requires its own scope, collision check, authorization under §3.7 and the write-capable §3.8 pre-edit validator. A later Maintainer authorization cannot retroactively convert the audit claim into a write claim.

## 4. Coordinator election and recovery

### 4.1 Mode routing

| Invocation | Routing rule |
|---|---|
| `SESSION_MODE=auto`, same verified chat | Continue its existing role/Session ID; validate ownership before writes. |
| `SESSION_MODE=auto`, new chat with a task | Route to Worker evaluation for that task; ownership still must be claimed legally. |
| `SESSION_MODE=auto`, new chat without a task and no valid Coordinator lease | Attempt Coordinator election. |
| `SESSION_MODE=auto`, new chat while a valid Coordinator lease exists | Route to Worker evaluation only. Worker implementation requires a valid fresh Dispatch OPEN checkpoint and all task gates. |
| `SESSION_MODE=coordinator` | Explicit attempt to acquire Coordinator ownership. |
| `SESSION_MODE=resume` with Coordinator predecessor | Explicit Coordinator recovery; follow §4.2. |
| `SESSION_MODE=resume` with Worker predecessor and one TASK_REF | Worker recovery; follow §5. |
| `SESSION_MODE=audit` | Read-only; no ownership changes. |

An active Coordinator lease causes ordinary new auto sessions to be evaluated as Workers; it does not authorize implementation. A Worker needs an explicit task or a valid dispatch gate. If dispatch is PAUSED, stale, missing or invalid, the Worker records IDLE without claiming a task or branch.

### 4.2 Explicit Coordinator recovery

When `SESSION_MODE=resume` resolves a Coordinator predecessor (including `SESSION_REF=latest-coordinator`), or `SESSION_MODE=coordinator` requests Coordinator ownership:

- If the effective predecessor lease is active and there is no valid HANDOFF or separate Maintainer authorization naming that exact claim, publish `SESSION STATUS: WAITING_FOR_COORDINATOR_LEASE` with predecessor Session ID, exact effective claim and raw server-derived expiry. Do not claim, route as Worker, publish IDLE or close the session.
- Keep this same chat/session open. On the next user turn, re-read the complete ledger and validate the entire chain again. If the lease remains active, refresh WAITING. If it expired and no later valid claim or named successor supersedes it, create a fresh claim with this waiting session's existing Session ID.
- Do not promise background polling, timers or automatic wake-up. A user turn resumes the same chat.
- If a valid HANDOFF names this replacement Session ID, only that session may claim. If it names another session, follow that successor's chain and do not claim on its behalf.
- `UNASSIGNED — released for election` means the previous owner explicitly released the Coordinator claim for a new election; confirm no later valid claim exists before claiming.
- Same-chat Coordinator continuation keeps its Session ID. If its lease expired, it must create a fresh claim, not a late heartbeat, then re-read the full ledger before group-level writes.

The lifecycle state is WAITING, while ownership remains UNCLAIMED until a fresh valid claim is established.

## 5. Worker, task, branch, PR and merge ownership

### 5.1 Separate ownership dimensions

Record these independently:

- **Task ownership:** responsibility for the canonical Issue/task and its acceptance criteria.
- **Branch ownership:** authority to commit to the exact branch and HEAD lineage.
- **PR ownership:** responsibility for maintaining the exact PR, its description, checks, review findings and closeout.
- **Merge authority:** permission to merge a particular PR under this workflow and the repository's actually enforced rules.

PR authorship, assignee, branch name, lack of heartbeat, elapsed time or a green CI result is not proof of transfer or merge authority.

### 5.2 Worker recovery and takeover

Expiry of a Worker lease releases the active Worker session slot only. It does not transfer or abandon an open Issue, PR or unique unmerged branch. Such work remains occupied by the recorded former owner until valid transfer, verified merge or explicit closure/reconciliation.

Takeover of existing work requires all of the following:

1. A valid HANDOFF from the previous owner naming the exact successor Session ID; **or** a separate, explicit Maintainer instruction naming the exact task, predecessor claim (if one exists), PR, branch and current HEAD SHA.
2. A fresh eligible claim by the successor, identifying the previous claim and transfer authority.
3. A complete read-back of the task thread, PR and branch proving the successor is the exclusive valid owner of each transferred resource.
4. The transfer and exact old/new Session IDs, claim IDs, PR, branch and HEAD are recorded on the canonical task Issue/PR before editing.

A HANDOFF naming a different successor cannot be reused. If any identity, timestamp, claim, PR, branch or HEAD is ambiguous, preserve the work and stop editing.

### 5.3 Merge authority

The PR owner may merge its own PR when:
1. the current PR HEAD is the exact reviewed HEAD;
2. every applicable required check has completed successfully on that exact SHA;
3. the owner has documented a substantive technical self-review and resolved all substantive findings;
4. every actually enforced approval or merge-queue requirement is satisfied; and
5. the merge operation is authorized and can use an expected-HEAD guard.

A separate independent review is **not required by default**. Do not invent an approval requirement that is not configured or enforced. Never claim an independent review when only self-review occurred.


#### Simplified single-account review mode — ACTIVE

WebHarvest currently operates in `SIMPLIFIED_SINGLE_ACCOUNT` mode because repository work is performed through one GitHub account. In this mode, **AUTO-APPROVE is the default internal review decision**; do not block completed work waiting for a second account or an independent GitHub review that cannot be supplied.

The PR owner or Coordinator performs and records a substantive self-review against the exact current PR HEAD. When all substantive findings are resolved and all applicable required CI checks pass on that exact SHA, record `AUTO-APPROVED (SINGLE_ACCOUNT_MODE)` in the PR conversation, including the reviewed HEAD SHA, findings disposition and exact check results. This record is the workflow's approval decision; it is not represented as a GitHub `APPROVED` review or as an independent review.

Do not attempt to approve a PR through GitHub when the authenticated account is its author; GitHub rejects self-approval. Do not ask the user to provide a second account or repeat authorization solely to obtain a formal review. Continue the workflow using the recorded AUTO-APPROVE decision.

This mode does not bypass actual GitHub branch-protection, required-review, merge-queue, CI, or expected-HEAD requirements. If GitHub enforces a gate that the single account cannot satisfy, report that exact external merge blocker; do not misstate it as an internal review failure. Merge authority remains governed separately by this section and the explicit task/PR handoff or Maintainer instruction. The mode remains active until the project profile explicitly changes it.

A Coordinator may merge a Worker-owned PR only after the Worker has recorded a formal merge-ready HANDOFF naming the Coordinator Session ID and transferring PR/branch merge responsibility at the exact HEAD. Coordinator role alone is not merge authority. A Maintainer may separately direct a specific merge; record the exact PR/HEAD and instruction.

After merge, verify merged state and merge commit on the default branch, classify post-merge checks, and update the canonical Issue. Close the Issue only when every acceptance criterion is complete.

## 6. Dispatch and checkpoints

A Coordinator checkpoint is a current navigation snapshot, not an ownership event. It MUST identify the Coordinator Session ID, exact effective Coordinator claim, raw server timestamp, live main SHA, queue/ownership inventory, blockers, unknowns, next actions and `Dispatch state: OPEN | PAUSED`.

**OPEN is queue eligibility, not proof of delivery.** It means a ready task may be assigned under the gates below. It does not mean a Worker was started, notified, or has accepted work. A Coordinator MUST NOT report a task as dispatched merely because it posted an Issue/PR comment, created a task card, or invoked a GitHub Actions workflow.

Dispatch defaults to PAUSED. OPEN is permitted only after a fresh review establishes that:
- the Coordinator claim is valid and unexpired;
- the checkpoint's own `Checked at` matches its raw GitHub `created_at`;
- `Main SHA` equals live main;
- no merge-ready, close-ready or Coordinator-owned unblock action is waiting;
- a concrete task is ready, bounded and dependency-clear;
- no task/PR/branch/path conflict exists; and
- a Worker slot is available.

### 6.1 v3 manual dispatch and Worker lifecycle

A concrete dispatch is a bounded Task Card with one exact Dispatch ID, canonical task, acceptance criteria, allowed paths, expected PR/branch/HEAD/base, verification gates and manual transport. The Coordinator records the card on the ledger and canonical task Issue. For manual transport its status is READY_FOR_MAINTAINER_START; this is not SENT, ACTIVE or proof that a chat exists.

The supported WebHarvest transport is **manual ChatGPT session start**:

- The Maintainer opens the new Worker chat and supplies the Task Card/Dispatch ID.
- ChatGPT cannot autonomously spawn or resume a separate chat session, message another chat, or guarantee background polling/wake-up. A later user turn is required to continue a waiting chat.
- GitHub Actions is not an agent runtime or session dispatcher. Copilot is not used as a Worker; any separately authorized Copilot use is orchestration-only.
- Do not claim delivery, execution or retry merely because a GitHub comment or workflow run exists.

The Worker follows one of two compact sequences:

**Write-capable task:**
1. **SESSION STARTED:** the new chat registers once on the configured ledger, includes the exact Dispatch ID and Dispatch acknowledgement: ACCEPTED in that same event, and completes the §1.1 server-ID/timestamp read-back. This is registration/receipt only, not ownership.
2. **MAINTAINER AUTHORIZATION:** an independently authenticated Maintainer posts a separate task-scoped authorization naming the exact Session ID, Dispatch, predecessor owner/claim, task and live PR/branch/HEAD/base. Verify it under §3.7. It is the authority grant, not the claim.
3. **TASK CLAIM + PRE-EDIT VALIDATION:** the named Worker posts one fresh task claim after authorization, stamps it in place, and completes the write-capable §3.8 pre-edit validator. The verified claim activates only the authorized ownership.
4. **WORK + HANDOFF/CLOSEOUT:** the Worker implements only the authorized scope, runs the single §3.8 closeout validator, then posts one terminal task event returning the exact task/resources to the Coordinator (or naming another explicitly authorized successor).

**Strictly read-only audit:**
1. **SESSION STARTED:** same registration and exact Dispatch receipt as above.
2. **DISPATCH AUTHORITY:** no separate Maintainer authorization is required. The Coordinator-issued READ-ONLY Task Card is sufficient only when the Coordinator claim is valid and the Worker passes §3.8.1. This grants no write authority.
3. **TASK CLAIM + AUDIT ENTRY VALIDATION:** the Worker posts one fresh task claim, stamps it in place, and completes §3.8.1. The claim reserves only the audit task/session slot.
4. **AUDIT + HANDOFF/CLOSEOUT:** inspect and report only. Run the closeout validator's applicable ownership/evidence checks, then post one terminal HANDOFF/CLOSEOUT with `PR: NONE`, `Branch: NONE`, `Paths: NONE`. Any proposed implementation is a recommendation for a new separately authorized task.

Do not add a separate Worker ACK, SESSION ROUTED, routine SESSION STATUS: ACTIVE, or duplicate ownership checkpoint to this sequence. The Coordinator verifies the applicable path records and derives the Worker state; session telemetry is optional and never changes ownership. Use SESSION STATUS only for a material BLOCKED/WAITING condition that needs a durable update.

The initial Coordinator dispatch record may use PREPARED followed by READY_FOR_MAINTAINER_START. A manual dispatch must never be labelled SENT or ACKNOWLEDGED; its Worker receipt is the exact Dispatch acknowledgement embedded in SESSION STARTED. Once the Worker claim and applicable entry validator (§3.8 or §3.8.1) pass, the Coordinator may record the dispatch as ACTIVE in its next normal checkpoint; no extra Worker event is needed.

A machine transport, automated cross-chat spawning/resumption, background polling, GitHub Actions agent runtime or Copilot Worker is outside this protocol's supported WebHarvest operation. Do not implement or imply one without a separately approved protocol revision and actual verifiable runtime capability.

A Worker without a direct Task Card may self-select only under the newest valid OPEN checkpoint and all existing readiness/ownership gates. A direct Maintainer assignment bypasses auto-selection only. For write-capable work it does not bypass independent authorization, fresh claim or §3.8 validation. For a strictly read-only audit, the Coordinator-issued Dispatch and §3.8.1 audit-entry validation apply; no separate Maintainer authorization is required.

After any ownership-changing operation, complete the single required read-back before editing or group-level changes. Never dispatch a Worker merely because a Coordinator lease is active or a slot is free.


### 6.1.1 Manual Worker wake-up, resume and replacement handshake

This subsection defines the manual-chatgpt transport handshake. It does not create a second lifecycle or ownership system: §2 remains the session/resource state machine, §§3 and 5 remain the claim/transfer authority, and §3.8 / §3.8.1 remain the only entry validators.

#### Authority, session and transport are independent

Track three facts separately:

1. **Task authority:** the Task Card/Dispatch defines the bounded objective; a write-capable Worker additionally requires a valid exact-session Maintainer authorization under §3.7, a fresh eligible task claim, and §3.8 = VALID. A read-only audit follows §3.8.1.
2. **Session state:** SESSION STARTED registers a chat and, for a dispatched Worker, records Dispatch acknowledgement: ACCEPTED. It does not prove that the chat is currently being attended, that a later prompt was pasted, or that task ownership exists.
3. **Manual transport state:** a Coordinator can prepare a prompt for the Maintainer to paste. It cannot deliver that prompt to another ChatGPT chat, resume that chat, or observe a paste unless a later event in the target chat proves the Worker resumed.

A GitHub comment, authorization, checkpoint, Task Card, prepared prompt, or workflow run is never proof of cross-chat delivery. No background polling, timer, chat spawning, cross-chat send, or autonomous wake-up is supported by manual-chatgpt.

#### Evidence-backed dispatch and wake-up statuses

Use these exact labels as Coordinator checkpoint / dispatch navigation states. They do not replace SESSION events or ownership claims.

| Status | Meaning and minimum evidence |
|---|---|
| `READY_FOR_MAINTAINER_START` | A bounded Task Card exists and is ready to be pasted into a new Worker chat. No accepted Worker SESSION STARTED event exists for this Dispatch. |
| `WAITING_FOR_MAINTAINER_AUTHORIZATION` | The exact Worker chat has a verified SESSION STARTED / ACCEPTED event, but the required write-capable Maintainer authorization is absent or not yet verified. No claim, branch or edit is permitted. |
| `WAKEUP_REQUIRED` | The exact Worker session is registered and the required authorization is now verified, but the Worker has not yet demonstrated the post-authorization claim/entry-validation transition. A user turn in that chat is required. |
| `RESUME_PROMPT_READY` | A single paste-ready same-chat prompt has been prepared for the Maintainer. It is a handoff artifact only: not sent, pasted, delivered, resumed, or ACTIVE evidence. This is the prepared substate of `WAKEUP_REQUIRED`. |
| `WORKER_ACTIVE` | The exact Worker Session ID has a valid eligible claim and the applicable entry validator is recorded as VALID; the Coordinator has read back those exact events. This says nothing about a separate chat unless those events identify it. |
| `REPLACEMENT_TAKEOVER_AUTHORIZATION_REQUIRED` | The original Worker chat is unavailable/terminal and a new chat has registered a new Session ID, but the exact predecessor-to-successor transfer authority required by §5.2 / §3.7 is not yet verified. |
| `REPLACEMENT_TAKEOVER_BLOCKED` | Replacement identity, predecessor ownership, Maintainer identity/permission, transfer scope, resources, or required raw GitHub evidence is ambiguous/unavailable. No claim, branch, edit or PR action is permitted. |

**Allowed transitions and proof:**

1. `READY_FOR_MAINTAINER_START` → `WAITING_FOR_MAINTAINER_AUTHORIZATION` only after the new Worker chat publishes a raw-read-back-verified SESSION STARTED event with the exact Dispatch ID and acknowledgement ACCEPTED. The user must have pasted/launched the Task Card in that chat; a GitHub Task Card alone is not a start.
2. If the required authorization already exists when the Worker starts, the Worker validates it in that initial turn and proceeds to its fresh claim and §3.8. Do not manufacture an intermediate wake-up or ask the Maintainer to paste a second prompt.
3. `WAITING_FOR_MAINTAINER_AUTHORIZATION` → `WAKEUP_REQUIRED` only after the Coordinator verifies the exact-session authorization under §3.7, including raw author, raw timestamp, repository permission, exact Session ID, Dispatch, task, scope and live base/resources. Authorization grants authority only; it does not resume the chat.
4. `WAKEUP_REQUIRED` → `RESUME_PROMPT_READY` when the Coordinator emits one complete prompt and explicitly tells the Maintainer to paste it into the original Worker chat. Do not label it SENT, DELIVERED, ACKNOWLEDGED or ACTIVE.
5. `RESUME_PROMPT_READY` → `WORKER_ACTIVE` only after the original Worker chat resumes with the same verified Session ID, re-reads live GitHub state, confirms the exact authorization and current base, establishes one eligible claim if no valid claim already exists, passes §3.8, and the Coordinator reads back those exact records. Pasting the prompt alone is not this transition.
6. If the original chat is unavailable or terminal, do not continue using its Session ID. Start a replacement chat with a new server-derived Session ID and follow the replacement path below. A prompt prepared for a replacement is not a same-chat resume.
7. Any missing, conflicting, stale or unverifiable evidence transitions to the applicable WAITING/BLOCKED status; never infer delivery, authorization, ownership or session liveness.

#### Worked example — authorization exists before first Worker startup

This is a first assignment, not a replacement or takeover. The identifiers and timestamps below are illustrative. The Task Card already exists on the ledger with Dispatch ID `456789`; it declares no predecessor owner, no predecessor claim, no PR, no branch and no occupied paths. The project is `example`, so §1.1 derives the dispatched Worker Session ID as `example:session:dispatch:456789` before the chat is opened.

1. **Maintainer authorizes first.** The Maintainer posts a write-capable authorization on the canonical task Issue and completes §3.5 timestamp stamping. The raw GitHub event is comment `#9001`, authored by `maintainer-login`, raw `created_at=2026-01-10T09:00:00Z`; an independent repository permission lookup returns `admin` (or `maintain`). The comment names repository, canonical task, Task Card and Dispatch `456789`; exact successor Session ID `example:session:dispatch:456789`; predecessor owner/claim `NONE`; current live base SHA; exact allowed paths and prohibited actions; `PR: NONE`, `Branch: NONE`; and merge/Issue-closure authority `NONE`. The same comment ID, author, raw timestamp, successor identity and scope are read back. The authorization is now eligible, but no Worker session, claim or active work exists yet.
2. **Worker starts from the Task Card.** The Maintainer opens a new Worker chat and supplies the canonical project, task, ledger, Dispatch ID and Task Card reference. The Worker follows §1.1: posts one SESSION STARTED event with Dispatch acknowledgement `ACCEPTED`, fetches the exact raw comment, and derives/resolves its own Session ID from Dispatch `456789`. The raw SESSION STARTED event is `#9002`, `created_at=2026-01-10T09:05:00Z`, and its exact Session ID is `example:session:dispatch:456789`. It is not a new identity invented by the prompt.
3. **Worker discovers and validates authority in the same initial turn.** Before asking for another prompt or authorization, it fetches the complete canonical task and ledger threads, Task Card `#456789`, authorization comment `#9001` by exact ID and raw REST representation, repository permission for `maintainer-login`, live base ref, and all relevant claims/resources. It verifies raw author and permission; authorization timestamp/read-back; exact repository/task/Dispatch/Task Card and path scope; exact successor Session ID equals its own verified Session ID; predecessor owner and claim are both `NONE`; authorization predates SESSION STARTED; the live default-branch SHA still equals the SHA authorized in that comment; and no later/competing claim, HANDOFF, withdrawal, conflicting owner, occupied PR, branch or path exists. If any fact is missing, ambiguous, stale or inconsistent, it fails closed as BLOCKED.
4. **Worker claims and validates.** Only after those checks, the Worker posts one fresh eligible task claim citing authorization `#9001`, Task Card/Dispatch, exact Session ID, live base SHA, `Previous claim: NONE`, and `PR: NONE` / `Branch: NONE` / exact path scope. It stamps and reads back the claim under §3.5. Example raw claim time is `2026-01-10T09:08:00Z`; with a configured four-hour Worker lease, expiry is `2026-01-10T13:08:00Z`. It then runs the complete write-capable §3.8 validator, including all eight checks and full task-thread/resource read-back. The result is recorded as `VALID` only if every check passes.
5. **Work proceeds without a second wake-up.** The Worker may now edit only the authorized paths. No second wake-up prompt, duplicate authorization, second SESSION STARTED, duplicate claim, new Dispatch, branch or PR is required. The initial authorization grants authority, not delivery or ACTIVE status; `WORKER_ACTIVE` is derived only after the Worker has its valid claim and §3.8 = `VALID`.

The required ordering for this path is `authorization < SESSION STARTED < claim < §3.8 VALID < first edit`. It is a narrowly scoped first-assignment exception to the usual `SESSION STARTED < authorization < claim` order. Do not apply it to replacement/takeover, which still requires the successor SESSION STARTED before its independent transfer authorization. Never infer PASS from the prose example: validate the live raw events and resources for the actual task.

#### Existing Worker chat — RESUME_EXISTING_SESSION

Use this path only when the original Worker chat is available. The destination is that exact existing chat.

Coordinator:
1. Re-read the canonical Issue, complete applicable task/ledger threads, exact SESSION STARTED event, effective claim/resource state, both authorization/transfer events when applicable, live default-branch SHA, PR/branch/HEAD and changed-path inventory.
2. Verify the Maintainer authorization is for the exact existing Session ID and Dispatch. If it is not yet available, remain `WAITING_FOR_MAINTAINER_AUTHORIZATION`; do not prepare a write prompt.
3. Once authorization is verified, record `WAKEUP_REQUIRED` and prepare exactly one paste-ready resume prompt. Tell the Maintainer: **paste this into the original Worker chat**, not a new chat. The Coordinator does not send it.
4. Do not create another SESSION STARTED, Dispatch, claim, branch or PR. A claim is created only if the target chat's GitHub read-back proves that no valid eligible claim exists and the normative claim sequence requires one; an existing valid claim is retained, not duplicated.

Worker:
1. Retain the exact existing Session ID and role. Do not register another session or impersonate a different one.
2. Re-read the full task and relevant ledger history, original Task Card and amendments, exact authorization comments, effective claim, current PR/branch/HEAD/path state, and live main. Do not rely on the prior private chat transcript or stale local state.
3. If authorization predates startup, validate it in this initial turn. If authorization arrived later, validate the exact authorization/addendum named by the prompt. If the base changed from the authorized SHA, stop and request a new exact-session Maintainer addendum.
4. If there is no effective claim, post one fresh eligible claim after authorization and complete §3.5 stamping/read-back. If a valid claim already exists for this same Session ID and scope, do not create a duplicate claim merely because the chat resumed.
5. Run the complete applicable §3.8 / §3.8.1 entry validation once. Continue only on VALID. Then report evidence through the canonical Issue/ledger and proceed within the existing task scope.

**Paste-ready same-chat prompt template:**

```text
RESUME THE EXISTING WORKER SESSION — SAME CHAT ONLY.
Do NOT register a new session, create a new Dispatch, or duplicate an existing valid claim, branch or PR.

PROJECT_REF=<canonical repository URL>
SESSION_MODE=resume
SESSION_REF=<exact existing Worker Session ID>
DESTINATION=RESUME_EXISTING_SESSION
TASK_REF=<canonical Issue or PR URL>
LEDGER_REF=<configured ledger URL>
DISPATCH_ID=<exact Dispatch ID>
SESSION_ID=<exact existing Worker Session ID>
TASK_CARD=<exact Task Card comment ID>
MAINTAINER_AUTHORIZATION=<exact authorization comment ID>
AUTHORIZATION_ADDENDUM=<exact addendum ID, or NONE>

Paste this prompt into the ORIGINAL Worker chat identified by SESSION_ID.
Retain that exact Session ID and role. Re-read the complete task/ledger evidence,
the raw authorization event(s), effective claim, resources and live default-branch
SHA. Do not assume the previous private chat transcript or local worktree is
available. If the authorized base SHA changed, stop and request a new
Maintainer addendum. Do not create a duplicate claim: create one fresh claim
only if no valid claim already exists and the protocol requires it. Run the
complete applicable entry validator; do not edit unless it returns VALID.
Do not merge or close the Issue unless separately authorized.
```

#### Unavailable/terminal Worker chat — REPLACE_UNAVAILABLE_SESSION

Replacement is a new session and an ownership transition, not a same-chat resume.

1. Open a new chat and register a new server-derived SESSION STARTED event for the existing Dispatch. Never reuse, guess, impersonate, rewrite or claim the predecessor Session ID. The new event must identify the exact Dispatch and acknowledgement ACCEPTED.
2. Reconstruct the work from GitHub only: Task Card and amendments, canonical Issue, complete ledger/task threads, predecessor SESSION STARTED and effective claim, valid HANDOFF or transfer authorization, PR, branch, exact HEAD, changed paths, live base and exact-head CI. Do not assume access to the predecessor's private chat transcript or local worktree.
3. Resolve the effective predecessor Session and claim from raw GitHub events. If more than one candidate remains or the resource chain is ambiguous, set `REPLACEMENT_TAKEOVER_BLOCKED` and stop.
4. If the predecessor lease is live/unexpired, require a separate, independently timestamped Maintainer authorization naming the exact predecessor Session ID and effective claim, the exact new successor Session ID and verified SESSION STARTED event, canonical task, Dispatch, and every transferred Issue/PR/branch/path resource with exact PR number, branch and HEAD. It must explicitly preserve merge and Issue-closure authority as NONE unless separately granted. The new chat must not claim first and seek permission later.
5. If the predecessor lease expired, expiry releases only the session slot. An open Issue, PR, unique branch or path remains occupied under §5.2. Obtain a valid predecessor HANDOFF or separate exact Maintainer transfer authorization for those resources before claiming or editing.
6. A valid HANDOFF naming the exact successor Session ID is the preferred transfer path. A HANDOFF naming another session cannot be reused or forwarded. Follow §5.2 and preserve the predecessor history.
7. A user may explicitly authorize a one-time forced replacement takeover in the new-chat prompt. That intent may be recorded as the required independent GitHub Maintainer authorization only when the acting GitHub identity is independently verified as repository `admin` or `maintain`, the authorization is posted as a separate event before the successor claim, and its exact raw comment is read back and timestamp-stamped. The prompt itself is not a GitHub event, timestamp, identity proof or permission grant. If permission or write/read-back capability cannot be verified, remain BLOCKED and request an independently authenticated Maintainer event.
8. The successor posts one fresh claim citing the exact predecessor claim and transfer authority (or the explicit NONE condition for a genuinely first assignment), then passes the complete §3.8 validator before any file edit. Re-read the complete task thread and every transferred resource. No new Issue, Dispatch or duplicate PR is created.

**Paste-ready replacement prompt template:**

```text
REPLACE AN UNAVAILABLE WORKER SESSION — NEW CHAT / NEW SESSION ID.
Do NOT impersonate or reuse the predecessor Session ID.
Do NOT create a new Issue, Dispatch or duplicate PR.

PROJECT_REF=<canonical repository URL>
SESSION_MODE=worker
TASK_REF=<canonical Issue or PR URL>
LEDGER_REF=<configured ledger URL>
DISPATCH_ID=<existing Dispatch ID>
TASK_CARD=<exact Task Card comment ID>
DESTINATION=REPLACE_UNAVAILABLE_SESSION
PREDECESSOR_SESSION_ID=<exact predecessor Session ID, or RESOLVE_FROM_GITHUB>
PREDECESSOR_CLAIM=<exact effective claim comment ID, or RESOLVE_FROM_GITHUB>
TRANSFER_AUTHORIZATION=<exact HANDOFF/Maintainer authorization comment ID, or NONE>
TAKEOVER_AUTHORIZATION_INTENT=EXPLICIT_ONE_TIME_MAINTAINER_AUTHORIZATION_REQUEST

Open a NEW chat. Register a new server-derived Session ID and recover the task
from GitHub records only; do not assume access to the predecessor transcript or
local worktree. Resolve and verify the exact predecessor claim and every
occupied resource. If the predecessor is live/unexpired, obtain a separate
Maintainer authorization naming both exact Session IDs, predecessor claim,
successor SESSION STARTED event, task, Dispatch and exact Issue/PR/branch/HEAD/
path resources. The explicit one-time intent above permits recording that
authorization only after independently verifying the acting GitHub login has
admin or maintain permission and raw-read-back stamping the separate comment.
If identity, permission, transfer scope or raw read-back cannot be verified,
remain BLOCKED. If the predecessor lease expired, do not treat open resources
as released; apply §5.2. A valid HANDOFF to this exact successor may be used.
Post one fresh claim citing the transfer authority and predecessor claim, then
run the complete §3.8 validator. No branch or edit before VALID. No merge or
Issue closure unless separately authorized.
```

#### Worked event sequences

**(a) Same-chat resume after authorization arrives later**

`READY_FOR_MAINTAINER_START` → exact Worker SESSION STARTED / ACCEPTED → `WAITING_FOR_MAINTAINER_AUTHORIZATION` → Maintainer posts exact authorization and raw read-back succeeds → Coordinator records `WAKEUP_REQUIRED` and `RESUME_PROMPT_READY`, then tells the Maintainer to paste the prompt into the original Worker chat → original chat resumes with the same Session ID → Worker re-reads authorization and live main, posts a fresh claim only if none is already valid, and runs §3.8 → Coordinator verifies claim + VALID note → `WORKER_ACTIVE`. The prompt preparation and paste are not delivery/ACTIVE evidence.

**(b) Replacement while predecessor lease is active**

Original Worker claim remains effective and its lease is unexpired → predecessor chat is confirmed unavailable/terminal → replacement chat registers a different Session ID → `REPLACEMENT_TAKEOVER_AUTHORIZATION_REQUIRED` → Maintainer posts a separate authorization naming exact predecessor Session/claim and exact successor Session/SESSION STARTED, task, Dispatch and transferred resources → raw author/permission/timestamp/scope are verified → successor publishes a fresh claim citing that authorization and predecessor claim → complete §3.8 = VALID → successor may edit only the authorized resources. No overlapping claim is valid before transfer authority.

**(c) Replacement after predecessor lease expiry with an open PR/branch**

Predecessor Worker lease expires → only the session slot is released; the open Issue/PR/branch/paths remain occupied by the recorded former owner → replacement registers a new Session ID → resolve exact PR, branch and HEAD → obtain a valid HANDOFF to the exact successor or separate Maintainer authorization naming those resources → fresh successor claim and full §5.2 / §3.8 read-back → edit only after VALID. Expiry alone never transfers the open PR or branch.

**(d) Predecessor HANDOFF to a named successor**

Predecessor publishes a valid terminal HANDOFF naming successor Session ID and exact task/resources/HEAD → only that successor may accept the transfer → successor chat registers its own SESSION STARTED with a new server-derived Session ID if it is a new chat → successor verifies HANDOFF and full resource state, posts a fresh claim citing the HANDOFF and predecessor claim, and passes §3.8 → work continues on the transferred resources. A different session cannot reuse the HANDOFF.

#### Destination and authority decision table

| Prompt destination | Session ID behavior | Required authority | First permitted write |
|---|---|---|---|
| Original Worker chat — RESUME_EXISTING_SESSION | Retain exact existing Session ID; no new SESSION STARTED | Existing exact-session authorization plus existing valid claim, or one fresh eligible claim after authorization; §3.8 VALID | Only the claim required by the existing state; otherwise the first task edit after VALID |
| New chat — REPLACE_UNAVAILABLE_SESSION, active predecessor | Register a new server-derived Session ID; never reuse predecessor ID | Exact HANDOFF or separate Maintainer authorization naming predecessor claim and successor SESSION STARTED/resources; §3.8 VALID | Successor claim after transfer authority; task edit only after VALID |
| New chat — REPLACE_UNAVAILABLE_SESSION, expired predecessor with open resources | Register a new server-derived Session ID | Expiry frees only session slot; exact HANDOFF or Maintainer resource-transfer authorization still required; §3.8 VALID | Successor claim after resource transfer authority; task edit only after VALID |
| New chat — named-successor HANDOFF | Register a new server-derived Session ID | Valid HANDOFF naming this exact successor; §3.8 VALID | Successor claim citing HANDOFF; task edit only after VALID |

Do not add a separate Worker ACK, SESSION ROUTED, routine SESSION STATUS: ACTIVE, duplicate claim, or extra authorization when the applicable path already has verified evidence. A Coordinator's next checkpoint may record `WORKER_ACTIVE` only after the exact claim and VALID entry note have been read back. If any required fact is unknown, record WAITING/BLOCKED and preserve the existing ownership state.

### 6.2 Worker-slot capacity accounting

The project's `max_parallel_workers` limits concurrent Worker task assignments, not the number of non-terminal chat/session records.

Count one Worker slot as occupied when either:
- the session has a valid, unreleased Worker task claim (regardless of whether its latest session status is ACTIVE, IDLE, WAITING or BLOCKED); or
- the session has an explicit, concrete Worker task assignment and its latest non-terminal status is ACTIVE, WAITING or BLOCKED while it is completing the claim/readiness transition.

A Worker session whose latest status is IDLE, with no task assignment and no Worker task claim, consumes **no Worker slot**. It may remain non-terminal and may later resume in the same chat; the Coordinator must not close it, rewrite its status, or claim that the session itself has ended merely to recover capacity.

IDLE never releases an existing task/Issue/PR/branch claim. If an IDLE session still has a valid Worker task claim, that claim continues to occupy its task and Worker slot until valid HANDOFF, release, expiry or supersession. Worker-lease expiry releases the slot but does not free the underlying Issue, PR, branch or path.

Build capacity from the latest valid event per Session ID together with the complete Worker-claim ledger. Do not count every non-terminal Worker-routed session as an occupied slot. If a concrete task assignment or claim cannot be classified, reserve that session's slot and fail closed for that slot; do not alter its status or ownership. Record the counted sessions, exact claim IDs, task references and the resulting `occupied/max_parallel_workers` value in the checkpoint.

## 7. Session registry and event contract

The project-configured ledger is an append-only session registry and coordination journal, not a second task tracker. Task-specific claims/progress/closeouts remain on the canonical task Issue/PR.

Required session event prefixes are configured by the project profile. The generic lifecycle meanings are:

- `SESSION STARTED`: register the chat.
- `SESSION ROUTED`: record role/routing result.
- `SESSION STATUS`: record ACTIVE, IDLE, WAITING or BLOCKED.
- `SESSION HEARTBEAT`: session telemetry only; never renews ownership.
- `SESSION HANDOFF`: terminal session transfer with exact successor/resource accounting.
- `SESSION CLOSED`: terminal session closure with explicit ownership accounting.

Every fully registered event carries the same Project ID and Session ID. For a v3 manual Worker dispatch, the exact Dispatch ID and Dispatch acknowledgement: ACCEPTED are fields of the one SESSION STARTED event; do not create a separate Worker ACK event. The session event is a receipt only. For write-capable work, the independently verified Maintainer authorization grants scope and the fresh claim activates the authorized ownership. For a strictly read-only audit, the Coordinator-issued Dispatch grants only the dedicated audit scope under §3.8.1; the fresh audit claim reserves that scope without changing canonical task or implementation ownership. The only temporary exception is the initial `SESSION STARTED` bootstrap record in §1.1: it begins with `PENDING_SERVER_ID` / `PENDING_SERVER_TIMESTAMP`, is stamped in place, and MUST be fully verified before `SESSION ROUTED` or any claim. An unresolved placeholder is invalid and grants no routing or ownership authority. Use raw GitHub server `created_at` for timestamp evidence. Session events do not declare or imply ownership lease expiry.

A Worker routed while Dispatch is PAUSED records IDLE. Explicit Coordinator recovery blocked by an active predecessor lease records non-terminal WAITING, never Worker/IDLE/CLOSED. The Coordinator inventories latest state per Session ID and reconciles every ACTIVE/WAITING resource claim against live Issues, PRs, branches and exact-head checks. Session heartbeat is never evidence of task progress.


A task-level `MAINTAINER AUTHORIZATION` is recorded on the canonical task Issue/PR, not on the Coordinator ledger as a Coordinator/session lease event. Event recognition MUST remain separate: `coordination.event_prefixes` contains only Coordinator/session/ledger lifecycle events and MUST NOT contain `MAINTAINER AUTHORIZATION`; the task-authority prefix is registered separately under `work_tracking.task_authorization.event_prefixes`. The event is an independent authority record, not a session event or claim; its authenticity, scope, predecessor/successor identity, timestamp ordering and required follow-on claim are governed by §3.7.

## 8. Project profile and provider adapter

Resolve `PROJECT_REF` to exactly one anchor project and read its profile from the default branch before routing. Validate the schema/protocol versions, project identity, repository scope, instruction paths, tracker/ledger adapters and verification policy. Load the configured root instructions, workflow, roles, durable decisions and task prerequisites. Never infer a project from chat history or silently include adjacent repositories.

The project profile is the source for:
- project ID, anchor repository and repository scope;
- root instructions, workflow, roles and local adapter paths;
- tracker and coordination-ledger provider/location;
- lease duration, heartbeat interval and worker concurrency;
- task priority/readiness policy;
- exact-revision verification gates; and
- release, production and destructive-operation boundaries.

A provider adapter must support the operations needed for the requested work: listing/paginating tasks, reading bodies/comments, recording claims and handoffs, enumerating active PRs/branches and changed paths, inspecting revisions, and reading exact-revision CI. If a profile, ledger or required provider operation is missing, malformed, inaccessible or ambiguous, remain read-only for the affected operation. Do not guess.

Authority order is accepted repository policy/decisions → live tracker/repository objects → latest valid checkpoint as a navigation hint → chat context. The ledger is not a manually maintained copy of the complete queue; detailed task state remains in canonical Issues/PRs and repository objects.

## 9. Task cards and bounded execution

A task card defines one bounded outcome:

```text
PROJECT_REF: <canonical project reference>
TASK CARD
Role: <role from project role catalog>
Task: <canonical task reference, including repository>
Objective: <one bounded outcome>
Acceptance: <observable criteria>
Expected paths/components: <scope>
Dependencies: <project-local references>
Do not touch: <active ownership boundaries>
Verification: <profile gates and exact commands/checks>
Branch/workspace: <reuse or create under ownership policy>
Timebox: <configured lease window or smaller>
```

A Worker owns one active task at a time. Progress must identify completed acceptance items, changed paths, exact SHA, checks actually run, remaining work, blockers and next action. A commit, PR, heartbeat or green check alone is not task progress.

## 9.1 Execution-environment discovery and verification fallback — mandatory

A Worker MUST select a viable execution path before declaring a task blocked. The absence of a local checkout, local build tool, package manager, runtime, network route or local test environment is not by itself a task blocker. The Worker must inspect the repository's configured CI workflows and available GitHub-backed editing/commit capabilities before deciding that implementation or verification is impossible.

**Required environment preflight (before any environment-based BLOCKED outcome):**

1. Identify the change type and required verification gates from the project profile, task card, repository instructions and affected paths.
2. Inspect the repository for active workflows, their triggers/path filters, required toolchain setup, test/build commands, artifacts and manual dispatch support. Read the actual workflow on the target base revision; do not infer capability from its filename or a prior run.
3. Identify available execution capabilities in this session: local checkout/edit/build, GitHub-backed file edit/commit, Codespaces or another configured workspace, and CI workflow dispatch. Record FACT versus UNKNOWN; never assume a capability exists.
4. Select the least risky supported path that can produce reviewable source changes and exact-revision evidence. A supported GitHub-backed edit/commit path plus PR-triggered GitHub Actions is a valid implementation/verification route even when local Maven/build tools or network access are unavailable.
5. Before creating a branch or writing, complete all ordinary ownership, authorization, scope and collision checks. Environment fallback does not bypass any authority or resource-ownership gate.

**Execution-path decision:**

- Prefer local edit/build/test when the environment is available and the local result is useful; do not require local execution when repository CI is the authoritative reproducible gate.
- If local execution is unavailable, inspect and use a supported remote editing/commit path and the repository's configured CI. Create one task branch, make coherent commits, open one PR and verify the exact PR HEAD through the applicable workflow(s).
- If the PR trigger does not run, inspect why (path filters, branch filters, workflow state, permissions or event configuration). Use `workflow_dispatch` only when the workflow explicitly supports it and the available integration can invoke it. Do not claim that a workflow ran merely because it exists or was dispatched.
- A workflow's green result is valid only for the exact current PR HEAD and only for the gates it actually executes. A changed HEAD invalidates prior exact-head evidence. Classify each required gate as PASS, FAIL, PENDING, SKIPPED, NOT_APPLICABLE or UNAVAILABLE; explain any required gate not covered by the workflow.
- Never weaken, skip or silently substitute a configured required gate. A narrower workflow result is not proof of the full reactor, coverage, security, compatibility or release gate.
- If the session has no supported source-edit/commit capability, stop before claiming implementation is complete. Report the exact missing operation (for example, repository contents write permission or branch/PR creation), what was inspected, which remote/local alternatives were available or unavailable, and the smallest actionable unblock. Do not mislabel missing local Maven, local checkout, DNS or an unavailable local network as the root blocker when a verified remote path exists.
- If source changes can be made but no configured or accessible CI path can verify them, preserve the PR as unmerged and report the exact missing check/permission. Do not claim tests passed. Continue any independent safe work that does not depend on the missing gate.

**Mandatory blocker evidence:** Before recording BLOCKED for environment/tooling, the Worker must include (a) the exact required operation, (b) attempted capability and observed error/result, (c) repository workflow(s) inspected and their actual capabilities, (d) alternative paths considered and why each is unavailable, (e) exact missing permission/tool/integration, and (f) smallest next action and responsible owner. A generic statement such as “cannot clone”, “Maven unavailable”, “DNS failed” or “tests cannot run locally” is insufficient.

The Coordinator's pre-edit and closeout validation must verify that this environment discovery was completed whenever the Worker cites an environment/tooling blocker. A closeout marked BLOCKED without this evidence is incomplete and must be returned for correction; it must not be accepted as a terminal task blocker.

## 10. Project switch and closeout

Before ending a session, publish HANDOFF or CLOSED. HANDOFF names the exact successor or explicitly releases the resource as UNASSIGNED where allowed. CLOSED requires terminal session accounting and no unrecorded owned resource. An expired lease is not a HANDOFF. Preserve unmerged branches and open PRs until valid transfer, verified merge or explicit closure.

When switching projects, stop new work in the old project, reconcile/handoff old ownership, then load the new project's profile and create a new project-scoped Session ID.

## 11. Fail-closed scenarios

| Scenario | Required outcome |
|---|---|
| Effective lease is active | Without valid HANDOFF or independent Maintainer authorization naming the exact claim, explicit Coordinator recovery is WAITING and no replacement claim is allowed; with valid authority, only the authorized/named successor may claim after full read-back. |
| Effective lease has expired | Fresh claim may be attempted after complete ledger read and successor check. |
| Earlier invalid claim exists | Report it; exclude it from ownership; do not let it block election. |
| Concurrent eligible claims | Raw `created_at` earliest wins; equal time uses lower numeric comment ID; unknown ordering blocks all writes. |
| Late heartbeat | Invalid for renewal; lease remains expired. |
| HANDOFF names this successor | Only the named Session ID may claim. |
| HANDOFF says UNASSIGNED | Election is permitted after checking for later valid claims. |
| Worker lease expired with open PR | Session slot is free; task/PR/branch remain occupied until explicit transfer or closure. |
| Raw timestamp unavailable | Fetch raw metadata; if still unavailable, fail closed. |
| Ownership chain ambiguous | No claim, dispatch, branch edit, merge or ownership-changing write. |

## 12. Auditability and source-of-truth rules

Distinguish FACT, INFERENCE, PROPOSAL and UNKNOWN. Do not claim tests/checks passed unless the configured tool reports success on the exact current revision. Do not invent approvals, ownership, timestamps, CI results or capabilities. Repository state, tracker records, raw server timestamps and exact-head checks outrank chat summaries or model memory.

The protocol is generic. Local workflow, memory and session-start documents must link here and contain only project-specific adapter values, task-selection policy, commands, role boundaries and operator procedures.

## 13. Standard v3 terminal Worker event

Use one terminal event on the canonical task Issue/PR. The event is either a successful WORKER HANDOFF or a WORKER CLOSEOUT; do not publish both for the same terminal transition.

```text
WORKER HANDOFF

Project / Task: <project and canonical Issue>
Session ID: <exact Worker Session ID>
Dispatch ID: <exact Dispatch ID>
Task claim: <exact claim comment ID; raw timestamp and lease>
Maintainer authorization: <exact authorization comment ID>
Outcome: HANDOFF
Transferred to Session ID: <exact Coordinator Session ID>
PR: #<number> — OPEN, UNMERGED
Branch: <exact branch>
Final HEAD: <full SHA; must equal live PR and branch head>
Base: <default branch @ full SHA>
Changed paths: <complete authorized path list>
Pre-edit validation: VALID — <evidence comment/link>
Closeout validation: VALID — <evidence and exact-head check links>
CI: <each applicable check, run ID, exact SHA and result>
Open risks / blockers: <explicit list or NONE>
Next Coordinator action: <one concrete action>
Merge authority: NONE
Issue closure authority: NONE
```

A HANDOFF transfers only the named task/PR/branch/path resources to the named successor. It does not renew or transfer the project-wide Coordinator lease. If the task is complete but resources remain open for review, use Outcome: HANDOFF, not DONE. Preserve the PR and Issue open unless a separate authorized Coordinator/Maintainer action closes them.

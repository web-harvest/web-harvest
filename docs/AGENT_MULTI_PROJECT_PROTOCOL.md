# Multi-Project Agent Coordination Protocol

**Protocol version:** 3  
**Purpose:** The single normative source for project-neutral agent session lifecycle, ownership, routing, recovery, dispatch, handoff and closeout.  
**Project adapter:** The selected project's profile and local operating documents supply only repository/provider-specific values and procedures.

This document is the sole normative state machine and authority contract. Project-specific documents MUST link here rather than restate or redefine lifecycle, claim eligibility, lease validity, recovery, validation or ownership-transfer rules. If a local adapter conflicts with this document, this document wins; the adapter must be corrected.

## v2 → v3 migration

Protocol v3 defines two bounded Worker paths. A write-capable task uses SESSION STARTED, a valid direct or standing-derived Maintainer authorization, a fresh TASK CLAIM, and terminal WORKER HANDOFF/WORKER CLOSEOUT. A strictly read-only audit uses SESSION STARTED, a valid Coordinator-issued READ-ONLY DISPATCH, a fresh TASK CLAIM, and terminal WORKER HANDOFF/WORKER CLOSEOUT; it does not require a separate Maintainer authorization. Both paths use one consolidated entry validator and one closeout validator. `WORKER BLOCKED` is non-terminal; `STALLED` is a Coordinator supervision classification and grants no transfer authority. No separate Worker ACK, ROUTED, ACTIVE or routine STATUS event is required.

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
3. Derive the canonical Session ID from the server-issued dispatch when the chat accepts a Task Card: `<project.id>:session:dispatch:<Dispatch ID>` (WebHarvest: `web-harvest:session:dispatch:<Dispatch ID>`). For a new session without a Dispatch ID, use `<project.id>:session:gh-comment:<comment-id>` (WebHarvest: `web-harvest:session:gh-comment:<raw SESSION STARTED comment ID>`). The Dispatch ID or GitHub comment ID is the server-issued identity seed; never invent a timestamp/random identifier. Existing verified Session IDs remain valid.
4. Edit the same `SESSION STARTED` comment, replacing the placeholders with the derived Session ID and the exact raw `created_at` UTC timestamp. Fetch the comment again and verify its ID, project/repository, author, unchanged raw `created_at`, Session ID and declared start time.
5. Only after this read-back may the session validate the applicable authority path and attempt a claim. For write-capable work this includes the applicable direct or standing-derived Maintainer authorization; for a qualifying read-only audit it includes the valid Coordinator-issued Dispatch under §6.1 and §3.8.1. A successful manual Worker does not need separate SESSION ROUTED, SESSION STATUS: ACTIVE or ACK events; the Coordinator derives ACTIVE from the verified start/dispatch receipt, applicable authority, claim and matching validator. Use the same Session ID for every later event in this chat.
6. A continuation in the same chat reuses the already verified Session ID and MUST NOT create another `SESSION STARTED` event. A replacement/new chat creates its own event and therefore a different Session ID; it never reuses or impersonates the predecessor.

If the ledger cannot be written, the comment ID or raw timestamp cannot be read, or the same comment cannot be updated and verified, remain read-only for identity- or ownership-dependent operations and report the exact missing capability. Do not fall back to a timestamp-shaped or model-invented Session ID.

Existing sessions with previously registered Session IDs remain valid; this rule applies when bootstrapping new chats and does not rewrite historical events.

## 2. The two independent state machines

Session lifecycle and resource ownership are separate state machines. Neither state is evidence of the other.

### 2.1 Session lifecycle

```text
STARTED → ACTIVE | IDLE | WAITING | BLOCKED
                    ↕ status updates while the session remains open
               HANDOFF | CLOSED
```

- **STARTED** registers the chat before extended inspection. It does not claim a task or lease.
- **ROUTED (legacy v2 only)** records a historical role/routing decision. It is not a state transition in v3. Existing v2 records remain readable, but new v3 sessions MUST NOT emit or require a `SESSION ROUTED` event.
- **ACTIVE** is a Coordinator-derived classification that the session is working within its authorized scope. For a dispatched Worker, derive it only after the exact `SESSION STARTED` / dispatch receipt is verified, applicable authority is valid, the fresh eligible task claim is verified, and the matching §3.8 or §3.8.1 entry validator returns VALID. It is not a Worker-published event and does not by itself prove a resource lease exists.
- **IDLE** means no task is currently being worked. It does not release, transfer or abandon an existing Issue, PR or branch.
- **WAITING** is non-terminal. For explicit Coordinator recovery blocked by an active predecessor lease, use the exact status `WAITING_FOR_COORDINATOR_LEASE`. Keep the same chat/session open.
- **BLOCKED** records a concrete blocker, its evidence, the unblock owner and next action.
- **HANDOFF** ends the current session by explicitly transferring its remaining work/ownership to a named successor or releasing it for election where permitted.
- **CLOSED** ends the session only after explicitly accounting for every resource it owned: released, transferred, expired, superseded, or retained as occupied work with its exact Issue/PR/branch/HEAD and next owner/action recorded.

A session may remain ACTIVE, IDLE, WAITING or BLOCKED while it is open. In v3, ACTIVE is derived by the Coordinator rather than published as a routine Worker status event. Publish `SESSION STATUS` only when a material WAITING or BLOCKED condition needs a durable session-ledger record. HANDOFF and CLOSED are terminal lifecycle events. A session must not disappear silently.

**Session telemetry is not ownership:**
- SESSION HEARTBEAT records session liveness/progress only; it never renews a Coordinator or Worker ownership lease.
- An ACTIVE session classification does not prove a valid claim or lease.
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
- **RELEASED:** the exact effective claim was explicitly closed by a valid terminal HANDOFF or DONE CLOSEOUT. CLAIM WITHDRAWN applies only to an invalid/losing claim; it cannot release the effective owner's claim.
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

1. No previous effective claim exists for the exact scope, and no existing Issue/PR/unique branch in that scope is already occupied by an untransferred owner. If existing work is present, the takeover rules in §5.2 apply. Exception: the exact recorded predecessor Session ID may reacquire its own expired claim under §5.2 after a full read-back, provided no valid transfer or successor authorization has named another session.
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

**Downstream-event barrier:** a claim is not verified merely because its comment was posted or because its body contains plausible timestamps. Until all five steps pass and the claim is confirmed as the effective eligible owner, it is `PENDING/INVALID` for operational purposes. Do not create a Task Card/Dispatch, issue a derived Coordinator authorization, publish an `OPEN` checkpoint, start a Worker, or perform any action that relies on that claim. A Task Card or authorization must reference the verified claim comment ID; it must never copy or restate the claim's `Claimed at` or `Lease until` values as independent evidence. If verification fails, preserve the original event, publish the applicable invalid-claim report, and follow the normal fresh-claim/expiry/handoff rules. Never repair it by editing its historical timestamp or by creating dependent records first.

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
Task: Issue #123 — bounded audit-only inventory
Dispatch ID: 456789
Task Card: Issue #99 comment #456789
Predecessor task owner: NONE
Predecessor claim: NONE
Coordinator session: example:session:gh-comment:111 (coordination only)
Successor Worker Session ID: example:session:gh-comment:222
Current base SHA: aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
Authorized scope: audit-only evidence inventory; no source edits
PR: NONE
Branch: NONE
Paths currently owned: NONE; no path write authority
Merge authority: NONE
Authorization timestamp: PENDING_SERVER_TIMESTAMP
Status: AUTHORIZED_PENDING_TIMESTAMP_VERIFICATION
```

After the raw GitHub comment is read and the same comment is updated/read back, the authorization timestamp is replaced with its exact raw `created_at`. Only then may the named Worker post a separate claim with its own pending timestamp and lease, verify that claim, and begin the authorized audit. An audit-only task may complete with `PR: NONE` and `Branch: NONE`; no resource should be invented to make the transfer appear complete.

### 3.7.1 Durable authorization and Coordinator path-only amendments

A verified MAINTAINER AUTHORIZATION remains effective for the exact named Worker Session and task until that assignment is completed, explicitly revoked, superseded by a valid transfer, or invalidated by a material scope/ownership change. Do not request or publish a duplicate authorization merely because the Worker publishes its plan later, repeats an inspection, opens its first claim, or resumes the same registered session.

The pre-edit plan is an implementation checkpoint, not a second approval gate. It may be published before or alongside the fresh TASK CLAIM, but it does not replace the claim or the consolidated §3.8 validator. Once the existing authorization is verified, the Worker MUST:
1. Publish its fresh eligible TASK CLAIM and complete the one consolidated §3.8 pre-edit validation.
2. If the proposed implementation and all changed paths fit the existing authorization, proceed directly to implementation after VALID. Do not wait for a separate plan approval, Coordinator acknowledgment, or user turn.
3. If a necessary path is missing from the allowlist, do not edit that path. Send the exact path delta and reason to the Coordinator. The Coordinator, not the user, owns resolving the mismatch.

**Task Scope versus Write Scope:** Task Scope is the authorized objective, acceptance criteria, constraints and exclusions; it defines *what outcome* the Worker must deliver. Write Scope is the explicit repository path/resource allowlist; it defines *where the Worker may write* to deliver that outcome. A path-only amendment under this section may adjust Write Scope only. It MUST NOT change the Task Scope, add acceptance objectives, introduce a new dependency/repository or relax an exclusion. If implementation evidence shows that the objective or acceptance criteria themselves must change, stop that part of the work and obtain a new independently authenticated Maintainer authorization. A necessary path addition that preserves the exact Task Scope is handled by the Coordinator path-only amendment; it is not a reason to return an otherwise valid task to the Maintainer.

**Coordinator path-only amendment:** Under an already valid authorization and the project's standing single-account operating policy, the Coordinator MAY publish a narrow PATH-ONLY AMENDMENT without another Maintainer authorization or user approval, but only when all of the following hold:
- the exact Worker Session, Dispatch, canonical task, branch/PR boundary and task objective remain unchanged;
- each added path is demonstrably necessary to complete the same bounded objective and is supported by repository-wide tree/call-site/collision inspection;
- the amendment does not add a new repository, branch, PR, dependency/POM change, workflow/secret/settings/billing/credential/production/destructive action, release/deployment, security-sensitive scope, or any action prohibited by the original authorization;
- no other active owner or PR controls the added path; and
- the Coordinator records the original authorization ID, Worker plan/checkpoint ID, exact added/removed paths, rationale, base SHA, and unchanged restrictions in an append-only task comment, then reads it back.

The amendment changes only the path allowlist. It does not create a new task claim, renew a lease, change the authorized objective, or grant merge/Issue-closure authority. The original authorization and amendment must both be cited by the Worker in its §3.8 validation and terminal handoff.

If any proposed change exceeds these path-only conditions, the Coordinator must keep the Worker within the original allowlist and obtain a new independently authenticated Maintainer authorization before the expanded work. Never disguise a material scope expansion as a path-only amendment.

**No repeated approval loop:** The Coordinator MUST NOT send a valid in-scope plan back for another approval. It either (a) records "PLAN ACCEPTED — NO AMENDMENT REQUIRED", after which the Worker proceeds, or (b) publishes the bounded path-only amendment above, after which the Worker proceeds. A genuine authority, ownership, collision, compatibility or safety failure remains a blocker and must identify the exact failed condition; vague requests to "wait for approval" are not valid blocker reports.

### 3.7.2 Standing Maintainer authorization — SIMPLIFIED_SINGLE_ACCOUNT

A project may record one durable `STANDING MAINTAINER AUTHORIZATION — SIMPLIFIED_SINGLE_ACCOUNT` on its configured coordination ledger. It must be authored by a raw GitHub identity independently verified as repository `admin` or `maintain` (or by the exact configured maintainer allowlist only when the provider cannot expose collaborator permission). The Coordinator MUST read back the raw comment ID, `user.login`, `created_at`, repository permission and full authorization body. A returned permission below `admin`/`maintain` invalidates the grant; an allowlist never overrides a returned lower permission.

The standing authorization may delegate to the currently valid Coordinator the ability to issue exact-session, exact-dispatch Worker authorizations for bounded routine tasks in that repository without a new Maintainer comment or user turn for each task. It is not itself a Worker task claim or a blanket permission to edit arbitrary paths. It is effective only when its body explicitly grants this delegation, and only within its recorded exclusions and conditions.

For each write-capable Worker dispatch derived from the standing grant, the Coordinator MUST:
1. Verify its own current Coordinator claim, monotonic generation and exact fencing token under §4.2; inspect the live canonical task, open PRs, branches, path ownership/collisions and current base.
2. Ensure the Task Card states one concrete objective, acceptance criteria, exact repository, exact allowed paths, explicit exclusions and the intended branch/PR boundary.
3. After the exact Worker SESSION STARTED event has been read back, publish a separate `COORDINATOR AUTHORIZATION (DERIVED FROM STANDING MAINTAINER AUTHORIZATION)` on the canonical task Issue/PR. The exact Worker Session ID is mechanically derived from the immutable Dispatch ID under §1.1. It MUST cite the standing authorization comment ID, raw author and permission evidence; exact Coordinator Session ID, Coordinator generation and exact Coordinator claim comment ID/fencing token; exact Worker Session ID; Dispatch ID; Task Card; task; predecessor claim or NONE; base SHA; branch/PR state; allowed paths; exclusions; and unchanged objective. If a governing standing grant explicitly permits pre-registration authorization, the Coordinator may prepare it earlier; otherwise the grant's stricter ordering MUST be followed.
4. Read back the derived authorization's raw comment ID, `user.login` and `created_at`. Its author MUST be the currently valid Coordinator Session identity, and the cited Coordinator claim/generation token must have been valid and unexpired when the derived authorization was issued. The authorization MUST precede the Worker claim. SESSION STARTED and the derived authorization must both precede the Worker claim; their relative order is governed by the standing grant/direct authorization.
5. Revalidate that the standing grant has not been revoked or narrowed by a later Maintainer event. If revoked, expired by an explicit condition in its own body, or outside its scope, do not issue or rely on a derived authorization.

The Worker accepts either (a) a direct MAINTAINER AUTHORIZATION that passes §3.7, or (b) a Coordinator-derived authorization that passes every condition above and references a verified standing grant. Under path (b), §3.8 validates the standing grant's Maintainer author/permission and the derived event's Coordinator identity/claim/generation token; it MUST NOT require the Coordinator itself to have Maintainer permission. The exact derived authorization remains mandatory for each new Worker Session/Dispatch, but it is issued by the Coordinator without a user approval loop.

This delegation never permits scope expansion beyond the Task Card/standing grant, overriding a returned lower permission, bypassing §3.8, ignoring a collision, or any action excluded by the standing grant. A material scope change, new repository, prohibited action, ambiguous ownership, or absent/invalid standing grant requires a new direct Maintainer authorization. The Maintainer may revoke or narrow the standing grant at any time with a later explicit event. Do not treat silence, chat history or the single-account merge policy as a standing authorization unless this durable event exists and passes verification.

### 3.7.3 Coordinator lease versus authorized task lifetime

The Coordinator lease is a renewable coordination lease, not a Worker execution lease and not an expiry time for task authority.

- The Coordinator lease governs the Coordinator's authority to create **new** Dispatches, issue **new** derived authorizations, make new coordination decisions, approve path-only amendments under §3.7.1, and perform project-wide ownership operations.
- A write-capable Dispatch and its exact-session derived authorization are durable for the named Worker Session and bounded Task Card once both have been issued while the Coordinator claim was valid. The Worker Session ID is the deterministic ID derived from that Dispatch ID under §1.1. The Coordinator MUST follow the ordering required by the governing standing grant/direct authorization when issuing the derived authorization. A later expiry, renewal failure or same-session reacquisition of the Coordinator lease does not suspend, shorten or invalidate that already-issued authority.
- A strictly read-only Dispatch issued under a valid Coordinator claim remains valid for its exact audit scope under §3.8.1 after that Coordinator claim expires. It does not become write authority.
- After the Worker has a valid task claim and the applicable entry validator returns VALID, execution continuity is governed by the Worker task claim and its own lease. The Worker continues the authorized scope, records evidence-bearing progress and renews only its own claim under §§3.4–3.5. It MUST NOT wait for the Coordinator to renew its project lease, publish a routine acknowledgement, repeat authorization, or re-approve already authorized work.
- If the Worker task lease expires, the same exact Worker Session may reacquire under §5.2 without a new Dispatch or authorization, provided the original authority remains effective and no valid successor, revocation or material scope/ownership change exists. A different Session ID still requires the explicit transfer/takeover path in §§3.2, 3.7 and 5.2.
- Coordinator lease expiry does not release or transfer a Worker-owned Issue, PR, branch or path. It does not authorize a replacement Coordinator or Worker to seize those resources.
- A Worker may continue all work inside its existing allowlist while the Coordinator lease is expired. If a necessary action exceeds that scope or requires a new Coordinator-only decision, the Worker pauses only that delta, preserves its current resources, and continues independent authorized acceptance items. The Coordinator must reacquire a valid project lease before issuing a path-only amendment or other new coordination authority.

A previously issued authorization is suspended only by an explicit Maintainer revocation/narrowing that applies to it, a valid superseding transfer, or a material change that makes its exact task/resource boundary no longer safe or true. Mere Coordinator lease expiry, silence, a missed checkpoint, or the Worker starting after the Coordinator's lease has expired is not revocation.

### 3.8 Consolidated validation — mandatory

Protocol v3 uses exactly one authoritative entry validation and one closeout validation per Worker assignment. Write-capable assignments use the pre-edit validator below; strictly read-only audits use the audit-entry validator in §3.8.1. Do not require a Maintainer authorization or run the write-capable pre-edit checklist for a read-only audit. Do not repeat the same full checklist after each event. Fetch the raw timestamp/author/permission evidence needed for the applicable authority path, then perform one complete ownership-thread + live-resource read-back at each gate.

**Pre-edit validator** — run after the fresh claim has been timestamp-stamped and read back, before any file edit. Check all of the following in one pass:

1. **Identity and dispatch:** exact Project, Task, Task Card, Dispatch ID and Session ID agree across the task card, SESSION STARTED, authorization and claim; the start event contains Dispatch acknowledgement: ACCEPTED.
2. **Raw event evidence:** raw GitHub created_at, numeric comment ID and raw user.login are fetched for the start, authorization, claim and relevant predecessor/handoff/Coordinator claim. No unresolved pending timestamp or model/local timestamp is accepted.
3. **Authorization authenticity:** for a direct grant, its raw author has independently verified repository permission admin or maintain. For a derived grant, independently verify the cited standing authorization's raw author and permission, then verify the derived comment's raw author is the currently valid Coordinator Session and its claim was valid/unexpired at issuance. Use the exact configured Maintainer allowlist only if collaborator permission is unavailable, never to override a returned lower permission. The direct/derived authorization chain names this exact successor, Dispatch, task, predecessor and resources.
4. **Ordering and lease arithmetic:** the derived authorization (when required) and SESSION STARTED both precede the fresh claim. Their relative order MUST follow the governing standing grant/direct authorization. The claim raw time is later than both; lease expiry equals claim raw created_at plus configured Worker lease. Validate the Coordinator claim as effective and unexpired when the Dispatch/derived authorization was issued, not as a lease that must remain active during Worker execution. The predecessor HANDOFF and Coordinator lease are separately validated; a Coordinator claim is never treated as a Worker task claim.
5. **Ownership chain:** predecessor Session ID and task-level authority match the task thread. Normally cite the effective predecessor task claim; if a Coordinator received the resources through a valid HANDOFF and has no task-scoped claim, validate that exact HANDOFF and the released historical Worker claim instead. Never substitute the Coordinator project lease for a task claim or reuse a released historical claim. The complete task thread contains no later valid competing claim, HANDOFF, withdrawal or conflicting transfer. Preserve invalid/historical events without rewriting them.
6. **Live resources:** canonical Issue is open; PR state, merge state, branch ref, exact HEAD and live base SHA match the authorization and claim; branch ref equals PR head SHA; base ref equals the configured default branch's live SHA.
7. **Scope and collision:** changed paths and intended writes are within the authorized allowlist; no conflicting open PR or other owner controls those paths/resources; all prohibited actions remain excluded.
8. **Execution environment:** the Worker inspected the available local/remote editing and build capabilities and the repository's actual CI workflows before relying on an environment limitation. If an environment/tooling blocker is cited, the §9.1 mandatory evidence is present and a viable remote fallback was not overlooked.

Output exactly VALID or BLOCKED, followed by the concrete checks and evidence IDs/SHAs. Any failed, unknown or unavailable check means BLOCKED; do not edit or try to repair authority by inference. Record the compact result on the canonical task Issue/PR as one PRE-EDIT VALIDATION note. This note is evidence, not a claim or authority event.

**Closeout validator** — run once after the final commit and exact-head checks, immediately before the terminal HANDOFF or DONE CLOSEOUT. Check:

1. The effective claim and ownership chain remain valid; no conflicting transfer/claim appeared.
2. For write-capable work, final commit SHA is the live PR HEAD and branch ref; base SHA is current and recorded. For a read-only audit with no PR/branch, record the live audited base SHA and confirm no repository ref was changed.
3. For write-capable work, every changed source, test and documentation path is within the authorized allowlist; no out-of-scope paths or unauthorized workflow, secret, settings, billing, runtime or branch-protection changes are present. For a read-only audit, confirm there are no changed paths or repository writes.
4. If a PR exists, its description reflects actual scope, evidence, tests/checks actually run, exact HEAD/base, remaining acceptance and risks. For a read-only audit without a PR, the canonical Issue contains the complete evidence report and recommendation.
5. Every applicable CI check is classified against the exact final HEAD (success/failure/queued/in-progress/cancelled/skipped/unavailable); stale-head success is not accepted.
6. Open risks/blockers and next action are explicit; if a PR exists, it remains open/unmerged and the canonical Issue remains open unless separately authorized.
7. A HANDOFF names the exact successor Session ID or explicitly releases the resources as `UNASSIGNED — released for election` under §3.2(4), and includes the final/audited SHA, CI or audit evidence and transferred/released resources. A DONE CLOSEOUT is permitted only when no Coordinator action or task/PR/branch ownership transfer remains and the canonical Issue is already closed or a separate exact authorization permits the Worker to close it. Merge authority and Issue-closure authority are explicitly NONE unless separately authorized.
8. Any environment/tooling blocker satisfies §9.1, including inspected workflow capabilities and alternatives; an unverified local-only limitation is not sufficient evidence for a WORKER BLOCKED report.

Output VALID or BLOCKED with concrete failed checks. Use the closeout validator only for a terminal HANDOFF or DONE CLOSEOUT. If a genuine blocker prevents terminal closeout, publish a non-terminal WORKER BLOCKED record under §5.6, preserve the current ownership record/resources, state that the claim remains effective only until normal expiry, and identify the unblock owner and next action; do not pretend that ownership transferred. A VALID closeout is recorded in the single terminal WORKER HANDOFF/WORKER CLOSEOUT event.

### 3.8.1 Read-only audit entry validator — no separate Maintainer authorization

A Coordinator may issue a bounded read-only audit Dispatch under its valid, unexpired Coordinator claim. The Dispatch itself is the task authority for this limited path; it is not a MAINTAINER AUTHORIZATION and MUST NOT be reused to authorize implementation or repository mutation. Once issued, that exact Dispatch remains valid for its bounded audit scope after the Coordinator lease expires; the Coordinator lease is checked at Dispatch creation, not continuously during the Worker audit.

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
| `SESSION_MODE=audit` | Read-only; no canonical task/PR/branch ownership changes. A bounded audit may claim only its dedicated `READ_ONLY_AUDIT:<Dispatch ID>` scope under §3.8.1. |

An active Coordinator lease causes ordinary new auto sessions to be evaluated as Workers; it does not authorize implementation. A Worker needs an explicit task or a valid dispatch gate. If dispatch is PAUSED, stale, missing or invalid, the Worker is classified IDLE and does not claim a task or branch. The Coordinator derives this from live dispatch/ownership state; a routine `SESSION STATUS: IDLE` event is not required.

### 4.2 Coordinator lease election, forced takeover and fencing

The Coordinator lease is a project-wide coordination resource. It is independent of every Worker task, Issue, PR, branch, path and merge authority. A Coordinator takeover never transfers, cancels, suspends or supersedes Worker-owned resources.

Coordinator ownership can advance through a voluntary, valid Coordinator HANDOFF, or through one of two takeover paths when no valid HANDOFF already determines the successor:

1. **Expiry-based election** — the exact effective predecessor Coordinator lease has expired by the successor claim's raw GitHub `created_at`. No Maintainer takeover authorization is required.
2. **Maintainer-authorized forced takeover** — the lease may still be active, but a separate, independently authored Maintainer authorization names one exact predecessor claim and one exact successor Coordinator Session ID. The authorization must precede the successor claim.

A valid HANDOFF is a separate voluntary transfer/release path under §§2.2, 3.2 and 3.5; it is neither an expiry election nor a forced takeover. The HANDOFF rules below preserve its exact-successor and `UNASSIGNED — released for election` semantics. A Coordinator MUST NOT blend the two takeover paths, infer one from the other, or treat a generic “go ahead”, heartbeat, checkpoint, chat message, Task Card, Worker authorization or Coordinator claim as forced-takeover authority.

#### 4.2.1 Coordinator generation and fencing token

Every new v3 Coordinator claim MUST carry a project-wide, monotonically increasing integer `Coordinator generation`. The generation is advanced only by a successful new Coordinator claim; a heartbeat renews the same claim and never increments it.

- The first claim established under this fencing contract uses generation `1` and predecessor generation `0`.
- A valid historical effective Coordinator claim created before generation tracking is introduced is treated as the immutable legacy baseline generation `0`. Do not edit or retrofit historical comments.
- Every successful successor claim uses exactly `predecessor generation + 1`. Never skip, reuse, reset or decrement a generation.
- The effective fencing token is the pair `(Coordinator generation, exact Coordinator claim comment ID)`. The comment ID makes the token unique even when two competing candidates calculate the same next integer.
- A claim MUST explicitly record: predecessor Coordinator Session ID or `NONE`; exact predecessor Coordinator claim comment ID or `NONE`; predecessor generation; new Coordinator generation; takeover/transfer mode (`INITIAL_ELECTION`, `EXPIRY_ELECTION`, `MAINTAINER_FORCED_TAKEOVER`, `HANDOFF_SUCCESSION` or `HANDOFF_ELECTION`); exact authorization comment ID or `NONE`; exact HANDOFF comment ID or `NONE`; successor Session ID; and the verified successor `SESSION STARTED` comment ID.
- The ordinary claim fields and two-phase raw timestamp/lease rules in §§3.1–3.5 still apply. The generation does not make an otherwise ineligible claim valid.

Every Coordinator ownership-changing event and every project-level dispatch/group write MUST reference both the current generation and exact effective Coordinator claim ID. This includes Coordinator HEARTBEAT/lease-renewing PROGRESS, CHECKPOINT, HANDOFF, claim withdrawal, Task Card/Dispatch creation, derived Worker authorization, queue-state mutation and any action presented as an authoritative Coordinator decision. A heartbeat retains its referenced claim's generation; it cannot create a new generation.

Before each such write, the Coordinator MUST re-read the complete ledger and verify that its exact claim/token remains the effective owner. If a valid successor claim has advanced the generation, every later event from the predecessor generation is stale and non-authoritative, even if its author is the same GitHub account or its session resumes. A stale Coordinator MUST NOT renew/reclaim the lease, dispatch or authorize work, change queue state, publish an authoritative checkpoint, or mutate project-level coordination state. Preserve stale events as history; do not delete, edit, or reinterpret them. The current Coordinator records their rejection in its next evidence-bearing CHECKPOINT, citing exact stale event IDs.

A Coordinator claim cannot validate itself. Its generation and predecessor chain are accepted only after the claim's own §3.5 timestamp stamping, full ledger pagination/read-back and eligibility validation complete.

##### 4.2.1.1 Activation and legacy transition

This fencing contract activates when this protocol revision is adopted on the project's default branch. Opening or updating a Draft PR does not activate it early. Before activation, the then-current protocol governs; activation is forward-only and does not rewrite append-only history.

At activation, apply the following transition without invalidating previously authorized work:

1. **Legacy Coordinator owner:** the currently effective, valid Coordinator claim created before generation tracking is immutable and is treated as generation `0`, with fencing token `(0, exact effective claim comment ID)`. Do not edit the historical claim or retroactively add fields to it.
2. **Grandfathered task authority:** every pre-activation Task Card, Dispatch and derived Worker authorization that was valid under the protocol in force when issued remains valid only for its originally named exact Worker Session, task, allowed paths, exclusions and existing lifetime under §3.7.3. It is not retroactively invalidated, reissued or broadened. It does not authorize a new Worker Session, a new Dispatch, a new derived authorization or any scope change.
3. **New writes under the legacy owner:** from activation onward, every new Coordinator heartbeat/lease-renewing PROGRESS, checkpoint, HANDOFF, Dispatch, Task Card, derived Worker authorization and other project-level ownership/queue write MUST cite generation `0` and the exact effective legacy Coordinator claim comment ID. A pre-activation record is not rewritten merely to add this provenance.
4. **Legacy heartbeat:** after activation, the legacy Coordinator may renew only that same still-effective claim, and only by a heartbeat created before its then-current expiry. The heartbeat MUST explicitly cite generation `0` and the exact claim comment ID. It retains generation `0`; it cannot revive an expired/superseded claim, create generation `1`, or alter the historical claim.
5. **First successor:** the first successful successor claim after expiry, valid HANDOFF or valid Maintainer-forced takeover uses predecessor generation `0` and advances to generation `1`. Its claim and every subsequent new Coordinator record use the new token `(1, exact successor claim comment ID)`.

This transition is consistent with §3.7.3: expiry or reacquisition of the Coordinator lease does not suspend an already-issued, bounded Worker authority. It is also applied by §6.1: only new post-activation dispatch/authorization records require the generation and exact claim provenance; grandfathered records remain confined to their original lifetime and scope.

#### 4.2.2 Election, handoff succession and recovery

1. Register and verify the successor Coordinator's exact `SESSION STARTED` event under §1.1. Re-read the complete ledger, all applicable raw timestamps, the effective predecessor claim, its latest valid heartbeat/lease-renewing PROGRESS, effective expiry, generation and any later HANDOFF, withdrawal, authorization or competing claim.
2. Resolve a valid HANDOFF before considering lease expiry or forced takeover:
   - If the effective Coordinator HANDOFF names this exact successor Session ID, use `HANDOFF_SUCCESSION`, cite the exact HANDOFF comment ID, and claim under §3.2(3). Only that named session may claim.
   - If it says `UNASSIGNED — released for election`, use `HANDOFF_ELECTION`, cite the exact HANDOFF comment ID, and claim only after a full ledger read confirms no later valid claim exists (§3.2(4)). The successor need not wait for the former lease expiry because the owner explicitly released it.
   - If it names another successor, do not claim on that session's behalf. Follow that successor's chain.
   - A HANDOFF never authorizes Worker task/PR/branch transfer unless it separately and validly names those resources under the Worker transfer rules.
3. If no valid HANDOFF determines the successor and no effective predecessor exists, use `INITIAL_ELECTION`, predecessor Session/claim `NONE`, predecessor generation `0`, and generation `1`.
4. If no valid HANDOFF determines the successor and a predecessor exists:
   - If the predecessor lease is still active, the successor MUST remain `WAITING_FOR_COORDINATOR_LEASE` unless a valid forced-takeover authorization under §4.2.3 names this exact successor and predecessor claim. With that authorization, use `MAINTAINER_FORCED_TAKEOVER`, cite the authorization and predecessor claim, and ensure the authorization's raw `created_at` is strictly earlier than the successor claim's raw `created_at`.
   - If the predecessor lease has expired by the successor claim's raw `created_at`, use `EXPIRY_ELECTION`, name the exact predecessor Session ID and claim comment ID, and set the new generation to predecessor generation + 1. A claim created even one instant before expiry is invalid; later expiry cannot repair it.
5. For every mode, post the successor claim with pending timestamps and all required predecessor/generation/mode/authorization/HANDOFF fields; stamp the same comment using §3.5; then paginate and re-read the complete ledger. The candidate is effective only if no earlier eligible successor, HANDOFF, withdrawal, conflicting authorization or competing claim changes the ownership chain.
6. Only after the claim is verified may the successor publish authoritative checkpoints, Dispatches, derived Worker authorizations or other project-level writes. Every such record cites the generation and exact claim ID.

If the predecessor lease is still active and there is no valid forced-takeover authorization under §4.2.3 or valid HANDOFF, the successor remains `WAITING_FOR_COORDINATOR_LEASE` under §2.1. It MUST NOT claim, dispatch, publish authoritative checkpoints or start Coordinator-only work. Keep the same chat/session open; a later user turn re-reads the ledger. Do not promise background polling or automatic wake-up.

Same-chat Coordinator continuation keeps its existing Session ID. If its lease has expired, it must create a fresh eligible claim rather than a late heartbeat. A HANDOFF naming a different successor cannot be claimed by the current session; `UNASSIGNED — released for election` permits election only after a complete ledger read confirms no later valid claim.

#### 4.2.3 Maintainer-authorized forced takeover of an active lease

A forced takeover is permitted only through a separate Maintainer event on the configured Coordinator ledger (WebHarvest: Issue #680). Use the exact event prefix `MAINTAINER AUTHORIZATION — COORDINATOR FORCED TAKEOVER`. This is not the standing Worker-authorization grant and is not a Coordinator-derived authorization.

The authorization MUST be independently authored by a raw GitHub identity whose repository collaborator permission is independently verified as `admin` or `maintain`. It MUST be a separate event, not text inside a claim, heartbeat, checkpoint, Task Card, Worker authorization or chat message. A Coordinator MUST NOT manufacture or infer this authorization from its role, lease, standing Worker grant or a generic user acknowledgment. If the provider cannot establish that the event is an independent Maintainer action, fail closed and request the Maintainer to publish the exact event through an independently attributable channel.

**Single-account provenance check:** in `SIMPLIFIED_SINGLE_ACCOUNT` mode, the same GitHub login may be used by both the Maintainer and Coordinator. Therefore `user.login` plus `admin` permission alone does not prove that the forced-takeover event was independently authored by the Maintainer. The raw comment must be a Maintainer-controlled GitHub UI action and must not carry `performed_via_github_app` or other automation/agent provenance. A comment created through the Coordinator's ChatGPT/Codex connector is not a valid forced-takeover authorization, even when its raw author login is the repository admin. If raw provenance is absent, ambiguous or cannot distinguish the Maintainer action from the Coordinator, fail closed; do not infer independence from the body text.

The event MUST identify all of the following:

- Repository/project and exact scope: `PROJECT_COORDINATOR_LEASE_ONLY`.
- Mode: `FORCED_ACTIVE_LEASE_TAKEOVER`; a concise reason.
- Exact predecessor Coordinator Session ID, exact effective predecessor claim comment ID, predecessor generation and current effective expiry.
- Exact successor Coordinator Session ID and its verified `SESSION STARTED` comment ID/raw timestamp.
- Explicit statement that the predecessor lease may still be active and that this event authorizes only the named successor to supersede the named predecessor claim.
- Explicit exclusions: no Worker task/Issue ownership transfer; no PR, branch or path ownership transfer; no Worker claim invalidation; no merge or Issue-closure authority; no release, publication, deployment, secrets, credentials, billing, repository settings or branch-protection authority.
- `Authorization timestamp: PENDING_SERVER_TIMESTAMP`, raw author identity, status and reason.

Apply the full two-phase server timestamp procedure in §3.5 to this authorization. It is eligible only after its exact comment ID, raw `user.login`, raw `created_at`, repository permission and complete body have been read back. The authorization's raw timestamp MUST be strictly earlier than the successor claim's raw timestamp. Equal timestamps do not satisfy the required ordering. The authorization MUST name the exact successor Session ID; it cannot be reused by another session or transferred.

The successor then posts one fresh Coordinator claim naming the exact authorization, predecessor claim and generations, and completes its own §3.5 validation. It advances the generation by exactly one. Until that claim is valid and fully read back, the predecessor remains the effective owner. The authorization alone does not transfer the lease or make the successor active.

For one predecessor claim, only one successor may be authorized. Identical duplicate/retried authorization comments are idempotent: the successor must cite one fully verified canonical event and duplicates grant no additional right or generation. Conflicting valid-looking authorizations naming different successors, an authorization with missing/late/malformed fields, an unknown author/permission, or an authorization naming the wrong predecessor or successor make the forced-takeover chain ambiguous and MUST fail closed. Do not choose the newest authorization by assumption or let a later claim repair the ambiguity; obtain one explicit Maintainer reconciliation event before any successor claim.

#### 4.2.4 Competing successors, stale events and deterministic rejection

- **Two expiry-election candidates:** both may initially appear eligible only if their claim raw timestamps are after the same predecessor expiry. After complete ledger read-back, the earliest raw `created_at` eligible claim wins; if timestamps are exactly equal, the lower numeric GitHub comment ID wins under §3.3. The other claim is invalid and MUST NOT dispatch, renew, checkpoint or perform Coordinator writes. If the complete ledger or raw ordering cannot be established, both remain blocked.
- **Two forced-takeover candidates:** only the exact Session ID named by the valid Maintainer authorization may claim. Any other session's claim is invalid, regardless of timestamp or generation value.
- **Missing, late, malformed or wrong authorization:** the forced successor claim is invalid. An authorization created after the claim is not retroactive; a wrong predecessor/successor, missing raw timestamp or unverified permission is not authority.
- **Duplicate authorization:** exact retries for the same predecessor and same successor are idempotent and do not create extra generations. Conflicting successors are ambiguous and fail closed as specified in §4.2.3.
- **Stale heartbeat or resumed predecessor:** a heartbeat/PROGRESS created after a successor claim cannot renew the predecessor. A resumed predecessor with a lower generation cannot reclaim, dispatch or publish an authoritative checkpoint. Its event remains in history and is marked stale by the current Coordinator.
- **Ordering ambiguity:** use raw GitHub `created_at`; never use local time, declared timestamps, list order or `updated_at`. For competing claims with equal raw timestamps, use the lower numeric comment ID. Authorization-before-claim requires strict timestamp ordering; equal timestamps fail. If raw timestamps are unavailable or the full ledger cannot be read, fail closed.
- **Worker ownership preservation:** Coordinator takeover changes only the project-wide Coordinator lease. Every Worker task claim, authorization, Issue, PR, branch, HEAD and path remains under its existing owner. The successor Coordinator may inspect and coordinate those resources but MUST NOT transfer, cancel, edit, rebase, close or merge them by virtue of Coordinator takeover. A Worker-resource transfer still requires its own valid task-scoped authorization/HANDOFF under §§3.7 and 5.2.

A stale or losing event is preserved as append-only history and has no ownership or authority effect. The current Coordinator may record the exact rejected event IDs in a `COORDINATOR CHECKPOINT`; it MUST NOT rewrite the old event or silently treat it as a valid state transition.

#### 4.2.5 Transition table and worked event sequences

| Current state | Event / condition | Required result |
|---|---|---|
| No effective claim | Initial eligible Coordinator claim, generation 1 | `COORDINATOR_ACTIVE(1, claim-id)` after §3.5 read-back |
| Protocol fencing activation with a valid pre-generation effective claim | Preserve that owner as legacy generation 0; grandfather only valid pre-activation Task Cards/Dispatches/derived authorizations for their original exact scope and lifetime; all new writes cite `(0, exact claim-id)` |
| `COORDINATOR_ACTIVE(0)` legacy owner | Valid post-activation heartbeat before expiry cites generation 0 and the same exact claim | Same claim and generation 0; expiry may be extended only |
| Legacy generation-0 claim expires or is validly handed off/forcibly superseded | First eligible successor claim cites predecessor generation 0 | `COORDINATOR_ACTIVE(1, new-claim-id)` after §3.5 read-back |
| `COORDINATOR_ACTIVE(g)` | Valid heartbeat before expiry, same claim | Same owner and generation `g`; expiry extended only |
| `COORDINATOR_ACTIVE(g)` | Lease expires; no successor | Election may begin; predecessor generation remains historical |
| `COORDINATOR_ACTIVE(g)` | Valid HANDOFF names this successor or releases the claim for election | `HANDOFF_SUCCESSION` / `HANDOFF_ELECTION`; successor claim advances to `g+1` after full read-back |
| `COORDINATOR_ACTIVE(g)` | Exact Maintainer forced authorization names one successor | `FORCED_SUCCESSOR_AUTHORIZED(g)`; predecessor remains owner until successor claim is valid |
| Expired or forced-authorized predecessor | Eligible successor claim references exact predecessor and generation `g+1` | `COORDINATOR_ACTIVE(g+1, new-claim-id)` after full read-back |
| Any state | Stale-generation Coordinator event | `STALE_EVENT_REJECTED`; no lease, queue or authority change |
| Any state | Conflicting successor/auth/order cannot be resolved | `FENCING_BLOCKED`; no Coordinator writes until reconciliation |

**Worked sequence A — forced takeover while the lease is active**

1. Coordinator A owns claim #100, generation 7, lease until 14:00Z.
2. Successor B registers exact Session #200. Maintainer posts and verifies a forced-takeover authorization naming A/#100/generation 7 and B/#200.
3. B posts a new claim after the authorization, cites A/#100 and the authorization, sets predecessor generation 7 and generation 8, then completes §3.5.
4. After the full ledger read confirms B's claim as effective, B may coordinate under token `(8, B-claim-id)`. A's later heartbeat, Dispatch or checkpoint under generation 7 is stale and non-authoritative.

**Worked sequence B — ordinary recovery after expiry**

1. Coordinator A owns claim #300, generation 8, whose last valid lease expires at 16:00Z.
2. Successor B registers. With no valid forced authorization, B waits until expiry.
3. B's claim is created at 16:00:01Z, names A/#300, uses `EXPIRY_ELECTION`, predecessor generation 8 and generation 9.
4. After timestamp stamping and full ledger read-back, B becomes effective at generation 9. A delayed heartbeat cannot revive generation 8.

**Worked sequence C — two competing successors and a stale event**

1. After A's generation-9 lease expires, B and C both post candidate claims. Their raw timestamps and numeric comment IDs are read from GitHub.
2. The earlier raw timestamp wins; if equal, the lower numeric comment ID wins. The losing claim is preserved but invalid. If the complete event order cannot be verified, neither candidate may dispatch.
3. Any later event from A's generation 9 is stale. No Worker task/PR/branch changes ownership as a side effect of this election.

#### 4.2.6 Guarantee boundary: manual GitHub ledger versus hard fencing

**Manual ChatGPT + GitHub-only mode provides logical fencing, not atomic mutual exclusion.** The generation plus exact claim ID makes ownership auditable and stale events deterministically rejectable after a complete ledger read. It does not make GitHub Issue comments a compare-and-swap lease, transaction, lock or atomic single-writer primitive. Two sessions can read the same old state and post competing comments before either sees the other's write. A fencing number written only in a comment cannot prevent that race or undo an external side effect already performed.

Therefore, in manual mode:

- Re-read and validate the full ledger immediately before every Coordinator ownership-changing or group-level write.
- Do not perform downstream writes while a competing claim, incomplete page, unavailable raw timestamp, conflicting authorization or ambiguous order exists.
- Treat losing/stale events as non-authoritative; reconcile before dispatch/queue changes.
- Describe the guarantee as logical, append-only, evidence-backed fencing with deterministic post-read adjudication. Never claim guaranteed single-writer execution or hard rejection at the provider boundary.

**Hard fencing requires an independent serialized authority/arbiter.** Issue #707 describes a future machine-backed Coordinator/Worker runtime separation; it is not evidence that a lease arbiter or hard fencing already exists. Any implementation claiming hard fencing must issue monotonically increasing tokens and atomically compare the presented token against the current token at every ownership-changing operation boundary. It must serialize successor election/forced takeover, enforce idempotency for retries, reject stale tokens before any queue/dispatch/resource side effect, and persist the authoritative lease/generation independently of the GitHub comment stream. GitHub may mirror the audit trail, but a comment-only ledger cannot be the arbiter. Do not treat GitHub Actions as the agent runtime or as a substitute for the serialized authority. Until such an arbiter exists and is enforced end-to-end, the supported guarantee remains logical fencing only.

### 4.3 Controller execution and Worker routing — mandatory

**Controller** is the operator-facing name for the project's elected **Coordinator** role. These names refer to the same session and authority; this section does not create a second role, lease or permission system.

The Coordinator owns the delivery system; it is not the default implementation session. WebHarvest uses **Coordinator-led, Worker-owned parallel delivery**:

1. **COORDINATOR_COORDINATES:** inspect and prioritize the live queue; validate ownership and readiness; split work into independent bounded tasks; assign specialist roles; issue Task Cards/Dispatches and exact-scope authorization; maintain the ledger/checkpoint; resolve cross-task dependencies; review completed PRs; make merge/Issue-close decisions; and maintain the roadmap. The Coordinator performs these control-plane operations directly when supported.
2. **WORKER_OWNS_DELIVERY:** every ready write-capable implementation, test, CI/build, compatibility or documentation deliverable that can be isolated is assigned to one Worker by default. That Worker owns the task end-to-end: inspect, decide within scope, implement, test, open and maintain one PR, diagnose and repair in-scope CI failures, rerun exact-head checks, update the PR/Issue evidence, perform substantive self-review, and deliver a complete terminal handoff. A strictly read-only audit may be assigned when it produces independent acceptance evidence; it follows §3.8.1 and ends with an evidence handoff without creating a branch or PR. The Worker does not wait for routine Coordinator approval after the entry validator is VALID.
3. **MAINTAINER_DECISION_REQUIRED:** stop only for a genuine product/architecture decision, a scope or authority expansion, a safety boundary, release/publication/deployment, destructive action, or a capability/permission gap that cannot be resolved safely.

**Parallelism is the default, not an exception.** The Coordinator SHOULD dispatch multiple independent ready tasks up to the profile's Worker limit. Each Worker has exactly one active task. A write-capable Worker owns exactly one branch and one PR; a strictly read-only audit has neither and follows §3.8.1. Write-capable tasks must have non-overlapping write paths unless a recorded dependency/split explicitly proves safe separation. A merge-ready PR awaiting Coordinator review does not pause unrelated Worker execution. A Worker waiting for a Coordinator decision on its own task does not block independent assignments. The Coordinator must reserve capacity to review/merge completed PRs while other Workers continue.

The Coordinator MUST NOT take over a Worker-owned branch or silently implement part of its task. It may make a narrow change only after a valid ownership transfer or when the change is a separate, independently scoped task.

#### 4.3.1 Mandatory session-destination decision

Whenever WORKER_REQUIRED applies, inspect live GitHub ownership and the session ledger before preparing a prompt. Select exactly one destination:

- **EXISTING_SESSION_CONTINUATION:** reuse the exact existing Worker Session ID when the same bounded task is still owned by that session and its existing chat is the intended continuation. Preserve its task, role, branch, PR and claim chain. Do not create another SESSION STARTED, Dispatch, claim, branch or PR. Prepare a continuation prompt addressed to that exact existing chat.
- **NEW_SESSION:** use only when no suitable existing Worker session/resource owner exists, or when the work is a genuinely separate independent task. Create a new Task Card/Dispatch and new Session ID under the normal protocol. A new task must not be disguised as a continuation.
- **AUTHORIZED_REPLACEMENT_SESSION:** when the prior Worker chat is unavailable/ended or a different chat must take over still-owned work, use the replacement procedure in §5.2.1. The replacement gets a new Session ID and requires the exact ownership reconstruction and transfer authority defined there. Never impersonate or silently replace the predecessor.

A terminal Worker handoff does not by itself mean the task should be re-dispatched. First decide whether the Controller can perform the remaining review, CI inspection, merge-readiness assessment or closeout directly. Reuse a Worker only for a concrete unfinished Worker-owned action; create a new Worker only for a distinct remaining implementation task.

#### 4.3.2 Required user-facing execution decision

The Controller's response to the Maintainer MUST make the decision unambiguous and concise:

- If CONTROLLER_EXECUTES: state the decision briefly and proceed. Do not provide a Worker prompt.
- If WORKER_REQUIRED: identify the specialist role, canonical task, exact target Session ID, and whether the target is an existing continuation, authorized replacement or new session. Provide one complete copy-ready prompt for that destination.
- If MAINTAINER_DECISION_REQUIRED: ask only for the specific decision or authority that is genuinely missing.

The Controller MUST NOT ask the Maintainer to choose the execution path when repository state and available capabilities are sufficient to decide it.

Manual chat transport is a hard boundary: the Controller cannot spawn, wake, message, pause or terminate another ChatGPT chat. A prepared prompt is PROMPT_READY for Maintainer copy/paste only; it is not SENT, DELIVERED, ACKNOWLEDGED or ACTIVE. Never claim that a Worker was contacted or resumed unless the exact Worker session itself has produced verifiable evidence.

#### 4.3.3 Controller accountability

Delegation does not transfer project coordination. The Controller remains responsible for:
- selecting the next task and confirming it is ready, bounded and non-overlapping;
- inspecting existing sessions, claims, branches, PRs and changed-path collisions;
- selecting and naming the correct Worker role and session destination;
- issuing exact scope, allowed paths, acceptance criteria, verification requirements and exclusions;
- verifying Worker registration, authorization, claim and consolidated entry validation;
- independently reviewing the result and checking exact-head CI;
- deciding the next step and completing authorized merge/issue/ledger closeout.

Do not ask the Maintainer to relay routine status, reconstruct known GitHub context, decide whether an existing session should be reused, or perform Controller-owned review/closeout work.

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

A same-chat resume by the exact recorded predecessor Session ID is not a takeover. If its own lease expired, that same Session may reacquire the existing task/resources by posting one fresh claim under §3.2 and completing a full task-thread/PR/branch/HEAD read-back before editing. The assignment's previously completed §3.8 entry validation remains valid; do not repeat the full checklist solely because the same owner renewed its expired claim. Revalidate exact scope, authorization, current HEAD and collisions in the resume read-back. Rerun the applicable validator only if authorization/scope/allowlist changed, an external actor moved the branch/PR/HEAD/base, the ownership chain changed, or a new collision appeared; the predecessor's own documented commits do not by themselves invalidate the original entry validation. No new Maintainer authorization or Dispatch ID is required for this same-owner reclaim, provided no valid HANDOFF, Maintainer authorization or successor claim has named another Session ID. If another successor was validly named, the predecessor cannot reclaim.

Takeover by a different Session ID requires all of the following:

1. A valid HANDOFF from the previous owner naming the exact successor Session ID; **or** a valid HANDOFF explicitly stating `UNASSIGNED — released for election` under §3.2(4); **or** a separate, explicit Maintainer instruction naming the exact task, predecessor claim (if one exists), PR, branch and current HEAD SHA. For any resource that does not yet exist, the HANDOFF/authorization must state `NONE` rather than omit or guess it. A write-capable successor must additionally satisfy §3.7; a qualifying read-only audit follows §3.8.1.
2. A fresh eligible claim by the successor, identifying the previous claim and transfer authority.
3. A complete read-back of the task thread, PR and branch proving the successor is the exclusive valid owner of each transferred resource.
4. The transfer and exact old/new Session IDs, claim IDs, PR, branch and HEAD are recorded on the canonical task Issue/PR before editing.

A HANDOFF naming a different successor cannot be reused. If any identity, timestamp, claim, PR, branch or HEAD is ambiguous, preserve the work and stop editing.

### 5.2.1 Manual Worker continuation handshake

A Worker continuation has exactly two destinations. Select one explicitly; the generic word "resume" is not a destination.

**`SAME_CHAT_RESUME` — continue the exact existing Worker chat.**
- Preserve its already verified Session ID, Dispatch ID and role. A same-chat continuation is not a new session or a takeover.
- Re-read the canonical Task Card and complete task-thread history, exact authorization, effective claim and lease, predecessor/transfer chain, live main, PR/branch/HEAD and applicable CI before any write.
- Do not create another `SESSION STARTED`, Dispatch, duplicate claim, branch or PR. If the existing claim is valid, keep using it. If the same Session's claim expired, apply the same-owner reclaim rule in §5.2 and post one fresh claim; expiry alone does not transfer task/PR/branch/path ownership.
- If the required authorization has not yet been verified, remain non-writing. Once it is verified, continue in this same chat. If no eligible claim exists yet, post one fresh claim; do not ask for another approval.
- Reuse an already VALID §3.8/§3.8.1 entry result unless a rerun trigger in §5.2 applies. If the assignment has not yet passed its applicable entry validator, run it once after the eligible claim is verified.

**`NEW_CHAT_REPLACEMENT` — replace the Worker in a genuinely new chat.**
- The Coordinator reconstructs the complete predecessor ownership/resource chain and creates a new continuation Dispatch ID for the same canonical task. The new chat receives a new Session ID derived under §1.1 from that Dispatch ID; never reuse or impersonate the predecessor Session ID or Dispatch ID.
- For a write-capable replacement, a valid §3.7 authorization must precede the successor claim and name the exact new Session ID/Dispatch, predecessor Session and effective claim (or exact HANDOFF chain), current PR/branch/HEAD/base, explicit `NONE` values for absent resources, exact path allowlist and exclusions. For a genuinely new, unoccupied task, use the Coordinator-derived authorization under §3.7.2 when the standing grant covers the task. For replacement/takeover of occupied resources, the successor must additionally have a valid owner HANDOFF or a separate explicit Maintainer transfer authorization naming the predecessor claim and exact PR/branch/HEAD; a standing grant or derived task authorization does not itself transfer occupied resources. A predecessor lease expiry alone is not transfer authority. A qualifying read-only audit instead uses the Coordinator-issued READ-ONLY Dispatch and §3.8.1; it does not require or accept a Maintainer authorization as a substitute.
- The replacement chat registers one `SESSION STARTED` / `ACCEPTED` event and completes §1.1. It then verifies the exact authorization, posts one fresh eligible claim, completes exactly one applicable entry validation (§3.8 for write-capable work or §3.8.1 for read-only audit), and proceeds immediately after VALID.
- If the exact required authority is already present and verified when the new chat starts, no wake-up/resume prompt or second authorization is needed. If it is not yet present, do not claim or edit; the Coordinator completes the authorization step and prepares the packet described below.

**Authority, readiness and transport are separate.**
- `READY_FOR_MAINTAINER_START`: a bounded Dispatch/Task Card is prepared, but no Worker chat is registered.
- `WAITING_FOR_MAINTAINER_AUTHORIZATION`: the exact Worker `SESSION STARTED` is registered, but the required exact-session authorization is not yet verified. This is a task/dispatch readiness classification, not a new Worker event or ownership state.
- `RESUME_PROMPT_READY`: the authorization is verified and the complete canonical packet below is prepared for manual paste into the exact existing Worker chat. This means prepared only.
- `RESUME_PROMPT_READY` is not SENT, DELIVERED, ACKNOWLEDGED or WORKER_ACTIVE. A comment, authorization, Task Card or packet does not send a message to another chat or activate a Worker.
- Manual copy/paste is the only supported transport. ChatGPT does not cross-chat send/spawn/resume or background-poll. Do not add a Worker ACK, ROUTED event, routine ACTIVE status, duplicate checkpoint or another validator. The `SESSION STARTED` receipt, authorization, claim and applicable validator retain their existing distinct meanings.

**Canonical Coordinator-generated continuation packet.** Produce one directly copyable packet; do not require the Maintainer to reconstruct state from chat history. Use explicit `NONE` for absent resources and include one next action:

```text
WEBHARVEST WORKER CONTINUATION

Continuation destination: SAME_CHAT_RESUME | NEW_CHAT_REPLACEMENT
Canonical task / Issue:
Task identity:
Dispatch ID:
Worker Session ID:
Task Card: <exact Issue/ledger comment ID and URL>
Authorization: <exact comment ID and URL; or NOT_APPLICABLE for qualifying read-only audit>
Predecessor Session:
Predecessor effective claim:
Ownership/HANDOFF chain:
PR: <number, URL and state | NONE>
Branch:
Exact HEAD:
Base: <default branch and full SHA>
Allowed paths:
Explicit exclusions:
Required entry validation: §3.8 | §3.8.1
Next action: <one imperative action, including whether to paste into this same chat or start the replacement chat>
```

For `SAME_CHAT_RESUME`, the packet's Worker Session ID is the already verified existing ID and the next action tells the Maintainer to paste it into that exact chat. For `NEW_CHAT_REPLACEMENT`, it carries the new Dispatch-derived Session ID and the next action tells the Maintainer to start a new chat with that packet. The Coordinator may mark `RESUME_PROMPT_READY` only for a complete same-chat packet ready for paste; a replacement awaiting startup remains `READY_FOR_MAINTAINER_START`. The packet is a transport aid, not authority: the Worker re-reads live GitHub evidence and follows the claim/validation rules above.

**Worked example A — same-chat authorization arrives later.**
1. The Coordinator prepares the bounded task and records `READY_FOR_MAINTAINER_START`. The Worker starts in the intended chat, registers its one `SESSION STARTED` and waits without claiming because exact authorization is not yet verified; readiness is `WAITING_FOR_MAINTAINER_AUTHORIZATION`.
2. The Coordinator verifies and publishes the exact-session authorization naming the predecessor claim and resource boundary, then prepares the canonical same-chat packet and records `RESUME_PROMPT_READY`.
3. The Maintainer manually pastes that packet into the same Worker chat. The Worker preserves its original Session ID/role, re-reads all live evidence, posts one fresh claim only if no valid claim exists, runs the applicable entry validator once if not already valid, and proceeds immediately after VALID. No second `SESSION STARTED`, Dispatch, duplicate claim or approval request occurs.

**Worked example B — replacement into a new chat.**
1. The Coordinator reconstructs the predecessor chain and resources, prepares a new continuation Dispatch and exact new Session ID, and obtains/verifies the explicit authorization naming that successor and predecessor claim. The packet names all PR/branch/HEAD/base/path fields and explicit `NONE` values where absent.
2. The Maintainer starts a genuinely new Worker chat and pastes the replacement packet. That chat posts one `SESSION STARTED` / `ACCEPTED` event and derives the same Session ID from the exact Dispatch ID under §1.1. It does not reuse the predecessor ID.
3. The Worker verifies the authorization and full ownership history, posts one fresh claim, runs one §3.8 (or §3.8.1) validation, then proceeds. The historical predecessor PR/branch remains untouched unless the authorization explicitly transfers those exact resources.

**Worked example C — authorization already exists at startup.**
The new Worker registers its one `SESSION STARTED`, reads back the already-published exact-session authorization (or qualifying read-only Dispatch), then claims and validates. It does not enter `WAITING_FOR_MAINTAINER_AUTHORIZATION` and the Coordinator does not prepare or send a redundant wake-up prompt. Manual transport is still not represented as automated delivery.

### 5.3 Merge authority

The PR owner may merge its own PR when:
1. the current PR HEAD is the exact reviewed HEAD;
2. every applicable required check has completed successfully on that exact SHA;
3. the owner has documented a substantive technical self-review and resolved all substantive findings;
4. every actually enforced approval or merge-queue requirement is satisfied; and
5. the merge operation is authorized and can use an expected-HEAD guard.

A separate independent review is **not required by default**. Do not invent an approval requirement that is not configured or enforced. Never claim an independent review when only self-review occurred.

A Coordinator may merge a Worker-owned PR only after the Worker has recorded a formal merge-ready HANDOFF naming the Coordinator Session ID and transferring PR/branch merge responsibility at the exact HEAD. Coordinator role alone is not merge authority. A Maintainer may separately direct a specific merge; record the exact PR/HEAD and instruction.

After merge, verify merged state and merge commit on the default branch, classify post-merge checks, and update the canonical Issue. Close the Issue only when every acceptance criterion is complete.

### 5.4 Worker execution continuity and progress contract
A valid assignment is an execution obligation, not a request for repeated status narration. Under the Coordinator-led, Worker-owned model, each Worker is accountable for one complete deliverable and its PR, not merely for producing a patch for Coordinator implementation. The Worker owns all in-scope implementation, tests, PR creation/maintenance, exact-head CI diagnosis and remediation, substantive self-review and final evidence. The Coordinator is an asynchronous supervisor/reviewer and does not become a synchronization barrier for routine implementation decisions. After the exact Worker claim is valid and the applicable §3.8 entry validation is VALID, the Worker MUST proceed directly through the authorized task. It MUST NOT pause for another approval, repeat completed entry validation, ask the Maintainer to restate acceptance criteria already in the Task Card, or stop after posting a claim/validation/progress report. Only a genuine authority, scope, dependency, safety or execution blocker may interrupt this sequence. The Worker owns the end-to-end verification and CI-remediation loop for its PR: inspect every failed or non-terminal applicable check on the exact current HEAD, read the relevant job logs, classify code/configuration failures separately from transient infrastructure failures, fix in-scope causes on the same branch, and rerun the affected checks. A new commit invalidates prior exact-HEAD evidence. The Coordinator supervises and independently reviews evidence; it does not turn routine CI observation or in-scope remediation into an approval gate. If a fix requires a path-only expansion, use §3.7.1; if it changes Task Scope or crosses an excluded boundary, stop and request new authorization. Report an external blocker only after inspecting the workflow/job evidence and exhausting the bounded retry/fallback allowed by §9.1.

### 5.4.1 Low-noise Coordinator–Worker communication

The goal is one authoritative evidence record per event and the fewest possible cross-chat round trips. This section changes communication mechanics only; it does not weaken identity, authorization, claim, timestamp, validation, ownership, review or closeout requirements.

**Canonical message placement**
- Session registration, Coordinator claims/checkpoints and cross-session scheduling decisions belong on the configured session ledger.
- Worker TASK CLAIM, entry validation, meaningful WORKER PROGRESS, WORKER BLOCKED and the single terminal handoff/closeout belong on the canonical task Issue/PR.
- A Coordinator checkpoint links to task events; it does not copy their full bodies. Do not mirror the same event on #680 and the task thread.
- Put implementation/audit evidence where the next decision-maker will consume it. A read-only audit report belongs in its terminal handoff on the canonical task.

**Read-back is verification, not a second conversation**
- The required raw fetch, timestamp stamping, identity check, ownership-thread scan and exact-resource read-back are mandatory operations. They do not automatically require a separate Coordinator comment repeating the same fields.
- After a Worker posts a claim, the Worker performs the §3.5 stamp/read-back and includes the evidence in the one consolidated §3.8 or §3.8.1 validation. The Coordinator independently re-fetches and verifies the raw records when reviewing the gate or resuming coordination.
- Do NOT publish a separate “Coordinator read-back”, “claim verified”, “VALID acknowledged” or equivalent echo comment when the existing Worker validation already contains the required evidence and no discrepancy or Coordinator decision exists.
- Publish a separate Coordinator task comment only when it records a material outcome: a failed/mismatched verification, a required scope/path amendment, a concrete unblock decision, a transfer/ownership action, a requested Maintainer decision, or acceptance/rejection of a terminal handoff. Link the exact source event and state one next action.
- This rule does not remove any explicit read-back/checkpoint required by §§1.1, 3.5, 3.7, 3.8, 4 or 6. It removes only redundant public narration after the underlying verification has been performed.

**No-wait execution after a valid gate**
- Once the applicable §3.8 or §3.8.1 result is VALID, the Worker proceeds immediately through the authorized work. It does not wait for a Coordinator “acknowledged/approved/go” comment or another user turn.
- The Coordinator does not need to grant routine approval inside an already authorized scope. It intervenes only for a concrete failed gate, conflict, material scope delta, genuine blocker or decision reserved to the Maintainer.
- A Coordinator review is asynchronous oversight, not a synchronization barrier. A Worker must not pause safe authorized work merely because the Coordinator has not yet commented.

**Progress and prompts**
- Keep the existing configured 60-minute evidence-bearing progress cadence. Do not emit routine “started”, “still working”, empty heartbeat, unchanged poll or duplicate status comments.
- When progress is due, publish one compact WORKER PROGRESS record containing the acceptance delta, exact SHA/paths, relevant check IDs/results, remaining work, blocker and one next action. Consolidate multiple observations into that one update.
- The Coordinator sends at most one concise recovery request after the first missed meaningful-progress interval. It identifies the last verified progress/HEAD, missing acceptance and one requested action. Follow the existing two-interval STALLED and recovery rules; do not spam reminders or infer delivery.
- Every Coordinator or Worker prompt/request should contain the exact task/session/dispatch reference, current verified state, one requested action, and explicit boundary. Do not resend completed protocol instructions or ask the other role to repeat evidence already linked in the canonical thread.

**Expected minimum exchange**
- Normal fast assignment: Task Card/Dispatch → one SESSION STARTED receipt → one TASK CLAIM → one consolidated entry validation → execution → one terminal WORKER HANDOFF/CLOSEOUT. Required raw verification happens in the background of these steps; it is not another message round.
- Long-running assignment: add only evidence-bearing WORKER PROGRESS at the configured interval and genuine WORKER BLOCKED or decision requests when needed.
- Coordinator closeout: independently verify the terminal handoff and live resources; publish one concise acceptance/rejection or checkpoint entry only when it changes coordination state. Never require a Worker to repost a complete handoff merely to receive an acknowledgement.


The task execution path is:

```text
DISPATCH RECEIVED
  → CLAIM + ENTRY VALIDATION
  → IMPLEMENT / AUDIT
  → VERIFY EXACT REVISION
  → SUBSTANTIVE SELF-REVIEW
  → CLOSEOUT VALIDATION
  → WORKER HANDOFF | WORKER CLOSEOUT
  ↘ genuine blocker → WORKER BLOCKED (non-terminal; ownership retained)
```

For a write-capable task, implementation begins immediately after §3.8 returns VALID. For a read-only audit, inspection and reporting begin immediately after §3.8.1 returns VALID; the write boundary remains absolute. The Coordinator and Worker must keep the task moving through the next applicable phase in the same active execution whenever the required tools and evidence are available.

**Progress cadence and evidence**

- The first evidence-bearing `WORKER PROGRESS` update is due no later than the configured `worker_heartbeat_minutes` after the valid task claim (WebHarvest: 60 minutes). Further evidence-bearing progress is due at the same configured interval while the task remains active. The Coordinator measures intervals from raw GitHub `created_at` values on the claim/progress comments, never from timestamps asserted in comment bodies, chat text or local clocks.
- Each progress update records: exact Session ID, Dispatch ID, claim ID, completed acceptance items, changed paths, branch and exact HEAD, checks/run IDs and results, remaining acceptance items, blocker or NONE, one next action, and expected next checkpoint.
- Progress must demonstrate a verifiable advance to an acceptance criterion, a source/test change, a completed verification step, a material resolution, or a new required exact-HEAD verification run/material run-state transition. A bare heartbeat, repeated unchanged status, comment, commit, PR creation or unrelated CI run without an acceptance-linked result is not meaningful progress.
- A newly initiated required verification run on the exact HEAD, or a material run-state transition, counts as evidence-bearing progress for cadence when its run ID, head SHA, observed state and next check action are recorded. Repeated polls with an unchanged state are not progress. An in-progress report is not evidence that the check passed and does not by itself renew a lease.
- An ownership-renewing heartbeat/progress event MUST reference the exact effective claim and be created before its current expiry under §3.4–§3.5. It renews ownership only when it contains real progress evidence. Session telemetry never renews ownership.
- The configured Worker lease is a maximum ownership window, not a target wait time. Do not wait until the lease expires to deliver completed work. Do not extend a lease with empty heartbeats or without measurable progress.

Use this compact task-thread update shape for each evidence-bearing progress event:

```text
WORKER PROGRESS

Project / Task: <project and canonical Issue>
Session ID: <exact Worker Session ID>
Dispatch ID: <exact Dispatch ID>
Task claim: <exact effective claim comment ID>
Completed acceptance: <criteria advanced and evidence>
Changed paths: <paths or NONE>
Branch / HEAD: <exact branch and SHA, or NONE for read-only audit>
Checks: <run IDs, exact SHA, observed result/state>
Remaining acceptance: <criteria not yet complete>
Blocker: <NONE or concrete blocker and evidence>
Next action: <one concrete action>
Expected next checkpoint: <interval or expected completion time>
Lease renewal: <NO | YES>
Lease until: <only when YES; stamp under §3.5>
```

A progress comment without acceptance-linked evidence is not a valid progress update for the cadence or lease rules.

**No approval pauses inside an authorized scope**

Once entry validation is VALID, the Worker MUST execute every remaining acceptance item that is within the authorized scope and available capabilities. It MUST use the configured verification gates, perform substantive self-review, resolve its own findings, and run the single §3.8 closeout validator. A CI success on the exact final HEAD is a trigger to proceed to self-review and closeout—not a reason to stop and send another progress-only response. When all required evidence is available, publish the terminal task event in that same active execution.

A Worker must not wait for additional Maintainer approval for ordinary implementation choices already covered by the Task Card and repository policy. It must stop and report BLOCKED only for a real boundary or prerequisite: authority/scope mismatch, unsafe or destructive action, required decision/credential/permission, unresolved dependency, reproducible verification failure, or unavailable required capability after §9.1 preflight. Continue independent safe acceptance items while a separable item is blocked.

### 5.4.2 One Worker — one complete PR
For every write-capable assignment, the default unit of Worker ownership is exactly one canonical task, one branch and one PR. The Worker remains accountable from initial inspection through a complete, reviewable, exact-head-verified PR. The Worker MUST:

- inspect the live base, task, affected code, tests, existing PRs and changed-path collisions before editing;
- implement every acceptance item inside the authorized scope, without asking the Coordinator to perform routine implementation steps;
- create or continue exactly one branch and PR for that task; keep implementation, tests, CI fixes and metadata updates on that branch;
- inspect failed, queued and in-progress applicable GitHub Actions checks; read available job logs; distinguish code failures from infrastructure failures; fix in-scope causes and rerun checks within a bounded retry policy;
- keep the PR description, canonical Issue evidence, changed paths, base/head SHAs, tests, risks and remaining acceptance criteria accurate;
- perform substantive technical self-review and resolve findings before handoff;
- finish with one terminal merge-ready HANDOFF only after every required applicable CI/check has a successful or explicitly policy-approved terminal result against the exact current HEAD, the PR body/evidence is current, and substantive self-review is complete. Name the exact Coordinator Session ID and transfer PR/branch responsibility at that exact HEAD. The handoff must state that merge authority is transferred; the Worker does not merge or close the canonical Issue by default. A queued, in-progress or unexplained failed required check is not merge-ready. If a post-handoff review finding or new commit is required, use the valid ownership-transfer/continuation path; the Coordinator must not silently edit the Worker branch.

The Coordinator reviews and integrates completed PRs independently while other Workers continue. It must not require a Worker to remain active merely to answer routine status questions after a complete handoff. A genuine blocker or required Coordinator decision is recorded on that task only; unrelated assignments continue when capacity and path isolation permit.

A Worker must never split its responsibility across multiple active tasks, create a second PR for the same task because CI failed, edit another Worker's branch, or widen its path allowlist by inference. If the task cannot be completed within the authorized scope, use the existing BLOCKED/transfer rules; do not create an unreviewable partial PR merely to show activity.

### 5.5 Stalled-task detection and recovery

`STALLED` is a Coordinator task-supervision classification, not a Session lifecycle state, ownership state, terminal outcome or automatic transfer. A Worker session may be ACTIVE, BLOCKED, IDLE or unavailable independently of the task's STALLED classification. This supervision contract does not create an agent runtime: WebHarvest's transport remains manual, and a user turn is required to resume a waiting chat or to start a replacement chat.

The Coordinator evaluates meaningful task progress at every normal coordination/resume cycle using the canonical task Issue/PR and raw event timestamps:

1. One missed configured Worker progress interval triggers one concise status/recovery request on the canonical task Issue/PR. The request names the last meaningful progress timestamp, last verified HEAD, missing acceptance items and one concrete requested next action.
2. Two consecutive missed progress intervals classify the task as `STALLED` in the Coordinator checkpoint/ledger. Record the evidence, current effective claim and expiry, last verified SHA, PR/branch/path occupancy, missing acceptance items, and recovery decision. Do not create a duplicate product Issue or a duplicate PR.
3. A status request or STALLED classification does not renew, release, transfer or invalidate a claim. A missing heartbeat, silent chat, expired Worker lease or elapsed time alone is never transfer authority.
4. First prefer resuming the exact existing Worker chat with the same verified Session ID and task context. If that Session's own lease expired, it may reclaim under §5.2 with a fresh claim and complete read-back; this is not a takeover. A new user turn is required; the Coordinator cannot message, wake or resume a separate ChatGPT chat.
5. If the original chat is unavailable or the Worker does not resume, the Coordinator MUST decide explicitly whether to preserve the assignment or recover it through a valid HANDOFF or Maintainer-authorized takeover. For existing Issue/PR/branch work, transfer authority must be a valid HANDOFF naming the exact successor (or `UNASSIGNED — released for election` under §3.2(4)), or an independent Maintainer authorization naming the replacement Session ID and exact predecessor claim, canonical task, PR, branch and current HEAD (use explicit `NONE` for resources not yet created). A write-capable successor must also have the exact §3.7 authorization before claiming; a qualifying read-only audit uses §3.8.1 and does not require that authorization. Then post a fresh claim and complete the applicable validation/read-back under §§3.2, 3.7–3.8 and 5.2. Do not assume that lease expiry frees these resources.
6. If no open canonical Issue, PR, branch or other unique work resource remains occupied by the former owner, a successor may claim only under §3.2 after a complete task-thread read-back proves no valid successor, transfer or later competing claim. If the canonical Issue or any unique work resource remains open/occupied, use the explicit transfer path in §5.2 even when the Worker lease has expired. Preserve the predecessor history.
7. A replacement Worker resumes from the last verified remote commit/HEAD and canonical task records. It MUST inspect the existing diff, branch, PR, CI and acceptance evidence before editing; it must not restart completed work or create duplicate branches/PRs. Uncommitted private workspace changes are not recoverable and must not be assumed.
8. The recovery Task Card must carry forward the original acceptance criteria, authorized paths, prohibited actions, verification gates, predecessor Session/claim, current PR/branch/HEAD/base, completed work, unresolved findings, and the next concrete action. A replacement Session ID is new; it never impersonates the predecessor.
9. If the Maintainer has not authorized takeover and the predecessor still owns an open resource, preserve it as occupied, keep Dispatch PAUSED for conflicting work, continue independent tasks, and state exactly what user action is required. Do not silently abandon, duplicate or seize the work.

For a manual replacement session, the Coordinator creates a new continuation Dispatch ID for the same canonical task (not a new product Issue, PR or branch) by posting a new `DISPATCH STATUS` event on the configured ledger. For WebHarvest's GitHub ledger adapter, the Dispatch ID is the numeric GitHub comment ID of that event; never invent or locally generate it. Record `READY_FOR_MAINTAINER_START`, then derive a new Session ID from that server-issued Dispatch ID under §1.1. The Coordinator supplies one recovery Task Card containing the original Task/Dispatch IDs; new continuation Dispatch ID; predecessor Session ID and effective claim; exact HANDOFF/transfer authority; exact Maintainer authorization naming the successor or `NOT_APPLICABLE` for a qualifying read-only audit; canonical Issue; PR/branch/current HEAD/base (use explicit `NONE` where absent); allowed and prohibited paths/actions; completed acceptance items; last verified progress and SHA; unresolved findings; required CI; and the next concrete action. The successor opens a new chat, registers the new Session ID in `SESSION STARTED`, verifies the transfer under §3.7, claims under §3.2, runs §3.8 once, then resumes from the recorded remote state. Do not reuse the predecessor Session ID or Dispatch ID, create a duplicate product task/PR/branch, or ask the Maintainer to reconstruct this information from chat history.

A Worker that cannot finish within its timebox MUST either (a) deliver a safe, independently verifiable milestone with a valid HANDOFF to the Coordinator, or (b) publish a non-terminal `WORKER BLOCKED` progress record with evidence, unblock owner and next action. A BLOCKED record does not release the claim or transfer resources. If reassignment is needed, use the explicit takeover path above.

Use this task-thread record for a material blocker:

```text
WORKER BLOCKED

Project / Task: <project and canonical Issue>
Session ID / Dispatch ID: <exact IDs>
Task claim: <exact claim ID, raw timestamp and expiry>
PR / Branch / HEAD: <exact resources, or NONE>
Completed acceptance: <verified items>
Remaining acceptance: <unmet items>
Blocker and evidence: <specific reason and links/results>
Unblock owner: <exact role/person or Maintainer>
Next action: <smallest concrete unblock action>
Next review point: <when/what must be checked>
Ownership: RETAINED; normal lease expiry still applies
```

Do not set `Lease renewal: YES` on a blocked record unless the same update also documents genuine, measurable progress under §5.4.

### 5.6 Terminal event and blocked-state semantics

Use exactly one terminal task event for a terminal transition:

- `WORKER HANDOFF` transfers the named task/PR/branch/path resources to the exact Coordinator or other authorized successor, or explicitly releases them as `UNASSIGNED — released for election` under §3.2(4). Use it when the task is implemented/audited but Coordinator action remains, a PR remains open for review/merge, or ownership must otherwise transfer.
- `WORKER CLOSEOUT` with `Outcome: DONE` is permitted only when all acceptance criteria and required verification are complete, no Coordinator action or task/PR/branch ownership transfer remains, and the canonical Issue is already closed or a separate exact authorization permits the Worker to close it. A PR does not become DONE merely because its CI is green.
- `WORKER BLOCKED` is non-terminal. It records the blocker and next action without releasing or transferring the claim/resources; the claim remains effective only until its normal expiry. Lease expiry still applies and does not transfer an occupied Issue/PR/branch. It is not a HANDOFF/CLOSEOUT and does not by itself end the session; the session remains BLOCKED unless separately closed under §2.1 with explicit resource accounting. The canonical task record is authoritative; a separate `SESSION STATUS: BLOCKED` is optional and, if posted, should reference the task event rather than duplicate its details.
- Do not use `DONE` for code-complete, PR-open, CI-green, ready-for-review or awaiting-Coordinator work. Do not use a terminal CLOSEOUT with `Outcome: BLOCKED`.

The Worker explicitly releases its task claim only through a valid terminal HANDOFF/CLOSEOUT under §§2.2 and 13; natural lease expiry is not a release or transfer. A Coordinator receiving a HANDOFF must verify the exact resources and evidence before accepting the transfer. Coordinator acceptance does not grant merge or Issue-closure authority beyond §5.3 and any separate exact Maintainer authorization.

## 6. Dispatch and checkpoints

A Coordinator checkpoint is a current navigation snapshot, not an ownership event. It MUST identify the Coordinator Session ID, exact effective Coordinator claim, current Coordinator generation and fencing token, raw server timestamp, live main SHA, queue/ownership inventory, blockers, unknowns, next actions and `Dispatch state: OPEN | PAUSED`.

**OPEN is queue eligibility, not proof of delivery.** It means a ready task may be assigned under the gates below. It does not mean a Worker was started, notified, or has accepted work. A Coordinator MUST NOT report a task as dispatched merely because it posted an Issue/PR comment, created a task card, or invoked a GitHub Actions workflow.

**Activation compatibility:** the legacy-transition rules in §4.2.1.1 govern any pre-activation Task Card, Dispatch or derived authorization that lacks generation provenance. Such records remain limited to their original exact Worker Session, task scope and lifetime under §3.7.3; every new post-activation Task Card/Dispatch/derived authorization MUST cite the current generation and exact Coordinator claim ID.

A new, missing, stale or invalid checkpoint defaults to PAUSED. After a fresh review, the Coordinator may keep Dispatch OPEN for a continuous parallel queue while all of these conditions hold:
- the Coordinator claim is valid and unexpired;
- the checkpoint's own `Checked at` matches its raw GitHub `created_at`;
- `Main SHA` equals live main;
- at least one concrete task is ready, bounded and dependency-clear;
- each proposed task is independent of active tasks or has an explicitly documented dependency order;
- no task/PR/branch/path conflict exists for the specific proposed assignment; and
- a Worker slot is available.

A merge-ready PR, a close-ready Issue or a Coordinator review action does not by itself close the dispatch gate. The Coordinator handles review/merge work concurrently with independent Workers. PAUSE the affected task for a task-specific Coordinator decision or dependency; PAUSE the global queue only for invalid Coordinator state, a genuine global blocker, exhausted safe capacity or an unresolved cross-task collision.

### 6.1 v3 manual dispatch and Worker lifecycle

A concrete dispatch is a bounded Task Card with one exact Dispatch ID, canonical task, acceptance criteria, allowed paths, expected PR/branch/HEAD/base, verification gates, specialist role and manual transport. The Coordinator records the card on the ledger and canonical task Issue. For manual transport its status is READY_FOR_MAINTAINER_START; this is not SENT, ACTIVE or proof that a chat exists. Dispatch independent ready tasks in parallel up to the configured Worker limit; each card must define one task/branch/PR ownership boundary and be checked against every active Worker path set.

**Precondition — verified Coordinator ownership:** before creating the Dispatch ID, Task Card, derived authorization or Worker prompt, the Coordinator MUST complete the claim-first sequence in §4.2 and cite the exact effective Coordinator claim, its generation and fencing token. A pending, malformed, timestamp-mismatched, expired, superseded or otherwise unverified claim/token makes the dispatch ineligible. The Task Card/Dispatch records both the Coordinator generation and exact claim comment ID as provenance; it does not duplicate claim timestamps, create a lease, or repair claim validity. The Task Card/Dispatch must be created after the Coordinator claim has passed §3.5 and the full-ledger ownership read-back. If the Coordinator claim later expires, an already-issued, valid, bounded Dispatch/authorization retains only the lifetime and scope explicitly defined in §3.7.3; expiry does not retroactively invalidate it or authorize a new dispatch.

The supported WebHarvest transport is **manual ChatGPT session start**:

- The Maintainer opens the new Worker chat and supplies the Task Card/Dispatch ID.
- ChatGPT cannot autonomously spawn or resume a separate chat session, message another chat, or guarantee background polling/wake-up. A later user turn is required to continue a waiting chat.
- GitHub Actions is not an agent runtime or session dispatcher. Copilot is not used as a Worker; any separately authorized Copilot use is orchestration-only.
- Do not claim delivery, execution or retry merely because a GitHub comment or workflow run exists.

The Worker follows one of two compact sequences:

**Write-capable task:**
1. **SESSION STARTED:** the new chat registers once on the configured ledger, includes the exact Dispatch ID and Dispatch acknowledgement: ACCEPTED in that same event, and completes the §1.1 server-ID/timestamp read-back. This is registration/receipt only, not ownership.
2. **COORDINATOR-DERIVED TASK AUTHORIZATION (default):** after reading back SESSION STARTED / ACCEPTED, the Coordinator MUST revalidate the standing Maintainer grant, its own valid claim, task readiness, path/resource ownership and scope. When the task is covered by the standing grant, it MUST immediately publish the exact-session `COORDINATOR AUTHORIZATION (DERIVED FROM STANDING MAINTAINER AUTHORIZATION)` on the canonical task Issue/PR, with every field required by §3.7.2. This derived event is the authority grant; it is not the task claim. No per-task Maintainer comment, user approval, acknowledgment or approval prompt is required. A direct task-scoped MAINTAINER AUTHORIZATION may be used when already present and valid. If no valid standing grant covers the task, or the task exceeds its scope/exclusions, stop and request only the necessary Maintainer decision.
3. **TASK CLAIM + PRE-EDIT VALIDATION:** after the exact-session derived or direct authorization is verified, the Worker posts one fresh task claim, stamps it in place, and completes the write-capable §3.8 pre-edit validator. The verified claim activates only the authorized ownership. Do not pause for a second Maintainer approval or routine user confirmation.
4. **CONTINUOUS EXECUTION + TERMINAL EVENT:** after entry validation is VALID, the Worker proceeds directly through implementation, exact-revision verification and substantive self-review without another approval pause. A pre-edit plan is not a second approval gate; apply §3.7.1 if a path-only amendment is needed. It follows §5.4 progress cadence, then runs the single §3.8 closeout validator and publishes exactly one terminal HANDOFF or DONE CLOSEOUT under §§5.5–5.6 and 13. A real blocker produces a non-terminal WORKER BLOCKED record; it does not release ownership.

**Strictly read-only audit:**
1. **SESSION STARTED:** same registration and exact Dispatch receipt as above.
2. **DISPATCH AUTHORITY:** no separate Maintainer authorization is required. The Coordinator-issued READ-ONLY Task Card is sufficient only when the Coordinator claim was valid when the Dispatch was issued and the Worker passes §3.8.1. The Worker may start or continue the exact audit after that Coordinator lease expires. This grants no write authority.
3. **TASK CLAIM + AUDIT ENTRY VALIDATION:** the Worker posts one fresh task claim, stamps it in place, and completes §3.8.1. The claim reserves only the audit task/session slot.
4. **AUDIT + TERMINAL EVENT:** after entry validation is VALID, complete the bounded audit and report evidence without pausing for another approval. Run the applicable closeout checks and publish one terminal HANDOFF or DONE CLOSEOUT with `PR: NONE`, `Branch: NONE`, `Paths: NONE`. A genuine blocker is a non-terminal WORKER BLOCKED record. Any proposed implementation requires a new separately authorized task.

Do not add a separate Worker ACK, SESSION ROUTED, routine SESSION STATUS: ACTIVE, or duplicate ownership checkpoint to this sequence. The Coordinator verifies the applicable path records and derives the Worker state; session telemetry is optional and never changes ownership. Use SESSION STATUS only for a material BLOCKED/WAITING condition that needs a durable update. Task progress, STALLED classification and WORKER BLOCKED are recorded on the canonical task Issue/PR, not as Coordinator/session-ledger ownership events.

The initial Coordinator dispatch record may use PREPARED followed by READY_FOR_MAINTAINER_START. A manual dispatch must never be labelled SENT or ACKNOWLEDGED; its Worker receipt is the exact Dispatch acknowledgement embedded in SESSION STARTED. Once the Worker claim and applicable entry validator (§3.8 or §3.8.1) pass, the Coordinator may record the dispatch as ACTIVE in its next normal checkpoint; no extra Worker event is needed.

A machine transport, automated cross-chat spawning/resumption, background polling, GitHub Actions agent runtime or Copilot Worker is outside this protocol's supported WebHarvest operation. Do not implement or imply one without a separately approved protocol revision and actual verifiable runtime capability.

A Worker without a direct Task Card may self-select only under the newest valid OPEN checkpoint and all existing readiness/ownership gates. A direct Maintainer assignment bypasses auto-selection only. For write-capable work it does not bypass independent authorization, fresh claim or §3.8 validation. For a strictly read-only audit, the Coordinator-issued Dispatch and §3.8.1 audit-entry validation apply; no separate Maintainer authorization is required.

After any ownership-changing operation, complete the single required read-back before editing or group-level changes. Never dispatch a Worker merely because a Coordinator lease is active or a slot is free.

### 6.2 Worker-slot capacity accounting

The project's `max_parallel_workers` limits concurrent Worker task assignments, not the number of non-terminal chat/session records.

Count one Worker slot as occupied when either:
- the session has a valid, unreleased Worker task claim (regardless of whether its latest session status is ACTIVE, IDLE, WAITING or BLOCKED); or
- the session has an explicit, concrete Worker task assignment and its latest non-terminal status is ACTIVE, WAITING or BLOCKED while it is completing the claim/readiness transition.

A Worker session whose latest status is IDLE, with no task assignment and no Worker task claim, consumes **no Worker slot**. It may remain non-terminal and may later resume in the same chat; the Coordinator must not close it, rewrite its status, or claim that the session itself has ended merely to recover capacity.

IDLE never releases an existing task/Issue/PR/branch claim. If an IDLE session still has a valid Worker task claim, that claim continues to occupy its task and Worker slot until valid HANDOFF, release, expiry or supersession. Worker-lease expiry releases the slot but does not free the underlying Issue, PR, branch or path.

Build capacity from the latest valid event per Session ID together with the complete Worker-claim ledger. Do not count every non-terminal Worker-routed session as an occupied slot. If a concrete task assignment or claim cannot be classified, reserve that session's slot and fail closed for that slot; do not alter its status or ownership. Record the counted sessions, exact claim IDs, task references and the resulting `occupied/max_parallel_workers` value in the checkpoint.

## 7. Session registry and event contract

The project-configured ledger is an append-only session registry and coordination journal, not a second task tracker. Task-specific claims, `WORKER PROGRESS`, `WORKER BLOCKED` and terminal closeouts remain on the canonical task Issue/PR. These task events are not session-ledger events and MUST NOT be added to `coordination.event_prefixes`.

The project profile's `coordination.event_prefixes` is an event-recognition allowlist for the ledger, not a mandatory event sequence that every session must publish. A new v3 chat requires one verified `SESSION STARTED` event under §1.1 and one terminal `SESSION HANDOFF` or `SESSION CLOSED` event under §10.

The generic event meanings are:

- `SESSION STARTED`: register the chat and, for a manual Worker dispatch, record its receipt.
- `SESSION ROUTED`: legacy v2 event retained only so existing history remains recognizable; MUST NOT be emitted or required by v3.
- `SESSION STATUS`: optional material session-state record; use for WAITING or BLOCKED when durable session-ledger visibility is needed. It is not an ownership event.
- `SESSION HEARTBEAT`: session telemetry only; never renews ownership.
- `SESSION HANDOFF`: terminal session transfer with exact successor/resource accounting.
- `SESSION CLOSED`: terminal session closure with explicit ownership accounting.

Every fully registered event carries the same Project ID and Session ID. For a v3 manual Worker dispatch, the exact Dispatch ID and Dispatch acknowledgement: ACCEPTED are fields of the one SESSION STARTED event; do not create a separate Worker ACK event. The session event is a receipt only. For write-capable work, the independently verified Maintainer authorization grants scope and the fresh claim activates the authorized ownership. For a strictly read-only audit, the Coordinator-issued Dispatch grants only the dedicated audit scope under §3.8.1; the fresh audit claim reserves that scope without changing canonical task or implementation ownership. The only temporary exception is the initial `SESSION STARTED` bootstrap record in §1.1: it begins with `PENDING_SERVER_ID` / `PENDING_SERVER_TIMESTAMP`, is stamped in place, and MUST be fully verified before the Coordinator derives any v3 session state beyond STARTED, issues an authorization, or accepts a claim. New v3 sessions do not emit `SESSION ROUTED`; existing v2 records remain historical evidence. An unresolved placeholder is invalid and grants no routing or ownership authority. Use raw GitHub server `created_at` for timestamp evidence. Session events do not declare or imply ownership lease expiry.

A Worker session registered while its Dispatch is PAUSED is classified IDLE from the live Dispatch state; no `SESSION ROUTED` or routine `SESSION STATUS: IDLE` event is needed. Explicit Coordinator recovery blocked by an active predecessor lease records non-terminal WAITING, never Worker/IDLE/CLOSED. The Coordinator inventories latest state per Session ID and reconciles every ACTIVE/WAITING resource claim against live Issues, PRs, branches and exact-head checks. Session heartbeat is never evidence of task progress.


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


### 10.1 Semi-automatic merge after verified green CI

For WebHarvest's explicitly enabled `SIMPLIFIED_SINGLE_ACCOUNT` operating mode, the Maintainer grants standing approval for the Coordinator to merge a task PR without requesting a separate per-PR approval when **all** conditions below are satisfied:

1. The Worker has completed the required implementation, substantive self-review, findings disposition and terminal handoff/closeout evidence.
2. The PR is open, non-draft, mergeable, based on the current intended base, and its exact current HEAD has not changed since verification.
3. Every required CI/security/validation check applicable to the changed paths has completed successfully on that exact HEAD. Pending, skipped, neutral, cancelled, missing or stale checks are not green.
4. No unresolved blocking review comment, known acceptance failure, scope violation, ownership conflict or material risk remains.
5. The merge operation is supported by the configured repository permissions and branch policy.

When all conditions pass, the Coordinator **SHOULD merge immediately** using the repository's configured merge method (or the established project default), then verify the resulting merged PR state and merge commit/base revision. Do not wait for a second account, a self-review approval, or another user turn. This standing approval is limited to routine task PRs satisfying every condition above; it does not authorize bypassing branch protection, required reviews/checks, or repository policy, nor merging when evidence is ambiguous.

If any condition is not met, keep the PR open and report the exact unmet condition. A changed HEAD invalidates prior exact-head CI evidence and requires fresh verification. The Maintainer may revoke or narrow this standing approval at any time. This rule is a semi-automatic operating default, not an irreversible repository setting.

## 11. Fail-closed scenarios

| Scenario | Required outcome |
|---|---|
| Effective lease is active | Without valid HANDOFF or independent Maintainer authorization naming the exact claim, explicit Coordinator recovery is WAITING and no replacement claim is allowed; with valid authority, only the authorized/named successor may claim after full read-back. |
| Active Coordinator lease with exact forced-takeover authorization | Only the exact named successor may claim after the independently authenticated authorization and claim are timestamped/read back; generation advances by exactly one. |
| Forced-takeover authorization missing, late, malformed, names wrong predecessor/successor, or lacks independent Maintainer provenance | Successor claim is invalid; no Coordinator writes; obtain a valid independent Maintainer event. |
| Two competing expiry-election successors | Earliest raw claim timestamp wins; equal timestamps use lower numeric comment ID; unknown ordering blocks both. |
| Conflicting forced authorizations for one predecessor | FENCING_BLOCKED; no successor claim or Coordinator writes until Maintainer reconciliation. |
| Stale Coordinator event/generation | Preserve event but reject it; it cannot renew, dispatch, alter queue state or publish an authoritative checkpoint. |
| Coordinator takeover while Worker PR/branch is open | Worker task/PR/branch/path ownership is unchanged; separate task-scoped transfer is required. |
| Manual GitHub-only concurrent writers | Logical fencing only; if complete read-back cannot establish one effective token, fail closed. No atomic single-writer guarantee. |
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

Use exactly one terminal event on the canonical task Issue/PR. A terminal event is either WORKER HANDOFF or WORKER CLOSEOUT with Outcome: DONE; do not publish both for the same terminal transition. WORKER BLOCKED is a non-terminal progress record under §5.6 and is not included here.

```text
WORKER HANDOFF

Project / Task: <project and canonical Issue>
Session ID: <exact Worker Session ID>
Dispatch ID: <exact Dispatch ID>
Task claim: <exact claim comment ID; raw timestamp and lease>
Maintainer authorization: <exact authorization comment ID, or NOT_APPLICABLE for qualifying read-only audit>
Outcome: HANDOFF
Transferred to Session ID: <exact Coordinator or separately authorized successor Session ID, or UNASSIGNED — released for election>
PR: <#number — OPEN, UNMERGED, or NONE>
Branch: <exact branch, or NONE>
Final / audited HEAD: <full SHA; live PR/branch HEAD or audited main SHA>
Base: <default branch @ full SHA>
Changed paths: <complete authorized path list, or NONE for read-only audit>
Pre-edit / audit-entry validation: VALID — <evidence comment/link>
Closeout validation: VALID — <evidence and exact-head/audit-base check links>
CI: <each applicable check, run ID, exact SHA and result>
Open risks / blockers: <explicit list or NONE>
Next Coordinator action: <one concrete action>
Merge authority: NONE
Issue closure authority: NONE
```

A HANDOFF either transfers only the named task/PR/branch/path resources to the named successor or explicitly releases them as `UNASSIGNED — released for election` under §3.2(4). It does not renew or transfer the project-wide Coordinator lease. If the task is implemented/audited but resources remain open for review or Coordinator action, use Outcome: HANDOFF, not DONE. Preserve the PR and Issue open unless a separate authorized Coordinator/Maintainer action closes them. A read-only audit normally uses HANDOFF to return its report to the Coordinator; it does not claim that the canonical audit Issue is complete or closed.

A completed task with no remaining owned resources may use this terminal form:

```text
WORKER CLOSEOUT

Project / Task: <project and canonical Issue>
Session ID: <exact Worker Session ID>
Dispatch ID: <exact Dispatch ID>
Task claim: <exact claim comment ID; raw timestamp and lease>
Maintainer authorization: <exact authorization comment ID, or NOT_APPLICABLE for qualifying read-only audit>
Outcome: DONE
PR: <NONE or exact PR and verified merged/closed state>
Branch: <NONE or exact branch and final SHA>
Final HEAD: <full SHA or NOT_APPLICABLE>
Base: <default branch @ full SHA or NOT_APPLICABLE>
Changed paths: <complete path list, or NONE for read-only audit>
Acceptance: <each criterion and evidence>
Pre-edit / audit-entry validation: <VALID and evidence>
Closeout validation: VALID — <evidence>
CI: <each applicable check, run ID, exact SHA and result, or NOT_APPLICABLE with reason>
Open risks / blockers: NONE
Next Coordinator action: <NONE or one concrete non-ownership action>
Merge authority: NONE | <exact separate authorization>
Issue closure authority: NONE | <exact separate authorization>
```

A WORKER BLOCKED record is non-terminal and must state the exact blocker, evidence, effective claim and expiry, preserved resources, unblock owner, next action and next review point. It must not claim transfer, release or DONE. The Coordinator records STALLED only under §5.5; it does not alter the Worker claim or session lifecycle.

For qualifying read-only audits, the HANDOFF/CLOSEOUT task fields use `PR: NONE`, `Branch: NONE`, and `Changed paths: NONE`; the audit report and live-base SHA remain required evidence.

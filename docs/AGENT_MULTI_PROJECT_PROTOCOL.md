# Multi-Project Agent Coordination Protocol

**Protocol version:** 2  
**Purpose:** The single normative source for project-neutral agent session lifecycle, ownership, routing, recovery, dispatch, handoff and closeout.  
**Project adapter:** The selected project's profile and local operating documents supply only repository/provider-specific values and procedures.

This document is authoritative for the general rules. Project-specific documents MUST link here rather than restate or redefine its state machines, claim eligibility, lease validity, recovery or ownership-transfer rules. If a local adapter conflicts with this document, this document wins; the adapter must be corrected.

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

1. On the configured project session ledger, post one `SESSION STARTED` event using `Session ID: PENDING_SERVER_ID` and `Started at: PENDING_SERVER_TIMESTAMP`. Include the project ID, canonical `PROJECT_REF`, invocation mode, task reference (or `NONE`), and `Status: STARTED`. This bootstrap event is not a claim and grants no task, branch, PR or lease ownership.
2. Fetch that exact comment through the raw GitHub REST API. Read its immutable numeric comment ID and raw `created_at`; do not rely on a typed connector projection if it omits either field.
3. Derive the canonical Session ID as `<project.id>:session:gh-comment:<comment-id>`. For WebHarvest the format is `web-harvest:session:gh-comment:<comment-id>`. The GitHub comment ID is the server-issued identity seed; it is stable and unique within the project repository.
4. Edit the same `SESSION STARTED` comment, replacing the placeholders with the derived Session ID and the exact raw `created_at` UTC timestamp. Fetch the comment again and verify its ID, project/repository, author, unchanged raw `created_at`, Session ID and declared start time.
5. Only after this read-back may the session record its routing decision or attempt a claim. Use this same Session ID for every later event in this chat.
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

- Repository and canonical task/Issue, with a precise objective and allowed path/resource scope.
- Exact Dispatch ID and Task Card reference/version when applicable.
- Predecessor task owner Session ID and exact effective predecessor claim comment ID; use `NONE` only when no predecessor task claim ever existed. Do not substitute the Coordinator session/claim for a task owner.
- Exact successor Worker Session ID. A selector, role, username, or “next Worker” is insufficient.
- Current live base/default-branch SHA and, for existing work, exact PR number, branch name and HEAD SHA. State `PR: NONE` and `Branch: NONE` explicitly when no such resources exist.
- Explicit authorization scope, prohibited actions, merge authority, and whether task ownership alone or specific existing PR/branch/path resources are transferred.
- `Authorization timestamp: PENDING_SERVER_TIMESTAMP`, author/authority, and status.

The authorization itself MUST use the two-phase server timestamp procedure in §3.5: publish the pending event, read its raw GitHub `created_at` by exact comment ID, update that same comment with the immutable timestamp, then read it back and verify the same ID, author, timestamp, successor identity and scope. The authorization is eligible only after this verification. The successor claim MUST be a separate later comment whose raw `created_at` is later than the authorization's raw `created_at`.

The authorization must state one of these predecessor conditions explicitly:

- `Predecessor task owner: NONE` and `Predecessor claim: NONE` for a first assignment where no task claim exists; or
- the exact predecessor Session ID and effective claim ID being superseded/transferred.

A project-wide Coordinator claim or lease is never a predecessor task claim and never grants task, PR, branch or path ownership. Only an independently authenticated Maintainer authorization or valid owner HANDOFF can establish the task transfer described here. A Coordinator's role does not itself permit it to issue a Maintainer authorization; the Coordinator must independently pass the author-authenticity check above. Lease expiry alone is not a transfer.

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

### 6.1 Dispatch delivery and acknowledgement

Every concrete assignment MUST have one append-only DISPATCH STATUS event on the project ledger and a matching reference on the canonical task Issue/PR. The first event creates a Dispatch ID; use its GitHub comment ID as that ID in every later event. It MUST include the Coordinator Session ID and claim, task/Issue, task-card reference and version or exact text, target role, target Worker Session ID or NEW_SESSION_REQUIRED, expected base/main SHA, expected existing PR/branch/HEAD where applicable, changed-path boundaries, acceptance criteria, required verification gates, transport, acknowledgement deadline and current status.

The initial event MUST use Status: PREPARED and Dispatch ID: THIS_COMMENT. After GitHub creates it, use the raw comment ID as the Dispatch ID in all subsequent status events and task-thread references. Each subsequent status is a new comment; never edit an earlier event to change its historical status. Stamp the event time using the two-phase server timestamp procedure in Section 3.5.

Minimum event fields:
- Dispatch ID (THIS_COMMENT for the initial event; otherwise the original comment ID)
- Status and Event time
- Coordinator Session ID and exact Coordinator claim comment
- Task/Issue and exact task-card reference
- Target role and target Worker Session ID, or NEW_SESSION_REQUIRED
- Expected main/base SHA; existing PR, branch and HEAD if applicable
- Changed-path boundaries, acceptance criteria and required verification gates
- Transport and acknowledgement deadline
- Receipt ID for SENT; Worker Session ID and claim reference for ACKNOWLEDGED/ACTIVE
- Evidence, blocker or next action

Use these statuses in order where applicable:
- PREPARED: the Coordinator has validated ownership/readiness and written the complete bounded task card. This is not delivery.
- SELF_SELECTED: a Worker selects a task from the newest valid OPEN checkpoint, records that exact checkpoint and Coordinator claim plus the task/path-readiness evidence, then proceeds to claim it. This is the self-selection path, not transport delivery.
- READY_FOR_MAINTAINER_START: the configured transport requires a person to open a new ChatGPT/Codex session and provide the task card. The Coordinator MUST tell the Maintainer exactly how to start it. Do not label this SENT or DISPATCHED.
- SENT: a configured machine transport has accepted the dispatch and returned a durable receipt identifying the receiving agent/session or queue item. Record the transport, receipt ID and delivery timestamp. A GitHub comment, workflow run, or Actions dispatch is not a receipt unless the configured adapter contract proves that it delivered the task to an agent runtime.
- ACKNOWLEDGED: the intended Worker has read and accepted the exact Dispatch ID, posted the acknowledgement on the canonical task Issue, and identified its Session ID, role, task, expected SHA and dispatch reference. A claim alone is not acknowledgement; an acknowledgement alone is not an ownership claim.
- ACTIVE: the Worker acknowledgement is present, its claim is valid under Sections 3 and 5, and the Coordinator has read back the claim, task, branch/PR and exact current HEAD.
- BLOCKED, FAILED, TIMED_OUT or CANCELLED: record the reason, evidence, responsible party and smallest next action. These statuses do not themselves release any task, Issue, PR, branch or path ownership.

A manual-session adapter MUST stop at READY_FOR_MAINTAINER_START until the Maintainer starts the session. The new Worker session must receive the Dispatch ID and canonical task reference, then acknowledge that exact dispatch before implementation. The Coordinator may report dispatch completion only after ACKNOWLEDGED and ACTIVE have been verified.

A machine transport may use GitHub Actions only if an installed agent runner actually consumes the task and returns a verifiable receipt and Worker acknowledgement. Workflows that only comment, rebase branches, or run CI are not agent dispatchers. If no such adapter is configured, declare the transport as manual and do not imply background wake-up, cross-chat messaging, or automatic retry.

At the acknowledgement deadline, the Coordinator records TIMED_OUT and performs a fresh ownership read. It MUST NOT silently create a duplicate Worker, take over an open PR/branch, or treat timeout/lease expiry as HANDOFF. Reassignment still requires the exact ownership-transfer authority and fresh claim required by Section 5.2. If the task has no existing resources and no valid Worker claim, it may be offered again only after the previous dispatch is explicitly closed and a fresh readiness check passes.

A Worker without a direct task may self-select only from the newest valid OPEN checkpoint matching the currently effective Coordinator claim. Before creating its task claim, it MUST record a DISPATCH STATUS event with Status: SELF_SELECTED, the exact checkpoint comment ID, Coordinator claim, task reference, changed-path/readiness evidence and expected main SHA. Missing, stale, malformed, superseded or PAUSED means fail closed; never fall back to an older OPEN checkpoint. A direct Maintainer task assignment bypasses only auto-selection, not existing ownership, readiness or changed-path checks.

After any ownership-changing operation, perform the complete read-back before dispatch or group-level changes. Never dispatch a Worker merely because a Coordinator lease is active or a slot is free.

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

Every fully registered event carries the same Project ID and Session ID. The only temporary exception is the initial `SESSION STARTED` bootstrap record in §1.1: it begins with `PENDING_SERVER_ID` / `PENDING_SERVER_TIMESTAMP`, is stamped in place, and MUST be fully verified before `SESSION ROUTED` or any claim. An unresolved placeholder is invalid and grants no routing or ownership authority. Use raw GitHub server `created_at` for timestamp evidence. Session events do not declare or imply ownership lease expiry.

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
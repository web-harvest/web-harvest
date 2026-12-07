# WebHarvest Coordinator Memory Adapter

**Generic protocol:** [Multi-Project Agent Coordination Protocol](AGENT_MULTI_PROJECT_PROTOCOL.md)  
**Project profile:** [`.agent/project.yml`](../.agent/project.yml)  
**WebHarvest coordination ledger:** [Issue #680](https://github.com/web-harvest/web-harvest/issues/680)  
**This file:** WebHarvest-specific ledger adapter and recovery details. It is not the reusable protocol for other projects.

## 1. Purpose

Every WebHarvest Coordinator session must be initialized with `PROJECT_REF=https://github.com/web-harvest/web-harvest` and must resolve `.agent/project.yml` before using this adapter. The reusable, project-neutral routing rules are in [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md).


A Coordinator must not depend on its own model memory, previous chat transcript, hidden context, or a hand-written summary supplied by the maintainer. It must externalize operational memory to GitHub so that a replacement Coordinator can reconstruct the work accurately after a chat is lost, compacted, rate-limited or restarted.

The goal is not to preserve every thought. Preserve the minimum durable information needed to answer:

1. What are the governing instructions and accepted decisions?
2. What is the live state of the repository now?
3. Who owns each active piece of work?
4. What changed since the last checkpoint?
5. What is blocked, unknown, or waiting for evidence?
6. What is the safest next action?

A new Coordinator must be able to resume without asking the maintainer to repeat repository context or trusting the previous conversation.

## 2. Memory architecture and authority

Use four distinct layers. Never merge them into one manually maintained status document.

| Layer | Stores | Authority |
|---|---|---|
| A. Stable policy and project decisions | `AGENTS.md`, this workflow, role catalog, accepted roadmap/architecture decisions and durable docs | Governs how work is done and what product decisions are accepted |
| B. Live work state | GitHub Issues, PRs, branch refs, commits, changed-file sets, reviews and Actions/check results | Authoritative for current work ownership, code state and verification |
| C. Coordinator event journal | Append-only comments on [Issue #680](https://github.com/web-harvest/web-harvest/issues/680) | Durable session claims, checkpoints, cross-session decisions and handoffs; a navigation aid, not a replacement for Layer A or B |
| D. Conversation context | Current ChatGPT transcript and temporary reasoning | Ephemeral convenience only; never authoritative and never required for recovery |

**Precedence:** accepted repository policy/decisions → live GitHub objects → latest valid #680 checkpoint as a navigation hint → chat context. A lower layer cannot overrule a higher one.

Do not create a second manual copy of the complete open Issue/PR queue. That copy would become stale and conflict with GitHub. #680 records an inventory timestamp, main SHA, useful counts, active assignments, blockers, decisions, links and next actions; the detailed state remains in the canonical Issues/PRs/branches/checks.

## 3. The permanent Coordinator ledger

[Issue #680](https://github.com/web-harvest/web-harvest/issues/680) is a permanent operational anchor, not an ordinary implementation issue.

- Keep it open while this coordination protocol is used.
- Do not close it when #678 or a future implementation PR is merged.
- Coordinator events are top-level comments and are append-only.
- Never edit prior checkpoint comments to make history look cleaner. Correct an error by posting a new event that links the superseded comment.
- Do not put credentials, tokens, private keys, personal data or secrets in the ledger.
- Do not paste large issue bodies, diffs or logs into it; link to their canonical GitHub locations.
- Workers record task claims, progress and closeout on their canonical task Issue/PR. The Coordinator records only the cross-session summary in #680.

Every Coordinator comment must begin with one of these exact event names:

- `COORDINATOR CLAIM`
- `COORDINATOR HEARTBEAT`
- `COORDINATOR CHECKPOINT`
- `COORDINATOR HANDOFF`
- `COORDINATOR CLAIM WITHDRAWN`

A recovery checkpoint is a `COORDINATOR CHECKPOINT` with `Recovery: yes`.

## 4. Mandatory Coordinator startup and recovery algorithm

Run this sequence whenever the project-aware router assigns or resumes Coordinator mode. Every chat uses the same universal wake-up prompt and supplies PROJECT_REF; SESSION_MODE defaults to auto. A task reference/card routes to Worker. With no task, auto mode attempts Coordinator election only when no valid lease exists; while a valid lease exists, new auto sessions route to Worker. A Worker without a task may self-select only when the newest checkpoint is explicitly OPEN, matches the currently valid Coordinator Session ID and exact claim comment, the Coordinator lease remains valid, `Checked at` matches its server `created_at` and is within the configured heartbeat interval, `Main SHA` equals live main, and a Worker slot is available; otherwise remain unclaimed. Never use separate Coordinator and Worker prompts.

### Step 1 — load the contract

The universal router selects the branch below from SESSION_MODE, verified same-chat identity, task references and the project lease. With SESSION_MODE=auto, no task reference and no active lease means an election attempt; an active lease routes a new chat to Worker. A task card/reference routes to Worker unless it conflicts with an explicit mode, in which case stop and clarify. A Worker auto-selection attempt is gated by the latest valid #680 checkpoint; missing, stale or `PAUSED` dispatch state prohibits self-selection.

Read the current versions from the WebHarvest anchor repository's `main`:

1. `AGENTS.md`
2. `docs/AGENT_WORKFLOW.md`
3. `docs/AGENT_COORDINATOR_MEMORY.md`
4. `docs/AGENT_ROLES.md`
5. `docs/AGENT_SESSION_START.md`
6. `.agents/skills/webharvest-agent/SKILL.md`
7. Roadmap Issue #1 and its current Release Stabilization Gate.

Read the target issue/PR and linked decisions before proposing implementation. Do not assume a copied Project instruction or a chat transcript is current.

### Step 2 — inspect the ledger and Coordinator lease

1. Fetch Issue #680 and all its comments (paginate to the end).
2. Read comments newest-to-oldest to find the latest valid Coordinator event, then read the active claim/heartbeat chain it refers to.
3. Identify the current Coordinator session ID, lease expiry, latest checkpoint and any explicit handoff/withdrawal.
4. If a different Coordinator has an unexpired lease and has not handed off, do not run a second Coordinator. A new SESSION_MODE=auto chat routes to Worker under the normal dispatch gate. A replacement explicitly requesting `SESSION_MODE=resume` with `SESSION_REF=latest-coordinator` must resolve the predecessor, then enter non-terminal `WAITING_FOR_COORDINATOR_LEASE`: do not claim, route as Worker or write group state while the lease is active. Publish the exact effective claim, owner Session ID and server-derived expiry in SESSION STATUS; keep the same chat open. On the next user turn in that chat, re-read the full ledger. If the lease remains active, refresh WAITING; if it expired without a later claim or named successor, attempt a fresh claim using the waiting session's Session ID. Do not rely on background execution or a timer. Only a separate, explicit maintainer authorization naming the exact predecessor claim permits early transfer.
5. If no active Coordinator lease exists because the prior claim expired without a named successor, or because a valid HANDOFF releases it as `UNASSIGNED — released for election`, an eligible SESSION_MODE=auto chat with no task may attempt election; SESSION_MODE=coordinator may also attempt a claim. A HANDOFF naming a particular successor transfers only to that exact Session ID; other sessions must follow the successor's claim chain and must not claim on its behalf. A same-chat Coordinator keeps its Session ID but must post a fresh CLAIM after lease expiry. A replacement chat creates a new Session ID and references its predecessor with SESSION_REF.
5a. If continuing in the same chat, do not set SESSION_REF: retain the verified Session ID and use the normal PROJECT_REF-only invocation. If the same-chat Coordinator lease expired, post a fresh CLAIM with the same Session ID and a new claim event; re-read #680, verify the claim won, and only then perform group-level writes.
5b. In a new chat replacing the Coordinator, use `SESSION_MODE=resume` and `SESSION_REF=latest-coordinator` (or the exact predecessor Session ID) to resolve the last valid claim chain from #680. Create a new Session ID. If the predecessor's claim expired without a named successor, or its valid HANDOFF names this new Session ID or `UNASSIGNED — released for election`, the replacement may attempt a claim. If HANDOFF names another Session ID, follow that successor's claim chain and stop unless the effective owner later hands off to this session or the maintainer explicitly authorizes transfer from the exact effective claim. An active lease without HANDOFF means wait as `WAITING_FOR_COORDINATOR_LEASE` as described in Step 4; do not terminate or route as Worker. A separate explicit maintainer authorization naming the effective predecessor claim permits early transfer.
5c. For a replacement Worker, use `SESSION_MODE=resume` with `SESSION_REF=task-owner` and exactly one `TASK_REF`, or the exact predecessor Session ID plus TASK_REF. Resolve the predecessor and current branch/head from the canonical task Issue/PR. Do not edit the existing branch until a valid owner HANDOFF or a separate explicit maintainer transfer authorization is recorded on that task.
6. ONLY after Steps 4–5 establish an eligible claim path, post a new CLAIM. Re-read the complete ledger and confirm this is the winning, unexpired claim before any group-level write. If Step 4 selected WAITING, keep the same session open and defer Step 6 until a later user turn revalidates the ledger and proves the lease expired or a valid handoff/authorization permits election. Do not terminate the recovery session merely because the lease is currently active. If using early transfer, the new claim must record the separate maintainer authorization and `Supersedes claim comment: #680 comment <effective predecessor claim ID>`. A HANDOFF addressed to another Session ID is not a transferable vacancy.
7. If comments/timestamps cannot be read or claim order cannot be established, stop coordination writes. Do not pretend the lease is exclusive.

A valid HANDOFF or CLAIM WITHDRAWN closes only the exact claim comment it names; its Session ID must match that claim. A checkpoint alone never closes or renews a lease. A COORDINATOR HEARTBEAT renews only the exact claim comment it references, only when posted before that claim's effective expiry, and only when its event timestamp and new expiry validate.

### Step 3 — validate the last checkpoint

Treat the latest checkpoint as a map, not as evidence that the facts are still true.

- Fetch current `main` and compare its SHA with the checkpoint.
- Re-fetch every PR listed as active: current state, draft status, base/head refs, exact head SHA, changed files, review findings and Actions/check results.
- Re-fetch task Issues and their latest comments for every active Worker assignment.
- Re-check the relevant branch refs and compare against PR head SHAs.
- Re-check blockers, dependencies and linked work where a status transition would change task selection.

If `main` advanced, the previous queue snapshot is stale: rebuild the complete current inventory. If a PR head changed, all previous exact-head CI evidence for that PR is invalid. If only a particular issue changed, revalidate that item and any dependent task.

### Step 4 — reconstruct the live queue efficiently

The Coordinator must know the full open PR inventory and the full open Issue inventory, but does not need to load every historical discussion into the context window.

1. Enumerate all open PRs and all open Issues, following every pagination cursor/page until complete.
2. For every open PR, obtain its associated issue (if any), state/draft flag, base/head branch and SHA, changed-file list, latest material comment/review and current exact-head checks.
3. Build the group ownership map: `Issue → PR → branch/head SHA → changed paths → owner + Session ID → status → next action`.
4. Read the full body/comments of only the relevant candidate Issues, linked blockers/dependencies, active task claims and any issue whose state is unclear.
5. Identify duplicates, superseded work, missing PR-to-Issue links, abandoned claims, stale drafts, merge-ready PRs and tasks already active in another session.
6. Record counts with the timestamp and query scope. Counts are snapshots, not a substitute for the actual list.
7. Never conclude that a task is unowned merely because it has no assignee or no recent chat message. An open PR is active ownership.

### Step 5 — publish a recovery checkpoint before dispatch

Once the inventory is verified, append a `COORDINATOR CHECKPOINT` to #680 with `Recovery: yes` when this is a replacement/restarted Coordinator. Include the exact current `main` SHA, UTC inventory time, queue counts, active assignments, blockers, material decisions, unknowns and next actions.

Only after publishing this checkpoint may the Coordinator dispatch new work or make group-level scheduling decisions. Set `Dispatch state: OPEN` only when the closeout-first gate is clear; otherwise record `PAUSED` and its reason. A Worker without a task may self-select only when all canonical dispatch-gate checks pass: the newest #680 checkpoint matches the currently valid Coordinator Session ID and exact claim comment; the Coordinator claim/lease is valid; `Checked at` matches the checkpoint comment's GitHub `created_at` within five minutes and is within the profile heartbeat interval; `Main SHA` equals live `main`; the checkpoint says `Dispatch state: OPEN`; and a Worker slot is available. Missing, malformed, stale, superseded or `PAUSED` means no self-claim or branch; never fall back to an older `OPEN` checkpoint.

## 5. Coordinator lease and claim-race protocol

The Coordinator lease serializes group-level coordination as far as GitHub comments can reasonably support. It is not a distributed mutex.

### Claim format

```text
COORDINATOR CLAIM

Session ID: <stable unique session ID>
Claimed at: <UTC ISO-8601 matching this comment's server created_at>
Lease until: <UTC ISO-8601; normally four hours>
Role: COORDINATOR
Purpose: <bounded coordination responsibility>
Main SHA observed: <full SHA>
Latest checkpoint read: <comment URL or “none”>
```

### Heartbeat format

```text
COORDINATOR HEARTBEAT

Session ID: <same stable session ID>
Claim comment: #680 comment <exact CLAIM comment ID>
Started at: <original session start; informational only>
Heartbeat at: <UTC ISO-8601 matching this comment's server created_at>
Lease until: <UTC ISO-8601; normally four hours after server created_at>
Main SHA: <full SHA>
Progress: <acceptance items completed, exact links/SHAs/check results>
Next action: <one bounded action>
```

A heartbeat must reference the exact claim it renews. It must be posted before that claim expires. A checkpoint or a heartbeat referring to an older/superseded claim cannot renew a different claim.

Use a stable session ID for the lifetime of one chat, for example `coordinator-20261206T164858Z`. Do not reuse another chat's ID.

### Lease rules

- Default lease duration is four hours.
- For a long-running active session, append an evidence-bearing HEARTBEAT at least once per configured hour and before expiry. Include the exact `Claim comment` ID, `Heartbeat at`, new `Lease until`, main SHA, completed work/evidence and next action. Do not renew after the old lease has expired; post a fresh CLAIM instead.
- Append HANDOFF before voluntarily ending the session, switching this chat to Worker mode, or transferring the Coordinator role.
- A session that has lost its chat cannot renew its lease. A replacement may take over only after the predecessor lease expires without a named successor, a valid HANDOFF explicitly releases the claim as `UNASSIGNED — released for election`, a valid HANDOFF names this replacement Session ID, or the maintainer separately authorizes transfer from the exact currently effective claim. A HANDOFF naming a different successor is not an open election; follow that successor's claim chain and do not claim on its behalf.
- Same-chat continuation is preferred: retain the existing Coordinator Session ID and validate its current lease. Do not create a replacement Coordinator chat just to refresh context.
- A replacement Coordinator chat uses a new Session ID and `SESSION_REF=latest-coordinator` (or the exact predecessor Session ID). This is a lookup only; never reuse the predecessor's identity. Follow a HANDOFF only when its `Transferred to Session ID` matches this replacement ID or is `UNASSIGNED — released for election`; if it names another ID, follow that successor chain and do not steal the role. For Worker replacement, use `SESSION_REF=task-owner` with one canonical TASK_REF (or exact predecessor ID plus TASK_REF), following §9's ownership-transfer rule.
- An expired Coordinator lease permits the next eligible auto-routed session to attempt election (or an explicitly requested Coordinator session to claim); it does not transfer any Worker task, branch or PR ownership. A resumed Coordinator must reacquire the lease before group-level writes.
- No Worker claim expires into Coordinator ownership. Worker ownership remains governed by the canonical task Issue, open PR and branch evidence.

### Timestamp integrity

GitHub's server-side issue-comment `created_at` timestamp is authoritative. `CLAIM` uses `Claimed at`; `HEARTBEAT` uses `Heartbeat at` and must reference the exact claim comment it renews; `CHECKPOINT` uses `Checked at`; `HANDOFF` and `CLAIM WITHDRAWN` use `Ended at`/`Withdrawn at`. Each declared event time must match that comment's `created_at` within five minutes. A persistent `Started at` records original session start and is never compared with later events. A declared `Lease until` must match `created_at + configured lease duration` within five minutes. A heartbeat is valid only when posted before the current claim expiry; a late heartbeat cannot revive it. Checkpoints never renew leases. Missing/malformed event time, claim reference or expiry cannot establish/renew a lease; retrieve the server timestamp if omitted, otherwise stop ownership-changing writes. Session IDs are opaque and their embedded timestamps are not lease evidence. Future-dated or materially inconsistent event/expiry values invalidate that event for routing. An invalid claim cannot block recovery or consume a Worker slot, but an open PR/unique unmerged branch remains occupied regardless of claim validity or expiry.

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


### Simultaneous claims

GitHub issue comments are not atomic compare-and-swap locks. After posting a claim:

1. Fetch all #680 comments again.
2. Compare all overlapping Coordinator CLAIM events by server `created_at`; use the lower numeric comment ID only when two available timestamps are equal. If `created_at` is omitted, fetch raw GitHub comment metadata; if it remains unavailable, lease validity cannot be established and both sessions stop ownership-changing writes.
3. The earliest valid claim wins among claims that overlap in time. A later heartbeat can renew only its own referenced claim and only before that claim expires; it cannot resurrect an expired claim or displace a successor that already won. The sole exception is a successor claim that records separate explicit maintainer authorization and names the exact predecessor claim it supersedes; this is not an ordinary first-claim race.
4. If ordering is ambiguous, both sessions stop coordination writes and the maintainer resolves the conflict.
5. Never infer that a claim won merely because the post-comment request returned successfully.

A replacement Coordinator must not silently overwrite an unexpired lease. A checkpoint is not a handoff. Early transfer requires a separate explicit maintainer direction naming the predecessor; record the authority and both claim IDs in the successor claim.

## 6. Checkpoint and handoff cadence

Append a checkpoint when it materially helps another session resume. Required points:

- after the initial live inventory and successful Coordinator claim;
- after merging or closing a PR/Issue that changes queue ownership or dependencies;
- after assigning, reassigning or closing a Worker task;
- after a material architecture/product/process decision;
- when `main` advances and affects the active queue;
- after a blocker appears or is removed;
- before a long context transition, model/context compaction, or any planned pause.

Append a HANDOFF before ending the Coordinator session, including when there are no active Workers. Do not wait until the chat is almost out of context.

Avoid noisy comments: do not post a heartbeat/checkpoint for every read-only tool call or repeated poll. Group observations into one evidence-backed checkpoint.

## 7. Required checkpoint template

```text
COORDINATOR CHECKPOINT

Session ID: <session ID whose Coordinator lease is currently valid>
Coordinator claim comment: #680 comment <exact CLAIM comment ID>
Checked at: <UTC ISO-8601 matching this comment's server created_at>
Recovery: <yes/no>
Main SHA: <full SHA>
Inventory: <open PR count>; <open Issue count>; checked at <UTC timestamp>
Ledger: #680 comment <ID/URL>; lease until <UTC ISO-8601>
Dispatch state: <OPEN | PAUSED>
Dispatch reason: <required when PAUSED>

Queue changes since previous checkpoint:
- <merged/closed/reopened/created item + exact link + evidence>
- <or “none observed”>

Active Worker assignments:
- Issue #N | role | worker/session | PR/branch | exact head SHA | paths | state | next action
- <or “none”>

PRs requiring Coordinator action:
- PR #N | exact head SHA | checks/reviews | action and evidence
- <or “none”>

Blockers / dependencies:
- <item | blocking condition | owner | unblock evidence>
- <or “none known”>

Decisions:
- FACT: <statement + source link>
- INFERENCE: <statement + evidence + confidence>
- PROPOSAL: <proposal + pending decision/approval>
- UNKNOWN: <precise unknown + how to resolve>

Next actions (ordered):
1. <action + canonical link + responsible role>
2. <action + canonical link + responsible role>
3. <action + canonical link + responsible role>

Stale evidence / limitations:
- <what is not verified, missing tool access, or SHA invalidation>
- <or “none known”>
```

Do not copy the full open queue into this comment. List active assignments and items needing Coordinator action; link to GitHub search queries or PRs for the rest.

## 8. Required handoff template

```text
COORDINATOR HANDOFF

Session ID: <predecessor session ID>
Claim comment: #680 comment <exact CLAIM comment ID being released>
Transferred to Session ID: <exact successor Session ID, or UNASSIGNED — released for election>
Ended at: <UTC ISO-8601 matching this comment's server created_at>
Final main SHA observed: <full SHA>
Last checkpoint: <comment URL>
Lease: released

Work completed:
- <action + Issue/PR/commit/check links>

Current ownership:
- <Worker / Issue / PR / branch / SHA / paths / status>
- <include every active assignment, or “none”>

Open Coordinator actions:
- <ordered next actions with exact links>
- <include exact-head CI/review work still required>

Decisions and constraints:
- <accepted decision and source>
- <pending proposal or maintainer decision>
- <unknowns that must be revalidated>

Recovery instructions:
1. Read current main policy and this memory protocol.
2. Read #680 from latest event backward and validate lease/handoff.
3. Rebuild live PR/Issue/branch/check state; do not trust this snapshot blindly.
4. Publish a recovery checkpoint before dispatch.
```

The HANDOFF releases only the exact claim it names. Use `Transferred to Session ID: UNASSIGNED — released for election` when no successor is known. A `COORDINATOR CLAIM WITHDRAWN` event must name the exact losing claim comment, Session ID, withdrawal time, winning claim comment and reason. If the session ends unexpectedly, no handoff is implied: the last CLAIM/HEARTBEAT remains visible and the next Coordinator follows the expiry/recovery procedure.

### Claim withdrawal format

```text
COORDINATOR CLAIM WITHDRAWN

Session ID: <losing session ID>
Claim comment: #680 comment <exact losing CLAIM comment ID>
Winning claim comment: #680 comment <winning CLAIM comment ID>
Withdrawn at: <UTC ISO-8601 matching this comment's server created_at>
Reason: <claim race or explicit cancellation>
```

A withdrawal closes only the named losing claim; it cannot release a different claim from the same or another Session ID.

## 9. Worker contract and Coordinator/Worker boundary

Workers do not write group-level Coordinator checkpoints unless explicitly asked to take over the Coordinator role after a handoff.

Every Worker must:

1. Read the task card, canonical task Issue, its comments and all linked PRs.
2. Revalidate current `main`, issue state, ownership and changed-file conflicts.
3. Create a stable Session ID once for this Worker chat (role + task reference + UTC start + short unique suffix). Before editing, claim the canonical task Issue with `Session ID`, role, `Claimed at`, `Lease until`, branch, expected paths and acceptance scope. Every progress comment names the exact claim comment ID it extends, records event time, new lease expiry, exact head SHA and evidence. Reuse the Session ID for this chat's sequential tasks.
4. Own one bounded task/PR at a time; do not take a second issue to fill idle time.
5. Update the task Issue/PR with meaningful checkpoints, Session ID, specialist role, exact branch/head SHA, changed paths, actual test commands/results, exact-head CI, blockers and next action.
6. Before ending, post a `WORKER CLOSEOUT` on the task Issue/PR. State `Outcome: DONE | BLOCKED | HANDOFF`, Session ID, predecessor/successor IDs when transferred, exact claim comment ID, branch/PR/head SHA, completed and remaining acceptance criteria, exact-head CI evidence, risks and next action. State `Worker lease: released` when the task is terminal and the chat will not continue active work. A HANDOFF must name the exact successor Session ID; a HANDOFF to another successor does not authorize a different replacement chat. A maintainer-authorized transfer must record the authorization and exact branch/head. A new task may be claimed by the same chat only after the prior task's claim is explicitly released.
7. Never transfer another Worker’s branch/PR without explicit owner handoff or maintainer direction. The handoff must identify the previous and new Session IDs; the new session creates its own ID and claim.

The Coordinator verifies Worker closeout against live GitHub state. A Worker saying “done” in chat is not completion evidence.

### 9.1 Progress quality, stall handling and delivery throughput

A lease is an ownership/routing mechanism, not evidence that work is progressing. Require an evidence-bearing update at least once per 60-minute heartbeat interval. Each update records acceptance criteria completed, changed paths, exact head SHA, actual checks/results, remaining criteria, blocker and next action.

- First progress evidence is due within 60 minutes of a Worker claim.
- One missed interval: request status on the canonical task. Two consecutive missed intervals: mark `STALLED`, record last verified SHA/time and schedule follow-up.
- A stalled open PR or unique branch remains occupied; never infer abandonment, create duplicate work or take over without explicit owner handoff or maintainer direction.
- A Worker must finish its bounded task within the four-hour lease where practical. If it cannot, it must narrow to a verifiable milestone or post an evidence-backed `BLOCKED` update with an unblock owner and next action. Repeated lease renewals without changed evidence are invalid progress.
- Coordinator dispatch is paused whenever a merge-ready PR, close-ready Issue, overdue Worker closeout or Coordinator-owned unblock action is waiting. Do not dispatch merely because a slot is free. The next Coordinator checkpoint must state `Dispatch state: PAUSED`; set it to `OPEN` only after a fresh review clears these conditions. Auto Workers must satisfy every condition in the canonical dispatch gate above; a missing, stale, invalid or paused checkpoint always fails closed.
- At each material checkpoint compare PRs opened with PRs merged/closed, Draft count/age, Issues closed, stalled tasks and exact-head CI failures. If intake exceeds completion for two consecutive checkpoints, stop new dispatch until the backlog trend reverses.
- Worker outcomes are exactly `DONE`, `BLOCKED` or `HANDOFF`. `DONE` requires acceptance evidence, merge/post-merge verification where applicable, canonical Issue update and claim release. A PR being open, green or marked Ready is not task completion.

## 10. Decision and knowledge capture

Capture only durable knowledge that changes future work:

- accepted architecture/product decisions belong in the canonical roadmap, architecture ADR, or decision Issue, with date, rationale, evidence, consequences and superseded decision link;
- task-specific findings belong in the canonical task Issue/PR;
- cross-session operating decisions belong in #680 and, when permanent, in this protocol or another canonical repository document;
- transient observations and hypotheses must be marked INFERENCE / PROPOSAL / UNKNOWN, not silently promoted to facts.

When a decision is superseded, preserve the old record and link the replacement. Do not rewrite history or keep competing undocumented versions in chat summaries.

## 11. Context budget and compacting a long session

When the Coordinator chat becomes large:

1. Stop before starting a new task.
2. Revalidate current main SHA, active PR heads and active assignments.
3. Append a checkpoint or handoff with only durable information and source links.
4. Create no new work solely to preserve the session.
5. Resume in a fresh Coordinator chat using the standard prompt and this recovery algorithm.

Do not spend context reloading every historical conversation. Load stable policy once, compact GitHub inventory to IDs/SHAs/paths/states, and deep-read only the candidate issues and changed code.

If any source cannot be accessed, record the exact missing source and stop only the affected decision. Never fill gaps from model memory.

## 12. Plan-Free operating guarantee

The default process is deliberately limited to capabilities available through ordinary manually opened chats and GitHub:

- the maintainer opens each chat and pastes the same universal wake-up prompt with PROJECT_REF; a task/session reference or Worker task card is optional, and no separate Coordinator/Worker prompts are required;
- the Coordinator reads and writes GitHub records using available repository access;
- Workers independently read/claim/update their own task records;
- the repository contains all durable policies and handoff information.

No part of correctness depends on paid ChatGPT plans, ChatGPT Projects, Codex, Work, a multi-agent API, background execution, programmatic chat creation or shared model memory. Those may be optional tools in environments where they are actually available, but are never prerequisites.

## 13. Completion criteria for a healthy Coordinator process

A Coordinator is ready to dispatch only when all are true:

- [ ] It has read the current operating policy and this protocol.
- [ ] It has a valid Coordinator claim/lease in #680 and re-read comments after posting.
- [ ] It has validated the previous checkpoint against live main, PR heads, branches and exact-head checks.
- [ ] It has enumerated all open PRs and Issues (including pagination).
- [ ] It has an ownership map for all active PRs/Workers and relevant issues.
- [ ] It has identified merge-ready/close-ready existing work before creating any new work.
- [ ] It has recorded a checkpoint with exact SHA, counts, blockers, unknowns and next actions.
- [ ] Every proposed task card is ready, bounded and non-overlapping.

A session is safely resumable only to its last durable GitHub state: every material change must be committed and pushed to the canonical branch, and the task Issue/PR (Worker) or #680 (Coordinator) must record the current Session ID, exact branch/head SHA, completed acceptance items, pending checks, blockers and next action. A Coordinator needs a current CHECKPOINT or HANDOFF in #680. Uncommitted local files, unpushed commits and private chat reasoning are not available to a replacement chat and must never be assumed recoverable. Before a planned context transition, push or otherwise persist the work and append the required checkpoint/handoff; after an unexpected loss, resume only from the last verified remote SHA.

## Session registry is mandatory

On every recovery/checkpoint, inspect the SESSION STARTED, SESSION ROUTED, SESSION STATUS, SESSION HEARTBEAT, SESSION HANDOFF and SESSION CLOSED events in the configured ledger. Build the latest state per Session ID, flag unverified or stale sessions, and reconcile ACTIVE sessions against their canonical task Issue/PR. Explicit IDLE sessions are not missing work and must not be assigned a task unless a fresh valid Dispatch OPEN gate permits it. WAITING_FOR_COORDINATOR_LEASE sessions are non-terminal Coordinator recovery sessions; reconcile them against the live Coordinator claim/lease chain and do not route them as Workers. Session heartbeats are not ownership-lease renewals. Record the inventory and discrepancies in the next Coordinator checkpoint. See docs/AGENT_MULTI_PROJECT_PROTOCOL.md.

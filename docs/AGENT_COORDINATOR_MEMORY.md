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

Run this sequence whenever the project-aware router assigns or resumes Coordinator mode. Every chat uses the same universal wake-up prompt and supplies PROJECT_REF; SESSION_MODE defaults to auto. A task reference/card routes to Worker. With no task, auto mode attempts Coordinator election only when no valid lease exists; while a valid lease exists, new auto sessions route to Worker. A Worker without a task may self-select only when the latest valid Coordinator checkpoint explicitly says `Dispatch state: OPEN`; otherwise it remains unclaimed. Never use separate Coordinator and Worker prompts.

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
4. If a different Coordinator has an unexpired lease and has not handed off, do not run a second Coordinator. A new SESSION_MODE=auto chat routes to Worker under the normal dispatch gate. A replacement explicitly requesting `SESSION_MODE=resume` with `SESSION_REF=latest-coordinator` is different: resolve the predecessor, but do not claim or route as Worker while its lease is active unless it hands off or the maintainer separately authorizes early transfer.
5. If no active Coordinator lease exists because the prior lease expired or the prior Coordinator handed off, an eligible SESSION_MODE=auto chat with no task may attempt election; SESSION_MODE=coordinator may also attempt a claim. A same-chat Coordinator keeps its Session ID but must post a fresh CLAIM after lease expiry. A replacement chat creates a new Session ID and references its predecessor with SESSION_REF.
5a. If continuing in the same chat, do not set SESSION_REF: retain the verified Session ID and use the normal PROJECT_REF-only invocation. If the same-chat Coordinator lease expired, post a fresh claim with the same Session ID, re-read #680 and verify the winning claim before group-level writes.
5b. In a new chat replacing the Coordinator, use `SESSION_MODE=resume` and `SESSION_REF=latest-coordinator` to resolve the latest valid predecessor from #680; an exact predecessor Session ID is also accepted. This selector is a ledger lookup, not an identity. Create a new Session ID. If the predecessor handed off or its server-time lease expired, post a new claim, re-read the complete ledger, verify the claim won and publish a recovery checkpoint with Dispatch PAUSED until queue review. If the predecessor lease remains active, stop without claiming or routing as Worker; report the exact predecessor and expiry, then wait for HANDOFF/expiry or a separate explicit maintainer authorization for early transfer.
5c. For a replacement Worker, require `SESSION_MODE=resume` and its exact predecessor Session ID; do not edit the existing branch until the canonical task Issue/PR records an explicit owner HANDOFF or maintainer-authorized transfer.
6. Post a new claim, then fetch the comments again. Confirm that no competing claim won the race before performing Coordinator writes.
7. If the comments cannot be read or claim order cannot be established, stop coordination writes. Do not pretend the lease is exclusive.

A valid handoff or withdrawal closes the prior session's lease immediately. A checkpoint alone does not close it. A HEARTBEAT renews the lease only when it explicitly includes a new expiry.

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

Only after publishing this checkpoint may the Coordinator dispatch new work or make group-level scheduling decisions. Set `Dispatch state: OPEN` only when the closeout-first gate is clear; otherwise record `PAUSED` and its reason. An `OPEN` checkpoint is fresh only while its `Checked at` age is within the configured Coordinator heartbeat interval and its `Main SHA` equals live main. Auto Workers must not self-select against a missing, stale or paused checkpoint.

## 5. Coordinator lease and claim-race protocol

The Coordinator lease serializes group-level coordination as far as GitHub comments can reasonably support. It is not a distributed mutex.

### Claim format

```text
COORDINATOR CLAIM

Session: <stable unique session ID>
Started at: <UTC ISO-8601>
Lease until: <UTC ISO-8601; normally four hours>
Role: COORDINATOR
Purpose: <bounded coordination responsibility>
Main SHA observed: <full SHA>
Latest checkpoint read: <comment URL or “none”>
```

Use a stable session ID for the lifetime of one chat, for example `coordinator-20261206T164858Z`. Do not reuse another chat's ID.

### Lease rules

- Default lease duration is four hours.
- For a long-running active session, append a HEARTBEAT at least once per hour, before expiry, including the new lease expiry and what coordination work is active.
- Append HANDOFF before voluntarily ending the session, switching this chat to Worker mode, or transferring the Coordinator role.
- A session that has lost its chat cannot renew its lease. A replacement must wait for expiry unless the maintainer explicitly directs an immediate takeover.
- Same-chat continuation is preferred: retain the existing Coordinator Session ID and validate its current lease. Do not create a replacement Coordinator chat just to refresh context.
- A replacement chat must use a new Session ID and exact SESSION_REF. For an unexpired lease, an explicit maintainer instruction authorizing immediate transfer must be recorded in the replacement claim; otherwise wait for predecessor HANDOFF or lease expiry. Re-read the ledger after claiming.
- An expired Coordinator lease permits the next eligible auto-routed session to attempt election (or an explicitly requested Coordinator session to claim); it does not transfer any Worker task, branch or PR ownership. A resumed Coordinator must reacquire the lease before group-level writes.
- No Worker claim expires into Coordinator ownership. Worker ownership remains governed by the canonical task Issue, open PR and branch evidence.

### Timestamp integrity

GitHub's server-side issue-comment `created_at` timestamp is the authoritative event time. For a `CLAIM`, compare `Claimed at` (or `Started at` when it is the claim event time) with `created_at` within five minutes. For a `HEARTBEAT`/`PROGRESS`, compare `Heartbeat at`, `Progress at` or `Checked at` with that comment's `created_at`; a persistent `Started at` field remains the original session start and is not compared with a later heartbeat. A declared `Lease until` must match `created_at + configured lease duration` within five minutes. Missing/malformed event-time or expiry fields do not establish or renew a lease; use server time for ordering and request correction. Treat Session IDs as opaque identifiers and never derive lease time from their embedded text or invalidate a lease solely because the ID embeds a different timestamp. Future-dated or materially inconsistent declared event-time/expiry fields invalidate that claim/renewal for routing; record the discrepancy and request correction. Do not let an invalid claim block Coordinator recovery or consume a Worker slot. An open PR or unique unmerged branch remains occupied regardless of claim validity or expiry. A heartbeat renews a lease only when it is a meaningful evidence-bearing update and states the new expiry.

### Simultaneous claims

GitHub issue comments are not atomic compare-and-swap locks. After posting a claim:

1. Fetch all #680 comments again.
2. Compare all unclosed, overlapping Coordinator claims by GitHub server `created_at`; use the lower comment ID as a deterministic fallback when the connector omits timestamps.
3. The earliest claim wins. The losing session appends `COORDINATOR CLAIM WITHDRAWN`, names the winning comment and performs no further Coordinator mutations.
4. If ordering is ambiguous, both sessions stop coordination writes and the maintainer resolves the conflict.
5. Never infer that a claim won merely because the post-comment request returned successfully.

A replacement Coordinator must not silently overwrite an unexpired lease. Explicit maintainer direction and a durable HANDOFF are preferred for early transfer.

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

Session: <session ID>
Checked at: <UTC ISO-8601>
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

Session: <session ID>
Ended at: <UTC ISO-8601>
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

The HANDOFF itself releases the Coordinator lease. If the session ends unexpectedly, the last CLAIM/HEARTBEAT remains visible and the next Coordinator follows the expiry/recovery procedure.

## 9. Worker contract and Coordinator/Worker boundary

Workers do not write group-level Coordinator checkpoints unless explicitly asked to take over the Coordinator role after a handoff.

Every Worker must:

1. Read the task card, canonical task Issue, its comments and all linked PRs.
2. Revalidate current `main`, issue state, ownership and changed-file conflicts.
3. Create a stable Session ID once for this Worker chat (role + Issue number + UTC start timestamp). Claim the canonical task Issue before editing; include Session ID, specialist role, branch, expected paths and UTC time. Reuse this ID in every progress, PR update and closeout comment.
4. Own one bounded task/PR at a time; do not take a second issue to fill idle time.
5. Update the task Issue/PR with meaningful checkpoints, Session ID, specialist role, exact branch/head SHA, changed paths, actual test commands/results, exact-head CI, blockers and next action.
6. Before ending, post a Worker closeout/handoff that includes Session ID and specialist role, completed criteria, PR/commit links, exact SHA, CI evidence, remaining risks, branch state and next action.
7. Never transfer another Worker’s branch/PR without explicit owner handoff or maintainer direction. The handoff must identify the previous and new Session IDs; the new session creates its own ID and claim.

The Coordinator verifies Worker closeout against live GitHub state. A Worker saying “done” in chat is not completion evidence.

### 9.1 Progress quality, stall handling and delivery throughput

A lease is an ownership/routing mechanism, not evidence that work is progressing. Require an evidence-bearing update at least once per 60-minute heartbeat interval. Each update records acceptance criteria completed, changed paths, exact head SHA, actual checks/results, remaining criteria, blocker and next action.

- First progress evidence is due within 60 minutes of a Worker claim.
- One missed interval: request status on the canonical task. Two consecutive missed intervals: mark `STALLED`, record last verified SHA/time and schedule follow-up.
- A stalled open PR or unique branch remains occupied; never infer abandonment, create duplicate work or take over without explicit owner handoff or maintainer direction.
- A Worker must finish its bounded task within the four-hour lease where practical. If it cannot, it must narrow to a verifiable milestone or post an evidence-backed `BLOCKED` update with an unblock owner and next action. Repeated lease renewals without changed evidence are invalid progress.
- Coordinator dispatch is paused whenever a merge-ready PR, close-ready Issue, overdue Worker closeout or Coordinator-owned unblock action is waiting. Do not dispatch merely because a slot is free. The next Coordinator checkpoint must state `Dispatch state: PAUSED`; set it to `OPEN` only after a fresh review clears these conditions. Auto Workers obey the latest checkpoint and cannot self-select while it is missing, stale or paused.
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

A Coordinator session is safely resumable only when its latest material changes are represented in canonical Issues/PRs and a current CHECKPOINT or HANDOFF exists in #680.

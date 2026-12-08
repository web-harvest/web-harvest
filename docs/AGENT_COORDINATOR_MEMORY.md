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

## 4. Coordinator startup and recovery adapter

The authoritative session lifecycle, claim eligibility, lease validation, Coordinator recovery, WAITING behavior, ownership transfer and timestamp protocol are defined only in [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md) §§2–4.

WebHarvest adapter procedure:

1. Resolve the project profile and confirm the ledger is Issue #680.
2. Read the complete #680 comment history and raw GitHub metadata for every claim/heartbeat/handoff that can affect the effective owner. If a typed comment action returns `created_at: null`, fetch the exact comment at `https://api.github.com/repos/web-harvest/web-harvest/issues/comments/{comment_id}`. To establish the newest #680 event, page through `https://api.github.com/repos/web-harvest/web-harvest/issues/680/comments?per_page=100&page=N` until an empty array, inspect every page, then re-fetch the exact winning claim/checkpoint IDs. A null typed projection is not a missing raw server timestamp.
3. Apply the normative state machine; never treat an invalid claim as a predecessor or blocker.
4. Rebuild live main, open PR/Issue, branch, changed-path and exact-head CI inventory.
5. Publish a timestamp-valid Coordinator checkpoint before dispatch or other group-level scheduling decisions.
6. Keep Dispatch PAUSED unless the normative gate and WebHarvest workflow closeout-first conditions are all satisfied.

This section is an operational sequence, not a second routing or claim policy.

## 5. Coordinator ledger event adapter

Issue #680 is the WebHarvest append-only Coordinator ledger. The profile configures four-hour Coordinator/Worker leases, 60-minute ownership heartbeat intervals and the event prefixes. Use the normative claim schema, eligibility, raw timestamp ordering, two-phase stamping and invalid-claim report in [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md) §§2–3.

WebHarvest-specific Coordinator event prefixes:
- `COORDINATOR CLAIM`
- `COORDINATOR HEARTBEAT`
- `COORDINATOR CHECKPOINT`
- `COORDINATOR HANDOFF`
- `COORDINATOR CLAIM WITHDRAWN`

A checkpoint is a navigation snapshot and never renews or transfers a lease. Do not introduce a local variant of claim eligibility, tie-breaking or recovery.

## 6. Checkpoint and handoff cadence

Append a checkpoint when it materially helps another session resume. Required points:

- after the initial live inventory and successful Coordinator claim;
- after merging or closing a PR/Issue that changes queue ownership or dependencies;
- after assigning, reassigning or closing a Worker task;
- after a material architecture/product/process decision;
- when `main` advances and affects the active queue;
- after a blocker appears or is removed;
- before a long context transition, model/context compaction, or any planned pause.

Before ending the Coordinator session, publish the terminal HANDOFF or CLOSED event required by [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md) §2. Use the WebHarvest-specific event and checkpoint templates below.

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

The ownership effect and validity of HANDOFF/CLAIM WITHDRAWN are defined only in [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md) §3. This template is the WebHarvest ledger adapter.

## 9. Worker task-record adapter and Coordinator boundary

Workers own one bounded task at a time and record task claims, progress, evidence and closeout on the canonical task Issue/PR. The generic task/branch/PR/merge ownership distinctions and takeover requirements are defined only in [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md) §5.

WebHarvest task updates must include the stable Session ID, specialist role, acceptance progress, changed paths, exact branch/HEAD, checks actually run, remaining criteria, blockers and next action. A terminal task update uses `WORKER CLOSEOUT` with `Outcome: DONE | BLOCKED | HANDOFF`; a HANDOFF identifies the exact successor Session ID and transferred resources. The Coordinator verifies the closeout against live GitHub state.

### 9.1 Maintainer-authorized task assignment and recovery

The Coordinator reconstructs project lease ownership and each task's ownership chain independently. A Coordinator claim, checkpoint, dispatch card, Worker acknowledgement, assignee, or expired lease does not grant task/PR/branch/path ownership.

When a task requires Maintainer-authorized assignment or recovery, use the canonical task Issue as the authority record:

1. Verify the exact task, Dispatch ID/Task Card, live main SHA, current PR/branch/HEAD state and allowed paths.
2. Determine whether a predecessor task claim exists. Record the exact effective predecessor Session ID and claim comment ID, or explicitly record `Predecessor task owner: NONE` and `Predecessor claim: NONE`. Never use the Coordinator claim as a substitute.
3. The Maintainer posts a separate `MAINTAINER AUTHORIZATION` naming the exact successor Worker Session ID and exact scope. Before accepting it, fetch the raw comment author login and independently verify repository permission is `admin` or `maintain`; if the provider cannot expose permission, require an exact login in the explicit `work_tracking.task_authorization.maintainer_allowlist`. Never trust self-declared author/role text or `author_association`; fail closed when identity/permission is unverifiable. A Coordinator may author the event only if it independently passes this same Maintainer check; otherwise it must request the Maintainer to post it. Explicitly record `PR: NONE` and `Branch: NONE` when no resources exist. The authorization is timestamp-stamped and verified before the successor claim.
4. The successor posts a fresh Worker claim on the task Issue/PR, referencing the authorization, predecessor, Dispatch ID, current base SHA and resource state. It completes its own two-phase timestamp stamping and raw read-back.
5. Re-read the complete task thread and any existing PR/branch. Confirm the named successor is the effective exclusive owner before edits. If the authorization, claim, timestamps, identities, or HEAD disagree, stop and preserve the existing state.
6. Record the task outcome and explicit HANDOFF/CLOSEOUT on the task Issue/PR. The Coordinator reviews the evidence; it does not infer that ownership returned merely because a Worker stopped posting updates.

The normative authorization schema, ordering, lease/ownership effects and audit-only `PR: NONE` / `Branch: NONE` example are defined exclusively in [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md) §3.7. This adapter is an operational checklist only.

Do not write group-level Coordinator checkpoints from a Worker session. A Worker must not take over another task/PR/branch based only on lease expiry, authorship, assignee or inactivity.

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
- [ ] It has validated the Coordinator claim/lease and complete read-back under [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md) §§3–4.
- [ ] It has validated the previous checkpoint against live main, PR heads, branches and exact-head checks.
- [ ] It has enumerated all open PRs and Issues (including pagination).
- [ ] It has an ownership map for all active PRs/Workers and relevant issues.
- [ ] It has identified merge-ready/close-ready existing work before creating any new work.
- [ ] It has recorded a checkpoint with exact SHA, counts, blockers, unknowns and next actions.
- [ ] Every proposed task card is ready, bounded and non-overlapping.

A session is safely resumable only to its last durable GitHub state: every material change must be committed and pushed to the canonical branch, and the task Issue/PR (Worker) or #680 (Coordinator) must record the current Session ID, exact branch/head SHA, completed acceptance items, pending checks, blockers and next action. A Coordinator needs a current CHECKPOINT or HANDOFF in #680. Uncommitted local files, unpushed commits and private chat reasoning are not available to a replacement chat and must never be assumed recoverable. Before a planned context transition, push or otherwise persist the work and append the required checkpoint/handoff; after an unexpected loss, resume only from the last verified remote SHA.

## Session registry adapter

The generic session lifecycle and observer contract are defined only in [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md) §§2 and 7. WebHarvest stores the registry in #680 using the session event prefixes configured in `.agent/project.yml`. On each recovery/checkpoint, build latest state per Session ID and reconcile claimed resources against canonical Issues, PRs, branches and exact-head checks. Session heartbeats are telemetry only.

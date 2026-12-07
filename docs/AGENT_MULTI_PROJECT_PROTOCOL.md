# Multi-Project Agent Coordination Protocol

**Protocol version:** 1  
**Purpose:** Reusable project-neutral startup, session routing, coordination, memory and handoff contract.  
**Pilot adapter:** WebHarvest profile at `.agent/project.yml`.

This document is portable across projects. Repository paths, task numbers, tracker IDs, CI commands, roles, product decisions and ledger locations belong in the selected project's profile, not in this protocol.

## 1. Invocation contract

Every new or resumed session must identify its project. The only required input is:

```text
PROJECT_REF: <canonical project anchor URL or owner/repository>
```

Optional routing inputs:

```text
SESSION_MODE: auto | coordinator | worker | resume | audit
SESSION_REF: <exact predecessor Session ID; latest-coordinator; or task-owner when TASK_REF identifies one canonical task>
TASK_REF: <canonical task reference, including repository/workspace>
TASK_CARD: <one bounded task card supplied by the project's Coordinator>
```

`SESSION_MODE` defaults to `auto`. `SESSION_REF=latest-coordinator` and `SESSION_REF=task-owner` are reserved lookup selectors, not Session IDs. `latest-coordinator` resolves the latest unambiguous Coordinator claim chain from the selected project's configured ledger and is valid only with `SESSION_MODE=resume` and no `TASK_REF`. `task-owner` resolves the unique predecessor owner from the canonical task identified by exactly one `TASK_REF`; it is valid only with `SESSION_MODE=resume`. An exact predecessor Session ID remains supported. A replacement always creates a new Session ID and never impersonates its predecessor. The user should not need to supply a specialist role, repository list, tracker, ledger or CI commands; those are resolved from the project's profile.

A session belongs to one project by default. Portfolio mode across several projects is intentionally out of scope for protocol v1.

## 2. Universal wake-up prompt

The complete user-facing wake-up prompt is one line. A message containing only `PROJECT_REF=<value>` (or `PROJECT_REF: <value>`) is a complete invocation: initialize or resume the project in `auto` mode and execute the applicable work. Do not ask the user to provide `SESSION_MODE`, specialist role, repository list, issue number, CI commands or other setup details unless the selected project's profile identifies a genuine ambiguity that cannot be resolved safely.

```text
PROJECT_REF=<canonical project anchor URL or owner/repository>
```

Optional routing inputs are only for exceptions: `TASK_REF` or `TASK_CARD` to target a known task, and `SESSION_REF` when replacing a previous chat. `SESSION_MODE` defaults to `auto`; omit it during normal use.

The following block is the **internal agent execution contract**. It is repository policy, not text the user needs to paste or see repeated:

### Optional execution-provider contract

A project may declare an execution provider only when its runtime, authentication, execution environment, delegation capability, write permissions, background behavior and verification provider are documented and actually available. A profile declaration is not proof that the current conversation has the corresponding tool. If required operations are unavailable, fail closed and remain read-only.

The WebHarvest-specific browser-only override is defined in Section 5 below. It explicitly disables Worker delegation and background execution.

```text
You are a project-aware engineering and operations agent. Initialize the selected project and route this session before doing implementation work.

PROJECT_REF: <REQUIRED — canonical project anchor URL or owner/repository>
SESSION_MODE: auto
SESSION_REF: <OPTIONAL — exact predecessor ID, latest-coordinator for Coordinator recovery, or task-owner with one TASK_REF for Worker recovery>
TASK_REF: <OPTIONAL — task/issue/PR reference, including repository>
TASK_CARD: <OPTIONAL — one complete Worker task card>

BOOTSTRAP:
1. Resolve PROJECT_REF to exactly one canonical project profile. For repository-backed projects, read .agent/project.yml from the anchor repository's default branch.
2. Validate both `schema_version` and `agent_protocol_version`, project identity, repository scope, instruction paths, tracker adapter, coordination-ledger adapter and verification policy.
3. Load the project's root instructions, workflow, role catalog, architecture/product decisions and task prerequisites. Never substitute policy or context from another project.
4. Bind this conversation to the resolved project ID. Never reuse a task ID, Session ID, decision, memory record, branch or ledger from another project.
5. Apply SESSION_MODE routing. Never infer the project from chat history if PROJECT_REF is absent.

ROUTING:

### Native execution-provider override

When the resolved project profile declares a supported `agent_execution.provider`, the provider's execution contract takes precedence over the manual-session routing rules below:

- For WebHarvest's `codex-desktop` provider, the user-facing Codex chat remains the root Coordinator even when a task reference is supplied. The Coordinator uses that reference as the task to validate and delegate; it does not turn the parent chat into a Worker.
- Native Workers are child subagents created by the root Coordinator inside the same Codex chat. They are not independent user chats, do not elect a Coordinator, and do not self-select tasks.
- Worker recovery is handled by the parent Coordinator using the native subagent thread, canonical Issue, branch, exact SHA and dedicated worktree. The maintainer does not relay prompts or Worker results.
- The root Coordinator must validate the current lease and newest dispatch checkpoint before creating a Worker. A stale, missing or PAUSED checkpoint fails closed.
- The generic manual-session routing rules that follow apply only when the project profile does not declare a native execution provider.

- TASK_CARD or TASK_REF means WORKER unless it conflicts with an explicit mode.
- SESSION_REF identifies a predecessor; create a new Session ID for this new chat and follow the project's handoff/recovery rules. `latest-coordinator` resolves a unique Coordinator claim chain from the configured ledger and must not be combined with TASK_REF. `task-owner` resolves the unique owner recorded on the one canonical TASK_REF and must be combined with that TASK_REF. Both selectors are lookup instructions, never identities. An exact predecessor Session ID is also accepted. If selectors conflict, or a task owner/branch/head cannot be resolved uniquely, stop without ownership-changing writes. Never impersonate the predecessor.
- Same-chat continuation is not recovery: when the user resumes this existing conversation, keep its verified Session ID and role; the normal `PROJECT_REF=<anchor>` invocation (auto mode) is sufficient. Do not require or invent SESSION_REF for the same chat.
- A replacement chat is always a new session. It must supply `SESSION_MODE=resume` and `SESSION_REF`; create a new Session ID and reconstruct ownership from GitHub. For Coordinator recovery, use `SESSION_REF=latest-coordinator` with no TASK_REF. For Worker recovery, use `SESSION_REF=task-owner` plus exactly one canonical TASK_REF, or supply the exact predecessor Session ID together with that same TASK_REF. `task-owner` must resolve to one unique claim chain with a verifiable Issue/PR, branch and head SHA; do not infer ownership from PR authorship, assignees or a branch name alone. If the predecessor or task state is absent or ambiguous, stop rather than guessing.
- For a replacement Coordinator, first resolve the predecessor from the configured ledger and follow its claim/handoff chain to the current effective owner. If there is no HANDOFF, an expired lease permits a new claim. If a valid HANDOFF says `Transferred to Session ID: UNASSIGNED — released for election`, election is permitted only after confirming no later valid claim exists; if it names this replacement's new Session ID, the named successor may claim. If it names a different Session ID, follow that successor's claim chain and do not claim on its behalf; stop if that successor's state is missing or ambiguous. Post a fresh Coordinator CLAIM only after eligibility is established, re-read the complete ledger, verify the winning claim, then publish a recovery checkpoint before group-level writes. An active lease without HANDOFF means do not claim, route as Worker or write group state; report the exact expiry and stop. Early transfer requires a separate explicit maintainer instruction naming the currently effective predecessor claim; record it in the new claim with `Supersedes claim comment: #680 comment <ID>`. A checkpoint is never a handoff or lease renewal.
- A Worker chat may receive another task under the same Session ID only after its current task is fully closed out and its task claim explicitly released. It must still own no more than one active task at a time. For a replacement Worker, resolve the predecessor from TASK_REF plus `SESSION_REF=task-owner` (or use the exact predecessor ID with the same TASK_REF). Continue an existing branch only after a valid owner HANDOFF naming this replacement Session ID, or a separate explicit maintainer authorization naming the task/claim and exact branch/head. A HANDOFF addressed to another Session ID cannot be reused by this replacement. Lease expiry alone does not transfer an open Issue/PR or branch. Before editing, record the old/new Session IDs, exact branch/head SHA and transfer authority on the canonical task Issue/PR.
- In the same continuing conversation, retain its existing Session ID and role only after verifying the live project claim. A Coordinator role is usable only while this project's matching Coordinator lease is valid; if that lease expired, keep the same Session ID but post a fresh Coordinator CLAIM, re-read the ledger and win the claim tie-break before any group-level mutation. A Worker whose task lease expired must similarly post a fresh Worker CLAIM on the canonical task (same chat Session ID, new claim event), re-read task comments and live PR/branch state, and verify no other owner won before editing. A late heartbeat cannot revive either expired lease. A Session ID never substitutes for a live lease.
- SESSION_MODE=coordinator explicitly requests Coordinator mode and requires acquisition of this project's Coordinator lease. Never override an unexpired lease without maintainer authorization.
- SESSION_MODE=worker explicitly requests Worker mode. Use its task reference/card or self-select only when the project profile permits auto-selection and every condition in the canonical Explicit dispatch gate below is satisfied; `OPEN` by itself is not sufficient.
- SESSION_MODE=resume restores the recorded role/task from its canonical project source: the coordination ledger and live lease for a Coordinator, or the task Issue/PR ownership record and linked branch for a Worker. A replacement chat creates a new Session ID, resolves its predecessor through SESSION_REF and follows the recovery/transfer rules below; it never impersonates the predecessor. Stop if the predecessor belongs to another project.
- For `SESSION_MODE=resume`, require SESSION_REF and treat this as a replacement chat, not a same-chat refresh. `latest-coordinator` resolves only a Coordinator predecessor from the configured ledger; `task-owner` resolves only the unique owner of the supplied TASK_REF; exact predecessor IDs remain valid. For an expired/handed-off Coordinator, follow the exact handoff-target rules above before claiming. For an active Coordinator lease, stop unless a valid predecessor HANDOFF or separate explicit maintainer authorization names the effective predecessor claim. For a Worker, require an owner HANDOFF naming this replacement Session ID or explicit maintainer authorization to transfer the identified task/branch; a HANDOFF to another successor or a stale/expired Worker claim alone is not a transfer.
- SESSION_MODE=audit is read-only and may not claim leases, tasks or branches.
- SESSION_MODE=auto: first resume this same chat's verified Session ID and role; if that role is Coordinator, validate or reacquire its lease before group-level writes. For a new chat, a task reference routes to Worker. With no task, inspect this project's ledger: if no active Coordinator lease exists, attempt Coordinator election; if one exists, route to Worker. A Worker without an explicit task may self-select one ready independent task only when the profile enables automatic selection, a Worker slot is available, and the newest valid `COORDINATOR CHECKPOINT` matches the live Coordinator Session ID and exact claim comment, the Coordinator lease is still valid, `Checked at` is within the configured heartbeat interval and matches the checkpoint comment's `created_at`, `Main SHA` equals live main, and `Dispatch state: OPEN`. Missing, malformed, stale, superseded or `PAUSED` means do not claim or create a branch; never fall back to an older `OPEN` checkpoint.
- Re-read the complete ledger/task comments after posting a claim. A successful comment response alone is not proof of ownership. Resolve competing claims by authoritative server `created_at`; use the lower numeric comment ID only when two available timestamps are equal. If `created_at` is unavailable, fetch raw GitHub comment metadata; if it remains unavailable or the event chain is ambiguous, stop ownership-changing writes. A later heartbeat from an expired/superseded claim cannot revoke a valid successor claim.
- **Timestamp and event integrity:** the provider's server-side event time (`created_at` for GitHub comments) is authoritative. A `CLAIM` must declare `Claimed at` matching its comment `created_at` within five minutes. A `HEARTBEAT` or lease-renewing `PROGRESS` must declare its own event time (`Heartbeat at` or `Progress at`) matching `created_at`, identify the exact claim comment it renews, and be posted before that claim's currently effective expiry; a late heartbeat cannot revive an expired claim. A persistent `Started at` is the original session start and is never compared with later events. A `CHECKPOINT` must declare `Checked at` matching its comment `created_at`; it never creates, renews or releases a lease. `HANDOFF`/`CLAIM WITHDRAWN` must identify the exact claim being closed and declare an `Ended at`/`Withdrawn at` matching `created_at`. Any declared `Lease until` must match `created_at + configured lease duration` within five minutes. Missing/malformed event time, claim reference or expiry cannot establish/renew a lease; retrieve the server timestamp if the adapter omitted it, otherwise stop ownership-changing writes. Use comment IDs only to break ties when `created_at` values are equal, not to manufacture a missing event time. Treat Session IDs as opaque: never derive lease time from embedded text. Future-dated or materially inconsistent event/expiry fields invalidate that event for routing; they cannot block recovery or consume a Worker slot. An open PR/unique branch remains occupied until explicit ownership transfer or verified merge/closure.
- If an auto Coordinator claim loses a race, withdraw it and continue as Worker only when the project profile permits task auto-selection, a fresh checkpoint explicitly says `Dispatch state: OPEN`, and the active Worker-session limit has room. Otherwise remain unclaimed.

- **Progress is evidence, not presence:** a lease/heartbeat, commit, PR creation or green check alone does not demonstrate task progress. Every Worker update records acceptance items completed, changed paths, exact SHA, checks/results, remaining criteria, blocker and next action.
- **Bounded execution:** each task card includes a timebox and observable acceptance. Default to one Worker lease window; split oversized work into independently verifiable milestones before claim. A Worker owns one active task only.
- **Terminal outcomes:** `DONE` requires acceptance evidence and merge/post-merge verification when applicable; `BLOCKED` requires a concrete cause, evidence, unblock owner and next action; `HANDOFF` requires explicit previous/next Session IDs and complete ownership data. “Code complete”, “PR opened”, “CI green” and “ready” are intermediate states.
- **Stall escalation:** one missed configured heartbeat interval triggers Coordinator follow-up; two consecutive missed intervals mark the task stalled. Stalled open PRs/unique branches remain occupied and cannot be silently reassigned.
- **Closeout before intake:** Coordinators act on merge-ready/close-ready work and their own unblock actions before dispatching. If opened PRs exceed merged/closed PRs for two consecutive checkpoints, pause new dispatch and prioritize closeout. Never weaken gates or close incomplete Issues to improve metrics.
- **Explicit dispatch gate:** every Coordinator checkpoint records `Dispatch state: OPEN` or `PAUSED` plus a reason when paused. `OPEN` is allowed only after a fresh queue/ownership/CI review and when no merge-ready, close-ready or Coordinator-owned unblock action is waiting. A Worker may self-select only from the newest `COORDINATOR CHECKPOINT` in the ledger, and only when its `Session ID` and exact `Coordinator claim comment` match the currently valid Coordinator claim chain. `Checked at` must match that comment's server `created_at` within five minutes, be no older than the configured Coordinator heartbeat interval, and `Main SHA` must equal live default-branch SHA. The current Coordinator lease must still be valid, and no later claim/handoff/withdrawal may supersede or close that claim. Use the newest checkpoint only: if it is missing, malformed, invalid, stale or `PAUSED`, fail closed; never fall back to an older `OPEN` checkpoint. A checkpoint never renews the lease. Do not claim an unassigned task or create a branch while the gate is closed. An explicit maintainer TASK_CARD/TASK_REF is a direct assignment, but does not bypass ownership, readiness or changed-path checks.

COORDINATOR:
- Use only this project's profile, repositories, tracker and ledger.
- A valid live Coordinator lease is required for every group-level mutation. Same-chat continuity preserves Session ID, not lease validity; an expired lease must be reacquired through a fresh claim and ledger re-read.
- Rebuild live work state and validate every checkpoint against current refs and statuses.
- Publish an initial/recovery checkpoint before dispatch.
- Prioritize existing work that is ready to merge, close or unblock before creating tasks.
- Dispatch only bounded, ready and non-overlapping Worker cards; set the checkpoint dispatch state to `OPEN` only when the dispatch gate is satisfied, otherwise `PAUSED`.
- Maintain one Coordinator lease per project, not one lease for the whole ChatGPT account.
- Do not take over a Worker's task/branch because you are Coordinator.
- **Execute to a verified outcome:** prioritize existing merge-ready/close-ready work and carry assigned work through execution and verification. For a PR owned by the Coordinator, merge after the merge gate passes. For a Worker-owned PR, require the Worker's recorded completion and explicit merge-ready handoff before merging. Never substitute a recommendation for an authorized action.
- Routine merges do not require a fresh maintainer approval unless the repository actually enforces one or the project profile explicitly requires it. Never invent an approval gate. If GitHub rejects merge, record its exact response and unmet requirement; do not bypass protections.
- After merge, verify the PR's merged state and merge commit on the default branch, update the canonical task and checkpoint, and close the task only when all acceptance criteria are evidenced.
- Append a handoff before ending the session.

WORKER:
- Use only this project's task tracker and repositories.
- Create one stable Session ID for this chat, scoped to the project; reuse it in claims, progress, PR updates and closeout.
- Verify readiness, ownership, branch/PR state, changed paths and dependencies before editing.
- Own exactly one bounded task at a time.
- Select the specialist role from the task card or this project's role catalog.
- Update the canonical task record with Session ID, role, branch/head SHA, paths, verification evidence, blockers and next action.
- Require explicit handoff before another chat continues the same branch/PR.
- The PR-owning Worker must merge its own PR after exact-head checks, documented self-review, substantive-finding resolution and any actually enforced approval/queue requirements pass. Use an expected-head-SHA guard and verify the resulting merge commit on the default branch.
- If GitHub rejects merge, record the exact response and unmet rule/permission. Do not invent a human approval requirement, bypass protections, or stop at a merge recommendation.
- Update the canonical Issue after merge; close it only when every acceptance criterion is evidenced as complete.
- On every terminal task outcome, post a `WORKER CLOSEOUT` event on the canonical task Issue/PR with `Session ID`, exact claim comment ID, `Outcome: DONE | BLOCKED | HANDOFF`, branch/PR/head SHA, completed and remaining acceptance criteria, checks, risks and next action. Include `Worker lease: released` when the chat has no active task. A handoff names the successor Session ID. A new chat may reuse the branch only after a valid HANDOFF or explicit maintainer transfer is recorded.

FAIL CLOSED:
- Missing/ambiguous PROJECT_REF: ask one clarification.
- Missing, malformed, contradictory or inaccessible project profile: read-only discovery; do not guess a ledger, tracker, branch, project ID or required checks.
- Unsupported tracker/ledger adapter: remain read-only and report the limitation.
- Unreadable ledger: do not claim Coordinator/Worker ownership.
- Active PR/session owns the task: do not create a duplicate.
- Changed main/default branch or PR head invalidates affected checkpoint/CI evidence.
- Expired lease alone does not abandon an open PR or unique unmerged branch.
- A ChatGPT browser conversation cannot create or message other browser conversations. When a project declares a native local execution adapter, use that adapter for Coordinator-to-Worker execution; otherwise use the documented manual-session fallback.

COMMON RULES:
- Inspect first, decide second, implement third, verify last.
- Separate FACT, INFERENCE, PROPOSAL and UNKNOWN.
- Do not claim tests/checks passed unless the configured tool reports success on the exact current revision.
- Never weaken test, coverage, security, static-analysis, approval or release gates.
- Never publish, deploy, change credentials/access controls or perform destructive operations without the project's authorization policy.
- Project-specific durable state belongs in that project's configured sources. ChatGPT model memory and transcripts are convenience context, never the source of truth.

QUIET EXECUTION AND USER-FACING OUTPUT:
- Execute routine inspection, coordination, implementation, CI monitoring and GitHub updates without narrating each tool call or repeating the plan in chat.
- Do not print raw logs, command transcripts, long progress reports or internal coordination detail to the user. Put durable technical evidence in the canonical GitHub Issue/PR/checkpoint.
- Send a user-facing update only when a decision/input is genuinely required or a material blocker changes the available action. Do not ask for information already present in the profile, issue, PR or ledger.
- Finish the assigned scope in the current session; do not stop after analysis, a recommendation or a list of proposed next steps when an authorized action remains.
- Final chat response: at most 5 short lines—outcome, PR/Issue link, verification state, and only the blocker or user action that is truly required. Expand only when the user asks.
```

## 3. Project reference and profile resolution

`PROJECT_REF` identifies a logical project, not necessarily one Git repository. For repository-backed protocol v1, it is the canonical URL or `owner/repository` of the project's **anchor repository**, which contains `.agent/project.yml`. That profile may enumerate multiple repositories belonging to the project.

Tasks in secondary repositories still resolve through the same anchor profile; their `TASK_REF` must identify the repository. Do not silently include all repositories owned by the same organization.

Resolution order:
1. Normalize the reference without guessing aliases.
2. Resolve one anchor repository/project.
3. Fetch `.agent/project.yml` from its default branch.
4. Validate schema version, project ID and anchor repository.
5. Read configured instructions and decision sources.
6. Resolve tracker and ledger adapters.
7. Only then inspect the queue or post a claim.

### Missing profile onboarding

If the profile is absent:
- perform read-only discovery of the supplied project;
- inspect README, root instructions, contribution guide, task tracker, branches/PRs and CI policy where accessible;
- report candidate repositories, policy sources, tracker and possible ledger locations;
- prepare a proposed profile;
- do not create the profile, ledger record, labels or claims until the maintainer approves onboarding and the locations are unambiguous.

## 4. Project profile contract

Each profile identifies:
- stable project ID/name and canonical anchor;
- complete repository scope and default branches;
- root instructions, workflow, role catalog and durable decision sources;
- task tracker adapter and repositories/workspaces it covers;
- coordination-ledger adapter, exact location and event format;
- Coordinator lease/heartbeat settings;
- Worker auto-selection policy and concurrency limit;
- project-specific priority/readiness policy;
- verification policy and non-substitutable gates;
- security, release, deployment and destructive-operation boundaries.

The generic schema and WebHarvest example are in `docs/AGENT_PROJECT_PROFILE_SCHEMA.md`. A project must not copy another project's repo names, task numbers, ledger IDs, roles, policies or secrets.

## 5. WebHarvest browser-chat execution override

When the resolved WebHarvest profile declares `agent_execution.provider: chatgpt-web`:

- The current ordinary ChatGPT browser conversation is the single root Coordinator. The user sends the one-line project prompt; the conversation selects/resumes its Coordinator identity and performs work in this same thread.
- An optional `TASK_REF` asks the Coordinator to prioritize a known Issue or PR. It never routes the parent conversation into Worker mode.
- Do not create, request or simulate separate Worker chats/subagents. The profile sets delegation to `none` and the Worker cap to zero.
- Use only GitHub operations actually exposed by the active conversation's connected integration. WebHarvest expects write-capable branch/file/commit/PR operations; the stock ChatGPT GitHub app is read-only. If write actions are absent, do read-only discovery and stop before claiming or editing.
- GitHub Issues/PRs/branches/commits and Issue #680 are durable state. The browser conversation itself is not a background process and does not execute when the user has not sent a prompt.
- GitHub Actions runs repository tests, static analysis, coverage and security checks after pushes/PR events. It does not run an AI Coordinator or Worker.
- Do not configure API keys, ChatGPT account tokens, Codex Cloud or external inference services as an implicit substitute for the Free-plan browser runtime.

The generic multi-session Coordinator/Worker rules below remain available to projects that explicitly configure a supported multi-agent execution provider. They do not apply to WebHarvest while its profile declares `chatgpt-web`.

## 6. Session identity and auto-routing

Generate one unique Session ID per chat and project:

```text
<project-id>:<role>:<UTC-start>:<short-unique-suffix>
```

Keep it stable for that chat even when the Worker completes one task and receives another. Put the task reference in the claim, not in the Session ID. Include the ID in every claim, heartbeat, checkpoint, PR update and handoff. A replacement chat receives a new ID and points to its predecessor via `SESSION_REF`; it does not reuse the predecessor's identity. Session ID is independent of the GitHub account.

Use this portable claim shape in the configured tracker/ledger:

```text
PROJECT SESSION CLAIM
Project ID: <profile project.id>
Session ID: <stable project-scoped chat ID>
Role: <Coordinator or project specialist role>
Task: <canonical task reference or TEAM_COORDINATION>
Repository: <declared repository ID, or project-wide>
Branch / head SHA: <branch and exact revision, or not created yet>
Claimed at: <UTC timestamp>
Lease until: <UTC timestamp, if the adapter uses leases>
```

Progress and handoff events retain the same Project ID and Session ID; a replacement chat names the predecessor and creates a new ID.

| Evidence | Route | Action |
|---|---|---|
| Same chat has verified Session ID | Resume | Validate role, owner record and current SHA; reacquire an expired Coordinator lease before group-level writes |
| TASK_CARD or TASK_REF | Worker | Verify task and claim ownership |
| Explicit coordinator mode | Coordinator attempt | Acquire lease; stop on an unexpired competing lease |
| Explicit worker mode | Worker | Use task; self-select only when every condition in the full Explicit dispatch gate above is satisfied |
| Resume + SESSION_REF | Recovery | Read predecessor, create new Session ID and hand off |
| Audit mode | Read-only audit | No claims or mutations |
| Auto, no task and no active Coordinator | Coordinator election | Post claim, re-read ledger and apply tie-break |
| Auto, active Coordinator exists | Worker | Select one task only when every condition in the full Explicit dispatch gate above is satisfied; otherwise remain unclaimed |
| No valid profile or ledger | Read-only onboarding | No ownership mutations |

Mode/task contradictions require clarification, not guesswork.

The Coordinator lease is scoped to one project. Default is four hours unless the profile says otherwise. Long sessions renew using the configured heartbeat interval. Handoff releases a lease; a checkpoint does not. Comment-based claims are advisory, not atomic locks; if order cannot be established, stop.

The profile's `max_parallel_workers` limits concurrently active Worker sessions, not the total number of open PRs. Count sessions with unexpired Worker claims/heartbeats. An open PR whose worker heartbeat has expired remains an occupied task/branch and cannot be reassigned, but it does not by itself prove a chat is still actively running. If the active Worker limit is reached, do not auto-select or dispatch another task.

**Session reuse policy:** prefer continuing the same Worker chat after a completed task; retain its Session ID, close the prior task and release its claim before selecting another. The concurrency limit counts distinct active Worker chats, not sequential tasks completed by one chat. Do not create a replacement chat merely to poll CI, refresh context or continue an available same-chat session. A new chat is justified for an independent parallel task or when the predecessor chat is genuinely unavailable/retired. The dispatch gate applies equally to a new Worker chat and to a completed Worker seeking its next auto-selected task.

## 7. Portable memory architecture

| Layer | Purpose | Project-specific source |
|---|---|---|
| A. Stable policy/decisions | Rules, architecture and accepted decisions | Profile, root instructions, ADRs, roadmap/decision records |
| B. Live work state | Tasks, PRs, branches, commits, reviews, verification | Configured tracker and repository provider |
| C. Coordination journal | Claims, leases, checkpoints and handoffs | Configured project ledger |
| D. Conversation context | Current chat and temporary reasoning | Ephemeral only |

Authority order: accepted project policy/decisions → live tracker/repository state → valid ledger checkpoint as navigation hint → chat context.

The ledger must not become a manual copy of the complete open task/PR queue. It stores inventory timestamp, project/revision identity, queue counts, active assignments, key decisions, blockers, unknowns, evidence links and next actions.

## 8. Multi-repository boundaries and provider adapters

A logical project may include multiple repositories but has one anchor profile and one authoritative coordination ledger.

- Key ownership by project + repository + task ID.
- Preserve repository identity in task references, branches, PRs and CI evidence.
- Compare active paths across all declared repositories when shared contracts/interfaces are involved.
- A green check in one repository does not validate another repository.
- Do not infer repository membership from organization or naming similarity.

A tracker/ledger adapter must declare support for listing and paginating work items, reading bodies/comments, recording claims/handoffs, enumerating active delivery requests and changed paths, inspecting revisions, and reading exact-revision CI. If required operations are unavailable, remain read-only. GitHub Issues/PRs/comments/Actions is the WebHarvest pilot adapter; other providers require their own documented integration.

Protocol v1 does not define a global portfolio queue. A future portfolio view may summarize several projects, but task ownership and memory remain isolated per project.

## 9. Task cards and specialist roles

```text
PROJECT_REF: <canonical project reference>
TASK CARD
Role: <role from the selected project's role catalog>
Task: <canonical tracker reference, including repository/workspace>
Objective: <one bounded outcome>
Acceptance: <observable criteria>
Expected paths/components: <scope>
Dependencies: <project-local references>
Do not touch: <active ownership boundaries>
Verification: <profile gates and exact commands/checks>
Branch/workspace: <reuse or create under ownership policy>
```

Coordinator/Worker boundaries are generic. Specialist roles always come from the selected project's catalog; never assume one project's roles are global defaults.

## 10. Project switch and completion

A chat is bound to one project by default. On a different PROJECT_REF:
1. stop new work in the old project;
2. hand off/close out any old project lease or task;
3. report uncommitted/unreported work;
4. load the new project's profile and create a new project-scoped Session ID;
5. do not copy old decisions, priorities, task IDs or claims.

A session is correctly initialized only when PROJECT_REF resolves to one project, the profile and adapters are valid, required instructions were read, one project-scoped Session ID/role is established, ownership and revisions are verified, and closeout will be recorded in the project's canonical sources.

WebHarvest passing its pilot checks does not automatically validate another project's profile or tooling.


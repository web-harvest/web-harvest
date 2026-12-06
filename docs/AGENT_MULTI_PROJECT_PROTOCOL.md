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
SESSION_REF: <predecessor Session ID when replacing/recovering a chat>
TASK_REF: <canonical task reference, including repository/workspace>
TASK_CARD: <one bounded task card supplied by the project's Coordinator>
```

`SESSION_MODE` defaults to `auto`. The user should not need to supply a specialist role, repository list, tracker, ledger or CI commands; those are resolved from the project's profile.

A session belongs to one project by default. Portfolio mode across several projects is intentionally out of scope for protocol v1.

## 2. Universal wake-up prompt

The complete user-facing wake-up prompt is one line. A message containing only `PROJECT_REF=<value>` (or `PROJECT_REF: <value>`) is a complete invocation: initialize or resume the project in `auto` mode and execute the applicable work. Do not ask the user to provide `SESSION_MODE`, specialist role, repository list, issue number, CI commands or other setup details unless the project profile identifies a genuine ambiguity that cannot be resolved safely.

```text
PROJECT_REF=<canonical project anchor URL or owner/repository>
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

Optional routing inputs are only for exceptions: `TASK_REF` or `TASK_CARD` to target a known task, and `SESSION_REF` when replacing a previous chat. `SESSION_MODE` defaults to `auto`; omit it during normal use.

The remaining contract below is **internal agent policy**, not text the user needs to paste or see repeated:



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

## 5. Session identity and auto-routing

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
| Explicit worker mode | Worker | Use task or profile-enabled selection |
| Resume + SESSION_REF | Recovery | Read predecessor, create new Session ID and hand off |
| Audit mode | Read-only audit | No claims or mutations |
| Auto, no task and no active Coordinator | Coordinator election | Post claim, re-read ledger and apply tie-break |
| Auto, active Coordinator exists | Worker | Select one task only if profile allows; otherwise ask |
| No valid profile or ledger | Read-only onboarding | No ownership mutations |

Mode/task contradictions require clarification, not guesswork.

The Coordinator lease is scoped to one project. Default is four hours unless the profile says otherwise. Long sessions renew using the configured heartbeat interval. Handoff releases a lease; a checkpoint does not. Comment-based claims are advisory, not atomic locks; if order cannot be established, stop.

The profile's `max_parallel_workers` limits concurrently active Worker sessions, not the total number of open PRs. Count sessions with unexpired Worker claims/heartbeats. An open PR whose worker heartbeat has expired remains an occupied task/branch and cannot be reassigned, but it does not by itself prove a chat is still actively running. If the active Worker limit is reached, do not auto-select or dispatch another task.

## 6. Portable memory architecture

| Layer | Purpose | Project-specific source |
|---|---|---|
| A. Stable policy/decisions | Rules, architecture and accepted decisions | Profile, root instructions, ADRs, roadmap/decision records |
| B. Live work state | Tasks, PRs, branches, commits, reviews, verification | Configured tracker and repository provider |
| C. Coordination journal | Claims, leases, checkpoints and handoffs | Configured project ledger |
| D. Conversation context | Current chat and temporary reasoning | Ephemeral only |

Authority order: accepted project policy/decisions → live tracker/repository state → valid ledger checkpoint as navigation hint → chat context.

The ledger must not become a manual copy of the complete open task/PR queue. It stores inventory timestamp, project/revision identity, queue counts, active assignments, key decisions, blockers, unknowns, evidence links and next actions.

## 7. Multi-repository boundaries and provider adapters

A logical project may include multiple repositories but has one anchor profile and one authoritative coordination ledger.

- Key ownership by project + repository + task ID.
- Preserve repository identity in task references, branches, PRs and CI evidence.
- Compare active paths across all declared repositories when shared contracts/interfaces are involved.
- A green check in one repository does not validate another repository.
- Do not infer repository membership from organization or naming similarity.

A tracker/ledger adapter must declare support for listing and paginating work items, reading bodies/comments, recording claims/handoffs, enumerating active delivery requests and changed paths, inspecting revisions, and reading exact-revision CI. If required operations are unavailable, remain read-only. GitHub Issues/PRs/comments/Actions is the WebHarvest pilot adapter; other providers require their own documented integration.

Protocol v1 does not define a global portfolio queue. A future portfolio view may summarize several projects, but task ownership and memory remain isolated per project.

## 8. Task cards and specialist roles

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

## 9. Project switch and completion

A chat is bound to one project by default. On a different PROJECT_REF:
1. stop new work in the old project;
2. hand off/close out any old project lease or task;
3. report uncommitted/unreported work;
4. load the new project's profile and create a new project-scoped Session ID;
5. do not copy old decisions, priorities, task IDs or claims.

A session is correctly initialized only when PROJECT_REF resolves to one project, the profile and adapters are valid, required instructions were read, one project-scoped Session ID/role is established, ownership and revisions are verified, and closeout will be recorded in the project's canonical sources.

WebHarvest passing its pilot checks does not automatically validate another project's profile or tooling.


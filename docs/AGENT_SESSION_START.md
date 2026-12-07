# WebHarvest project session adapter

This file contains only WebHarvest-specific invocation details. The reusable, project-neutral protocol and universal prompt are in [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md). The profile is [.agent/project.yml](../.agent/project.yml); its schema is [AGENT_PROJECT_PROFILE_SCHEMA.md](AGENT_PROJECT_PROFILE_SCHEMA.md).

## Start or resume

Use the one-line wake-up prompt defined in [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md). For this project, the complete normal input is:

```text
PROJECT_REF=https://github.com/web-harvest/web-harvest
```

`SESSION_MODE` defaults to `auto`; do not ask the user to repeat it or supply a role. Treat this one line as an instruction to bootstrap, select/resume the role and execute the work. Keep routine execution quiet and return only a concise outcome/blocker.

Optional inputs:
- `TASK_REF`: a WebHarvest Issue or PR URL when starting a specific Worker task.
- `TASK_CARD`: one complete Worker card from the Coordinator.
- `SESSION_REF`: the exact predecessor Session ID, or reserved `latest-coordinator` / `task-owner` lookup selector for a replacement chat. `latest-coordinator` resolves from ledger #680; `task-owner` resolves from the one TASK_REF.
- `SESSION_MODE`: `coordinator`, `worker`, `resume` or `audit` for an explicit override; normally leave it as `auto`.

## Session continuity: reuse or replace

**Default: continue the existing chat.** Do not open a replacement chat just to refresh context or resume work. The same chat keeps its Session ID and role; GitHub is used to reconstruct the current task, branch, lease and exact head.

| Situation | User input | Expected behavior |
|---|---|---|
| Continue the existing Coordinator chat | `PROJECT_REF=https://github.com/web-harvest/web-harvest` | Keep the same Coordinator Session ID; validate its live lease. Renew only with an evidence-bearing HEARTBEAT before expiry; if it expired, post a fresh CLAIM (not a late heartbeat), re-read #680 and win the claim race before group-level writes. |
| Continue the same Coordinator chat after lease expiry | `PROJECT_REF=https://github.com/web-harvest/web-harvest` | Keep the same Session ID, post a fresh Coordinator CLAIM, re-read #680 and win the claim race before group-level writes. Do not use `SESSION_REF`. |
| Continue the existing Worker chat | `PROJECT_REF=https://github.com/web-harvest/web-harvest` | Keep the same Worker Session ID and task/branch; verify ownership and exact head before continuing. If its Worker lease expired, post a fresh Worker CLAIM (not a late heartbeat), re-read task comments and live PR/branch state, and verify this chat still owns the task before editing. |
| Same Worker chat, previous task fully closed | `PROJECT_REF=https://github.com/web-harvest/web-harvest` | Close out/release the previous task first; reuse the Session ID. A new task may be auto-selected only when the newest #680 checkpoint matches the currently valid Coordinator Session ID and exact claim comment; the Coordinator claim/lease is valid; `Checked at` matches the checkpoint comment's GitHub `created_at` within five minutes and is within the profile heartbeat interval; `Main SHA` equals live `main`; the checkpoint says `Dispatch state: OPEN`; and a Worker slot is available. Missing, malformed, stale, superseded or `PAUSED` means no self-claim or branch; never fall back to an older `OPEN` checkpoint. |
| Start an additional independent Worker chat | `PROJECT_REF=https://github.com/web-harvest/web-harvest SESSION_MODE=worker` | Create a new Session ID; self-select only when the newest #680 checkpoint matches the currently valid Coordinator Session ID and exact claim comment; the Coordinator claim/lease is valid; `Checked at` matches the checkpoint comment's GitHub `created_at` within five minutes and is within the profile heartbeat interval; `Main SHA` equals live `main`; the checkpoint says `Dispatch state: OPEN`; and a Worker slot is available. Missing, malformed, stale, superseded or `PAUSED` means no self-claim or branch; never fall back to an older `OPEN` checkpoint. |
| Replace a lost/retired Coordinator chat | See the recovery prompt below | Create a new Coordinator Session ID, point to the predecessor and follow lease-transfer rules. |
| Replace a Worker chat | See the recovery prompt below | Create a new Session ID. Continue the old branch only after an explicit owner handoff or maintainer-authorized transfer. |

### New chat: recover the Coordinator

Use this in a **new chat** when the previous Coordinator chat is unavailable or intentionally retired. You do not need to know the old Session ID; the new chat resolves it from the configured ledger.

```text
PROJECT_REF=https://github.com/web-harvest/web-harvest
SESSION_MODE=resume
SESSION_REF=latest-coordinator

Recover the latest valid Coordinator session from this project's configured ledger (WebHarvest: Issue #680). Treat `latest-coordinator` as a ledger lookup instruction, not as a Session ID. Create a new Session ID; never impersonate the predecessor. Read the complete ledger, resolve the predecessor's latest valid claim/heartbeat/handoff, calculate lease validity from GitHub server-side timestamps, and reconstruct current main, queue, ownership and exact-head checks.

If the predecessor claim expired without a named successor, or a valid HANDOFF names this new Session ID or `UNASSIGNED — released for election`, acquire a fresh Coordinator claim. If HANDOFF names another Session ID, follow that successor's claim chain; do not claim on its behalf. If the chain is missing or ambiguous, stop and report it.

If the predecessor lease is still active and there is no HANDOFF, do not claim, act as Worker or mutate group state. Publish `SESSION STATUS: WAITING_FOR_COORDINATOR_LEASE` with the predecessor Session ID, exact effective claim and server-derived expiry. Keep this same chat/session open; do not publish SESSION CLOSED. When the user next resumes this chat, re-read the complete ledger: if the lease is still active, refresh WAITING; if it expired without a later valid claim or named successor, acquire a fresh Coordinator claim using this session's existing Session ID. No background timer or automatic wake-up is implied. A separate explicit maintainer authorization naming the effective predecessor claim permits early transfer.
```

### Early transfer while the old Coordinator lease is still active

This is **not** part of the normal recovery prompt. Only when the maintainer has intentionally decided to transfer the active lease immediately, send a separate message in the new chat naming the resolved predecessor and stating:

```text
I explicitly authorize immediate Coordinator transfer from the currently effective Coordinator claim to this replacement session. Resolve the current claim from the complete #680 handoff chain, record the exact predecessor Session ID and `Supersedes claim comment: #680 comment <ID>` together with this authorization in the new claim, then re-read #680 and verify that the new claim won before any group-level mutation. Do not supersede any later named successor unless this instruction resolves and explicitly names that effective claim.
```

### New chat: replace a Worker

Use this when the previous Worker chat is unavailable/retired and you know the canonical task Issue or PR, but not the old Session ID:

```text
PROJECT_REF=https://github.com/web-harvest/web-harvest
SESSION_MODE=resume
SESSION_REF=task-owner
TASK_REF=<canonical Issue or PR URL>

I explicitly authorize this replacement session to take over the task and existing branch/PR identified by TASK_REF from its currently recorded owner, provided the predecessor Session ID, repository, branch and exact head SHA resolve uniquely. Create a new Session ID; record the predecessor, successor, authorization and exact head in the canonical task Issue/PR before editing. If any ownership/path/head evidence is ambiguous or missing, stop without changing the branch or creating a duplicate.
```

`task-owner` is a lookup selector, not an identity. The replacement must inspect the task Issue and linked PR comments to resolve exactly one predecessor claim; PR authorship or GitHub assignee alone is not ownership evidence. A valid owner HANDOFF is sufficient only when it names this replacement Session ID as successor. A HANDOFF addressed to another Session ID cannot be reused. Without such a HANDOFF, the explicit maintainer authorization in the prompt is required even if the old Worker lease expired; expiry frees a concurrency slot but never transfers an open PR or unique branch. If you already know the predecessor ID, use that exact ID instead of `task-owner`, retaining the same TASK_REF and authorization rule.

Do not use `SESSION_REF` when continuing the same chat. A new chat is a new session, even when it resumes the same work. Never start a second chat just because a Worker is waiting on CI; the original Worker can continue monitoring and close out in its existing chat.

## WebHarvest auto mode

The profile enables automatic task selection for Worker sessions and sets the default concurrency to one Coordinator plus at most two actively claimed Worker sessions. Expired Worker claims do not consume an active session slot, but an open PR remains occupied and cannot be reassigned.

For lease calculations, GitHub's server-side comment `created_at` is authoritative. A `COORDINATOR CLAIM` must use `Claimed at` matching its own `created_at`; a persistent `Started at` is informational only and never establishes or renews a lease. A `HEARTBEAT` must name the exact `Claim comment`, use `Heartbeat at` matching its own `created_at`, and be posted before the current lease expires; a late heartbeat cannot revive an expired claim. A `CHECKPOINT` uses `Checked at` matching its own `created_at` and never renews a lease. A `HANDOFF`/`CLAIM WITHDRAWN` must name the exact claim it closes and use `Ended at`/`Withdrawn at` matching its own `created_at`. Any `Lease until` must equal `created_at + configured lease duration` within five minutes. Missing or malformed event time, claim reference or expiry means no lease/renewal; fetch raw GitHub metadata, and if it is still unavailable stop ownership-changing writes. Session IDs are opaque and embedded timestamps are not lease evidence. An invalid claim cannot block recovery, but an open PR or unique branch remains occupied.

1. If this same chat already has a verified WebHarvest Session ID, it resumes that role after checking the live claim. A Coordinator must reacquire an expired #680 lease with a fresh claim before any group-level mutation; the Session ID alone does not keep the lease alive.
2. If a task reference or task card is supplied, the session routes to the relevant specialist Worker role.
3. If there is no task reference and no active Coordinator lease in #680, the session attempts the Coordinator claim. It must re-read #680 comments and resolve any simultaneous claim race before acting.
4. A new `SESSION_MODE=auto` chat with a valid Coordinator lease routes to Worker evaluation. An explicit Coordinator-recovery chat (`SESSION_MODE=resume` + `SESSION_REF=latest-coordinator`, or `SESSION_MODE=coordinator`) instead enters `WAITING_FOR_COORDINATOR_LEASE` if that lease is active and has no HANDOFF; it must not be downgraded to Worker or closed. A Worker without an explicit task may self-select only from the newest `COORDINATOR CHECKPOINT` whose Session ID and exact Coordinator claim comment match that live lease, whose Coordinator lease is still valid, whose `Checked at` matches the checkpoint comment's GitHub `created_at` within five minutes and is within the configured heartbeat interval, whose `Main SHA` equals live main, and which explicitly says `Dispatch state: OPEN`. Missing, malformed, stale, superseded or `PAUSED` means fail closed; never fall back to an older `OPEN` checkpoint.
5. If task ownership or claim ordering is ambiguous, it makes no repository changes and reports the exact blocker.

The last recoverable point is the latest verified remote commit and its canonical GitHub record—not an unpushed local edit or an earlier chat summary. Before ending or deliberately switching chats, commit/push material work and update the task Issue/PR (Worker) or #680 (Coordinator) with exact branch/head SHA, acceptance progress, checks, blocker and next action. A replacement chat must re-fetch current refs and exact-head checks before continuing. Uncommitted local files and private chat reasoning cannot be recovered by a different chat.

The Coordinator ledger is [GitHub Issue #680](https://github.com/web-harvest/web-harvest/issues/680). It is specific to WebHarvest; other projects must use the ledger configured in their own project profile.

## WebHarvest policy sources

- [Root agent instructions](../AGENTS.md)
- [Project workflow, priority and verification policy](AGENT_WORKFLOW.md)
- [WebHarvest role catalog](AGENT_ROLES.md)
- [Coordinator memory adapter](AGENT_COORDINATOR_MEMORY.md)
- [WebHarvest roadmap](https://github.com/web-harvest/web-harvest/issues/1)

## Project isolation

A WebHarvest Session ID and ledger entry must never be reused for another project. If an existing chat switches to a different project, it must first hand off its WebHarvest work, then initialize the new project's own profile and session identity. Keep one project per chat by default.



## Server timestamp stamping

For every claim, heartbeat, progress event or Coordinator checkpoint, follow the two-phase procedure in `docs/AGENT_WORKFLOW.md`: post with `PENDING_SERVER_TIMESTAMP`, fetch the exact comment's raw GitHub `created_at`, edit that same comment with the exact UTC value and calculated lease expiry, fetch again, and validate before ownership or dispatch. Never put a browser-local time behind a `Z` suffix.

## Session visibility requirement

Before doing extended work, register this chat in the configured project ledger with SESSION STARTED; after live-state routing, publish SESSION ROUTED and the current ACTIVE, IDLE, WAITING or BLOCKED status. Always acknowledge startup in chat with the Session ID, role, ledger event link, task or idle reason, and next action. See docs/AGENT_MULTI_PROJECT_PROTOCOL.md for the event contract. A Worker routed while Dispatch is PAUSED must report IDLE rather than disappearing without a record.

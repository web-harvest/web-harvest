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
- `SESSION_REF`: the previous Session ID when replacing/recovering a lost chat. In a new Coordinator chat, use the reserved value `latest-coordinator` to resolve the predecessor from ledger #680; for Worker recovery, supply the exact predecessor Session ID.
- `SESSION_MODE`: `coordinator`, `worker`, `resume` or `audit` for an explicit override; normally leave it as `auto`.

## Session continuity: reuse or replace

**Default: continue the existing chat.** Do not open a replacement chat just to refresh context or resume work. The same chat keeps its Session ID and role; GitHub is used to reconstruct the current task, branch, lease and exact head.

| Situation | User input | Expected behavior |
|---|---|---|
| Continue the existing Coordinator chat | `PROJECT_REF=https://github.com/web-harvest/web-harvest` | Keep the same Coordinator Session ID; validate/renew its lease before group-level writes. |
| Continue the same Coordinator chat after lease expiry | `PROJECT_REF=https://github.com/web-harvest/web-harvest` | Keep the same Session ID, post a fresh Coordinator CLAIM, re-read #680 and win the claim race before group-level writes. Do not use `SESSION_REF`. |
| Continue the existing Worker chat | `PROJECT_REF=https://github.com/web-harvest/web-harvest` | Keep the same Worker Session ID and task/branch; verify ownership and exact head before continuing. |
| Same Worker chat, previous task fully closed | `PROJECT_REF=https://github.com/web-harvest/web-harvest` | Close out/release the previous task first; auto-select a new independent task only with a fresh `Dispatch state: OPEN` checkpoint and an available slot. Otherwise remain unclaimed; reuse the Session ID. |
| Start an additional independent Worker chat | `PROJECT_REF=https://github.com/web-harvest/web-harvest SESSION_MODE=worker` | Create a new Session ID; self-select only if a Worker slot is available and the latest fresh Coordinator checkpoint explicitly says `Dispatch state: OPEN`. Otherwise remain unclaimed. |
| Replace a lost/retired Coordinator chat | See the recovery prompt below | Create a new Coordinator Session ID, point to the predecessor and follow lease-transfer rules. |
| Replace a Worker chat | See the recovery prompt below | Create a new Session ID. Continue the old branch only after an explicit owner handoff or maintainer-authorized transfer. |

### New chat: recover the Coordinator

Use this in a **new chat** when the previous Coordinator chat is unavailable or intentionally retired. You do not need to know the old Session ID; the new chat resolves it from the configured ledger.

```text
PROJECT_REF=https://github.com/web-harvest/web-harvest
SESSION_MODE=resume
SESSION_REF=latest-coordinator

Recover the latest valid Coordinator session from this project's configured ledger (WebHarvest: Issue #680). Treat `latest-coordinator` as a ledger lookup instruction, not as a Session ID. Create a new Session ID; never impersonate the predecessor. Read the complete ledger, resolve the predecessor's latest valid claim/heartbeat/handoff, calculate lease validity from GitHub server-side timestamps, and reconstruct current main, queue, ownership and exact-head checks.

If the predecessor recorded HANDOFF or its lease has expired, acquire a fresh Coordinator claim. Re-read the full ledger after posting and verify that this new claim won before any group-level mutation. Publish a recovery checkpoint with the current main SHA and `Dispatch state: PAUSED` until the queue and closeout-first gate have been reviewed.

If the predecessor lease is still active and there is no HANDOFF, do not claim, do not act as Worker and do not mutate group state. Stop and report the predecessor Session ID and exact lease expiry; wait for HANDOFF/expiry or ask the maintainer for a separate, explicit early-transfer authorization.
```

### Early transfer while the old Coordinator lease is still active

This is **not** part of the normal recovery prompt. Only when the maintainer has intentionally decided to transfer the active lease immediately, send a separate message in the new chat naming the resolved predecessor and stating:

```text
I explicitly authorize immediate Coordinator lease transfer from <exact predecessor Session ID> to this replacement session. Record this authorization in the new claim, then re-read #680 and verify that the new claim won before any group-level mutation.
```

### New chat: replace a Worker

For Worker recovery, use `SESSION_MODE=resume` with the exact predecessor Worker Session ID. Create a new Session ID. Do not edit or push the old branch until the canonical Issue/PR records an explicit owner HANDOFF or maintainer-authorized transfer. If ownership cannot be established, stop without creating a duplicate branch or PR.

Do not use `SESSION_REF` when continuing the same chat. A new chat is a new session, even when it resumes the same work. Never start a second chat just because a Worker is waiting on CI; the original Worker can continue monitoring and close out in its existing chat.

## WebHarvest auto mode

The profile enables automatic task selection for Worker sessions and sets the default concurrency to one Coordinator plus at most two actively claimed Worker sessions. Expired Worker claims do not consume an active session slot, but an open PR remains occupied and cannot be reassigned.

For lease calculations, GitHub's server-side comment `created_at` is authoritative. On a CLAIM, `Claimed at`/`Started at` (when used as the claim time) must match `created_at`; on HEARTBEAT/PROGRESS, `Heartbeat at`/`Progress at`/`Checked at` must match that comment's `created_at`. A persistent `Started at` is the original session start and is not compared with later heartbeat comments. `Lease until` must match `created_at + configured lease duration`, each within five minutes. Missing/malformed event-time or expiry fields cannot establish or renew a lease. Session IDs are opaque and their embedded timestamps do not determine lease validity. An inconsistent declared event/expiry time invalidates the claim/renewal for routing, but never releases an open PR or unique branch.

1. If this same chat already has a verified WebHarvest Session ID, it resumes that role after checking the live claim. A Coordinator must reacquire an expired #680 lease with a fresh claim before any group-level mutation; the Session ID alone does not keep the lease alive.
2. If a task reference or task card is supplied, the session routes to the relevant specialist Worker role.
3. If there is no task reference and no active Coordinator lease in #680, the session attempts the Coordinator claim. It must re-read #680 comments and resolve any simultaneous claim race before acting.
4. If a valid Coordinator lease already exists, the session routes to Worker mode. A Worker without an explicit task may select one unclaimed, ready, independent Issue only when the latest valid #680 checkpoint says `Dispatch state: OPEN`, the profile permits auto-selection and a Worker slot is available. If the state is `PAUSED`, missing, stale or invalid, do not claim or create a branch; await a direct task card or a later `OPEN` checkpoint.
5. If task ownership or claim ordering is ambiguous, it makes no repository changes and reports the exact blocker.

The Coordinator ledger is [GitHub Issue #680](https://github.com/web-harvest/web-harvest/issues/680). It is WebHarvest-specific; another project must use its own profile and ledger.

## WebHarvest policy sources

- [Root agent instructions](../AGENTS.md)
- [Project workflow, priority and verification policy](AGENT_WORKFLOW.md)
- [WebHarvest role catalog](AGENT_ROLES.md)
- [Coordinator memory adapter](AGENT_COORDINATOR_MEMORY.md)
- [WebHarvest roadmap](https://github.com/web-harvest/web-harvest/issues/1)

## Project isolation

A WebHarvest Session ID and ledger entry must never be reused for another project. If an existing chat switches to a different project, it must first hand off its WebHarvest work, then initialize the new project's own profile and session identity. Keep one project per chat by default.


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
- `SESSION_REF`: the previous Session ID when replacing/recovering a lost chat.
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

### Copy-ready replacement prompt

Use this only in a **new chat** when the old chat is unavailable or intentionally retired. Replace the Session ID with the exact predecessor ID from the GitHub claim/ledger.

```text
PROJECT_REF=https://github.com/web-harvest/web-harvest
SESSION_MODE=resume
SESSION_REF=<exact predecessor Session ID>

Recover the predecessor's recorded role and task from GitHub. Create a new Session ID; never impersonate the predecessor. Re-read the complete relevant ledger/task comments, current branch and PR head, ownership, lease and exact-head checks before acting.

If the predecessor is the Coordinator and its lease is still active, do not silently take it over. I explicitly authorize immediate Coordinator lease transfer from that predecessor to this replacement session. Record this authorization, create the new claim, re-read the ledger and verify the winning claim before any group-level mutation. If this authorization sentence is absent, wait for a valid handoff or lease expiry.

If the predecessor is a Worker, do not edit or push its branch until the canonical Issue/PR records an explicit handoff or maintainer-authorized ownership transfer. If ownership cannot be established, stop without creating a duplicate task or branch.
```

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


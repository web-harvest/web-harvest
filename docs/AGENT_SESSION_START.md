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

Continue the existing chat by default. A same-chat continuation retains its verified Session ID; a replacement chat creates a new Session ID and uses the appropriate lookup selector. A dispatched Worker derives its new Session ID from the accepted Dispatch ID as defined in Protocol §1.1 (`web-harvest:session:dispatch:<Dispatch ID>`); only a new chat without a Dispatch ID derives it from the raw GitHub `SESSION STARTED` comment ID (`web-harvest:session:gh-comment:<comment-id>`). No runtime-provided chat ID is required or to be invented. All routing, WAITING, claim eligibility, lease, takeover and closeout behavior is defined only in [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md) §§1–7.

### Coordinator recovery invocation

For a genuinely new chat replacing a Coordinator, use:

```text
PROJECT_REF=https://github.com/web-harvest/web-harvest
SESSION_MODE=resume
SESSION_REF=latest-coordinator
```

Then follow the normative Coordinator recovery state machine. Do not interpret this prompt as authorization to supersede an active lease.

### Worker recovery invocation

For a genuinely new chat replacing a Worker, use:

```text
PROJECT_REF=https://github.com/web-harvest/web-harvest
SESSION_MODE=resume
SESSION_REF=task-owner
TASK_REF=<canonical Issue or PR URL>
```

The normative takeover requirements apply. The lookup selector does not itself authorize transfer.

## Manual Worker wake-up and replacement

The normative status transitions, evidence gates and full prompt templates are in [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md) §6.1.1. Manual transport means a prompt is prepared for the Maintainer to paste; it is never evidence that another chat was sent a message or resumed.

### Resume the existing Worker chat

When the original Worker chat is available, paste the Coordinator's resume prompt into that **same chat**. It must identify the exact existing Session ID, Dispatch, Task Card and verified authorization. The Worker retains its Session ID, re-reads GitHub and does not create another SESSION STARTED or duplicate a valid claim, branch or PR.

Example:

```text
RESUME_EXISTING_SESSION — paste into the original Worker chat.
PROJECT_REF=https://github.com/web-harvest/web-harvest
SESSION_MODE=resume
SESSION_REF=<exact existing Worker Session ID>
DESTINATION=RESUME_EXISTING_SESSION
TASK_REF=<canonical Issue URL>
LEDGER_REF=https://github.com/web-harvest/web-harvest/issues/680
DISPATCH_ID=<existing Dispatch ID>
SESSION_ID=<exact existing Worker Session ID>
TASK_CARD=<exact Task Card comment ID>
MAINTAINER_AUTHORIZATION=<exact authorization comment ID>
AUTHORIZATION_ADDENDUM=<exact addendum ID, or NONE>

Keep the existing Session ID. Re-read the task, complete ledger/thread evidence,
authorization, effective claim, resources and live main. Do not duplicate an
existing valid claim. If a fresh claim is required, publish it only after
authorization and pass §3.8 before editing. Stop if the authorized base SHA
changed. Do not merge or close the Issue unless separately authorized.
```

### Replace an unavailable Worker chat

If the original chat is unavailable or terminal, open a **new chat** and use `SESSION_MODE=worker` with the existing Dispatch and canonical task. The new chat must register a new server-derived Session ID; it must never reuse the predecessor ID or assume access to the predecessor's private transcript/local worktree.

Example:

```text
REPLACE_UNAVAILABLE_SESSION — open a NEW chat; create a NEW Session ID.
PROJECT_REF=https://github.com/web-harvest/web-harvest
SESSION_MODE=worker
TASK_REF=<canonical Issue URL>
LEDGER_REF=https://github.com/web-harvest/web-harvest/issues/680
DISPATCH_ID=<existing Dispatch ID>
TASK_CARD=<exact Task Card comment ID>
PREDECESSOR_SESSION_ID=<exact predecessor Session ID, or RESOLVE_FROM_GITHUB>
PREDECESSOR_CLAIM=<effective predecessor claim ID, or RESOLVE_FROM_GITHUB>
TRANSFER_AUTHORIZATION=<exact HANDOFF/Maintainer authorization ID, or NONE>
TAKEOVER_AUTHORIZATION_INTENT=EXPLICIT_ONE_TIME_MAINTAINER_AUTHORIZATION_REQUEST
```

A live predecessor claim requires exact transfer authority naming predecessor and successor sessions and the affected resources. Expiry alone does not transfer an open Issue, PR or branch. A valid HANDOFF must name this exact successor. If the acting GitHub identity/permission or raw authorization read-back cannot be verified, remain BLOCKED. The full contract is Protocol §6.1.1 and §5.2.

## WebHarvest adapter values

- Canonical project: `https://github.com/web-harvest/web-harvest`.
- Coordinator ledger: Issue #680.
- Coordinator and Worker lease duration: four hours.
- Ownership heartbeat interval: 60 minutes.
- Maximum active Worker sessions: two.
- Worker auto-selection: enabled only under the newest valid Coordinator checkpoint with `Dispatch state: OPEN`.

All state transitions, timestamp validation, claim formats, transfer rules, dispatch gating and merge authority are normative only in [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md). The workflow document supplies product priority, engineering and CI policy; this file supplies invocation examples only.

## WebHarvest policy sources

- [Root agent instructions](../AGENTS.md)
- [Project workflow, priority and verification policy](AGENT_WORKFLOW.md)
- [WebHarvest role catalog](AGENT_ROLES.md)
- [Coordinator memory adapter](AGENT_COORDINATOR_MEMORY.md)
- [WebHarvest roadmap](https://github.com/web-harvest/web-harvest/issues/1)

## Project isolation

A WebHarvest Session ID and ledger entry must never be reused for another project. If an existing chat switches to a different project, it must first hand off its WebHarvest work, then initialize the new project's own profile and session identity. Keep one project per chat by default.



## Server timestamp stamping

Follow the mandatory two-phase server timestamp procedure in [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md) §3.5. This adapter does not define an alternative timestamp format.

## Session visibility requirement

Follow the single lifecycle and registry contract in [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md) §§2 and 7. WebHarvest's event prefixes and ledger location are configured in `.agent/project.yml` (Issue #680).

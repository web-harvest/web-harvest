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

Continue the existing chat by default. A same-chat continuation retains its verified Session ID; a replacement chat creates a new Session ID and uses the appropriate lookup selector. A new chat bootstraps that ID from its `SESSION STARTED` ledger comment as defined in Protocol §1.1 (`web-harvest:session:gh-comment:<comment-id>`); no runtime-provided chat ID is required or to be invented. All routing, WAITING, claim eligibility, lease, takeover and closeout behavior is defined only in [AGENT_MULTI_PROJECT_PROTOCOL.md](AGENT_MULTI_PROJECT_PROTOCOL.md) §§1–7.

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
TASK_CARD=<Coordinator recovery Task Card with new continuation Dispatch ID>
```

The normative takeover requirements apply. The lookup selector does not itself authorize transfer. For a replacement Worker, provide the Coordinator's recovery Task Card with a new continuation Dispatch ID and a new Session ID derived from it; the card must identify the predecessor claim, exact authorization, current resources/HEAD and remaining acceptance items. Do not reuse the predecessor Session ID or Dispatch ID.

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

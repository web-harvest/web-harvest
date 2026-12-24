# WebHarvest project session adapter

This file contains only WebHarvest-specific invocation details. The project-neutral protocol is selected through the authoritative [protocol registry](../.agent/protocol-registry.yml); load the registered `normative_path` for the resolved version. The profile is [.agent/project.yml](../.agent/project.yml); its schema is [AGENT_PROJECT_PROFILE_SCHEMA.md](AGENT_PROJECT_PROFILE_SCHEMA.md).

## Start or resume

Use the one-line wake-up prompt defined by the selected normative protocol; resolve that document through the [protocol registry](../.agent/protocol-registry.yml). For this project, the complete normal input is:

```text
PROJECT_REF=https://github.com/web-harvest/web-harvest
```

`SESSION_MODE` defaults to `auto`; do not ask the user to repeat it or supply a role. Treat this one line as an instruction to bootstrap, select/resume the role and execute the work. Keep routine execution quiet and return only a concise outcome/blocker.

Optional inputs:
- `PROTOCOL_VERSION`: optional `vN` pin for a genuinely new session; when omitted, resolve to the validated registry default. A same-chat continuation keeps its immutable Session pin, and a replacement chat explicitly carries forward the predecessor's version.
- `TASK_REF`: a WebHarvest Issue or PR URL when starting a specific Worker task.
- `TASK_CARD`: one complete Worker card from the Coordinator.
- `SESSION_REF`: the exact predecessor Session ID, or reserved `latest-coordinator` / `task-owner` lookup selector for a replacement chat. `latest-coordinator` resolves from ledger #680; `task-owner` resolves from the one TASK_REF.
- `SESSION_MODE`: `coordinator`, `worker`, `resume` or `audit` for an explicit override; normally leave it as `auto`.

## Protocol version resolution

Before role routing or any ownership-changing operation, validate `.agent/protocol-registry.yml` and resolve the selected normative document. Resolution order: immutable same-chat Session pin; explicit predecessor version for a replacement chat; permitted explicit `PROTOCOL_VERSION=vN` for a new session; otherwise registry `default_version`. Pre-registry records use only `legacy_unversioned_version`. The resolved version must match the Task Card, Dispatch, exact-session authorization and all session/Worker events. Fail closed on unknown versions, lifecycle/selectability/pilot-scope violations, invalid registry or mismatch. Startup output reports the resolved version and source (`PINNED_CONTINUATION`, `EXPLICIT_PROMPT`, `REGISTRY_DEFAULT` or `LEGACY_UNVERSIONED_FALLBACK`). The selected normative document owns all protocol semantics; this adapter does not duplicate them.

## Coordinator-led, Worker-owned delivery

Follow §4.3 in the normative document selected by the [protocol registry](../.agent/protocol-registry.yml): the Coordinator manages the queue and assigns independent bounded deliverables to separate Workers by default. Each Worker owns one task, one branch and one PR from inspection through implementation, tests, CI remediation, self-review and merge-ready handoff.

- Start multiple independent Worker sessions up to the profile's configured limit; do not serialize unrelated work behind a merge-ready PR.
- The Coordinator handles task selection, exact-scope authorization, dispatch, progress supervision, independent review and merge/Issue-close decisions.
- A Worker does not wait for routine Coordinator approval after its entry validator is VALID. For an in-scope WRITE task, the Coordinator automatically derives the exact-session authorization from the standing grant after SESSION STARTED / ACCEPTED; no per-task Maintainer approval prompt is required. The Worker resolves in-scope implementation and CI failures itself and hands off only when its PR is complete and verified.
- Every Worker handoff states the specialist role, canonical task, exact Session ID, Dispatch ID and one complete prompt. Never claim it was sent.
- PROMPT_READY is manual copy/paste only. The Coordinator cannot send to or wake another ChatGPT chat.

## Session continuity: reuse or replace

There are exactly two Worker continuation destinations; their authority, claim and validation semantics are defined only in §5.2.1 in the normative document selected by the [protocol registry](../.agent/protocol-registry.yml).

- `SAME_CHAT_RESUME`: continue in the exact existing Worker chat. Preserve its verified Session ID and role; do not create another `SESSION STARTED`, Dispatch, duplicate claim, branch or PR. Re-read live state and follow the same-owner claim rules.
- `NEW_CHAT_REPLACEMENT`: a genuinely new chat uses a new continuation Dispatch ID and a new Session ID, with exact predecessor ownership reconstruction, explicit transfer authorization, one fresh claim and one applicable entry validation.

Session ID derivation is identical to Protocol §1.1:
- Dispatched Worker: `web-harvest:session:dispatch:<exact Dispatch ID>`.
- New chat without a Dispatch ID: `web-harvest:session:gh-comment:<raw SESSION STARTED comment ID>`.
- Same-chat continuation: retain the already verified Session ID; do not register a second `SESSION STARTED`.

### Coordinator recovery invocation

For a genuinely new chat replacing a Coordinator, use:

```text
PROJECT_REF=https://github.com/web-harvest/web-harvest
SESSION_MODE=resume
SESSION_REF=latest-coordinator
```

Then follow the normative Coordinator recovery state machine. Do not interpret this prompt as authorization to supersede an active lease.

### Worker recovery invocation

For a genuinely new chat replacing a Worker, the Coordinator must supply a replacement Task Card with a new continuation Dispatch ID, the new Dispatch-derived Session ID, exact predecessor claim/ownership chain, exact authorization, current PR/branch/HEAD/base, allowed paths and one next action. Use:

```text
PROJECT_REF=https://github.com/web-harvest/web-harvest
SESSION_MODE=resume
SESSION_REF=task-owner
TASK_REF=<canonical Issue or PR URL>
TASK_CARD=<complete Coordinator replacement packet>
```

The lookup selector does not authorize transfer. Register the new chat once, verify the exact authorization, claim once and run the applicable entry validator once; proceed immediately after VALID. If the exact authorization is already present and verified at startup, do not request or prepare a redundant wake-up prompt.

For a same-chat continuation, paste a complete `RESUME_PROMPT_READY` packet into the exact existing Worker chat. That status means prepared for manual copy/paste only; it is not SENT, DELIVERED, ACKNOWLEDGED or WORKER_ACTIVE. Manual copy/paste is the only supported transport. ChatGPT does not send to, spawn or wake another chat, and does not background-poll. Do not add a separate Worker ACK, ROUTED event or routine ACTIVE status.

## WebHarvest adapter values

- Canonical project: `https://github.com/web-harvest/web-harvest`.
- Coordinator ledger: Issue #680.
- Coordinator and Worker lease duration: four hours.
- Ownership heartbeat interval: 60 minutes.
- Maximum active Worker sessions: three.
- Worker auto-selection: enabled only under the newest valid Coordinator checkpoint with `Dispatch state: OPEN`.

All state transitions, timestamp validation, claim formats, transfer rules, dispatch gating and merge authority are normative only in [protocol registry](../.agent/protocol-registry.yml). The workflow document supplies product priority, engineering and CI policy; this file supplies invocation examples only.

## WebHarvest policy sources

- [Root agent instructions](../AGENTS.md)
- [Project workflow, priority and verification policy](AGENT_WORKFLOW.md)
- [WebHarvest role catalog](AGENT_ROLES.md)
- [Coordinator memory adapter](AGENT_COORDINATOR_MEMORY.md)
- [WebHarvest roadmap](https://github.com/web-harvest/web-harvest/issues/1)

## Project isolation

A WebHarvest Session ID and ledger entry must never be reused for another project. If an existing chat switches to a different project, it must first hand off its WebHarvest work, then initialize the new project's own profile and session identity. Keep one project per chat by default.



## Server timestamp stamping

Follow the mandatory two-phase server timestamp procedure in the normative document selected by the [protocol registry](../.agent/protocol-registry.yml), §3.5. This adapter does not define an alternative timestamp format.

## Session visibility requirement

Follow the single lifecycle and registry contract in the normative document selected by the [protocol registry](../.agent/protocol-registry.yml), §§2 and 7. WebHarvest's event prefixes and ledger location are configured in `.agent/project.yml` (Issue #680).

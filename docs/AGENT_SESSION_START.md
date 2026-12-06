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

## WebHarvest auto mode

The profile enables automatic task selection for Worker sessions and sets the default concurrency to one Coordinator plus at most three actively claimed Worker sessions. Expired Worker claims do not consume an active session slot, but an open PR remains occupied and cannot be reassigned.

1. If this same chat already has a verified WebHarvest Session ID, it resumes that role after checking the live claim. A Coordinator must reacquire an expired #680 lease with a fresh claim before any group-level mutation; the Session ID alone does not keep the lease alive.
2. If a task reference or task card is supplied, the session routes to the relevant specialist Worker role.
3. If there is no task reference and no active Coordinator lease in #680, the session attempts the Coordinator claim. It must re-read #680 comments and resolve any simultaneous claim race before acting.
4. If a valid Coordinator lease already exists, the session routes to Worker mode and may select one unclaimed, ready, independent WebHarvest Issue after checking all open PRs, branches, dependencies and changed paths.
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


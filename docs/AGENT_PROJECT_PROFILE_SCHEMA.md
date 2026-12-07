# Project Agent Profile Schema

**Schema version:** 1  
**Canonical path:** `.agent/project.yml` at the project's anchor repository root.

The profile connects the project-neutral coordination protocol to one project's repositories, policies, trackers, ledger, execution runtime and verification gates. Missing or contradictory mandatory fields cause read-only discovery; agents must not guess replacements.

## 1. Structure

```yaml
schema_version: 1
agent_protocol_version: 1

project:
  id: stable-kebab-case-id
  name: Human readable name
  description: Short scope statement
  anchor_repository: https://github.com/example/project-anchor

repositories:
  - id: project-anchor
    url: https://github.com/example/project-anchor
    role: primary
    default_branch: main

instructions:
  root: AGENTS.md
  workflow: docs/AGENT_WORKFLOW.md
  roles: docs/AGENT_ROLES.md
  session_guide: docs/AGENT_SESSION_START.md
  coordinator_memory: docs/AGENT_COORDINATOR_MEMORY.md
  generic_protocol: docs/AGENT_MULTI_PROJECT_PROTOCOL.md
  additional: []

decisions:
  sources: []

work_tracking:
  provider: github-issues-pulls
  repositories:
    - project-anchor

coordination:
  provider: github-issue-comment-ledger
  ledger:
    repository: project-anchor
    issue: 1
  lease_hours: 4
  heartbeat_minutes: 60
  event_prefixes:
    - COORDINATOR CLAIM
    - COORDINATOR HEARTBEAT
    - COORDINATOR CHECKPOINT
    - COORDINATOR HANDOFF
    - COORDINATOR CLAIM WITHDRAWN

agent_execution:
  provider: chatgpt-web
  authentication: chatgpt-account
  execution_environment: browser-conversation
  delegation: none
  max_parallel_workers: 0
  worker_self_selection: false
  background_execution: false
  repository_write_provider: github-mcp-write
  verification_provider: github-actions

work_selection:
  priority_policy: docs/AGENT_WORKFLOW.md
  readiness_policy: docs/AGENT_WORKFLOW.md
  auto_select_worker_task: false
  max_parallel_workers: 0

verification:
  policy: docs/AGENT_WORKFLOW.md
  exact_revision_required: true
  preserve_all_configured_gates: true
  non_substitutable_gates: []

safety:
  release_authorization: maintainer
  production_deployment_authorization: maintainer
  destructive_repository_actions: maintainer
  credential_changes: maintainer
  cross_project_sessions: disabled
```

## 2. Required fields and validation

- `schema_version`: supported integer for the profile structure.
- `agent_protocol_version`: supported integer for the reusable session/coordination protocol.
- `project.id`: stable, unique, immutable lowercase kebab-case ID.
- `project.name`: non-empty display name.
- `project.anchor_repository`: matches exactly one repository entry with role `primary`.
- `repositories[]`: complete project scope; each ID and URL unique, each with a default branch.
- `instructions.root` and `instructions.workflow`: existing authoritative policy files.
- `instructions.roles`: existing role catalog or explicitly null.
- `work_tracking.provider`: supported adapter; `work_tracking.repositories` references only declared repository IDs.
- `coordination.provider` and `coordination.ledger`: supported and readable before any ownership claim.
- `agent_execution.provider`: actual runtime adapter, not an aspiration.
- `agent_execution.repository_write_provider`: a connector exposing real branch/file/commit/PR write operations. Read-only search is insufficient.
- `agent_execution.background_execution`: explicit boolean. Do not imply background work when false.
- `agent_execution.delegation`: `none` disables independent Worker sessions.
- `agent_execution.max_parallel_workers` and `work_selection.max_parallel_workers`: both zero when delegation is `none`; otherwise a positive cap no greater than the execution provider supports.
- `work_selection.auto_select_worker_task`: explicit boolean; must be false when delegation is `none`.
- `verification.policy`: existing source of project verification rules.
- `safety.*`: explicit authority boundaries; no implicit permission to publish, deploy or destroy.

For the WebHarvest `chatgpt-web` adapter, the current ordinary ChatGPT browser conversation is the only Coordinator. It does not create, message or simulate Worker chats. The standard ChatGPT GitHub app is read-only; the named write provider must be present in the active conversation or repository mutations fail closed. GitHub Actions verifies code and security; it does not run an LLM.

## 3. Extension rules

Profiles may add repository roles, decision sources, Coordinator lease/heartbeat settings, readiness/priority policy, non-substitutable verification gates, project safety rules and non-secret adapter configuration. Extensions may not redefine schema v1 fields.

Never store credentials, access tokens, passwords, private keys or secret values in the profile.

## 4. Multi-repository identity

A logical project may include many repositories but has one anchor profile:
- `project.anchor_repository` is the canonical PROJECT_REF for repository-backed protocol v1;
- exactly one repository has role `primary` and matches the anchor;
- the profile is maintained in the primary repository;
- secondary-repository task references retain their own repository identity;
- membership is explicit and must not be inferred from organization ownership.

## 5. Adapter contract

Provider strings identify actual integrations, not aspirations. The baseline work-tracking and coordination adapters are:
- `github-issues-pulls`
- `github-issue-comment-ledger`

Other providers may be declared only when their operations and read/write guarantees are documented and available. Otherwise, sessions remain read-only.

The checked-in `.agent/project.yml` is the WebHarvest reference profile. It uses one prompt-driven browser Coordinator, no AI Worker delegation and GitHub Actions for deterministic verification.

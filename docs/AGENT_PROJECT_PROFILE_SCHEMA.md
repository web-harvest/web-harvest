# Project Agent Profile Schema

**Schema version:** 1  
**Canonical path:** `.agent/project.yml` at the project's anchor repository root.

The profile is the adapter between the project-neutral coordination protocol and one project's repositories, policies, trackers, ledger and verification gates. It is configuration, not executable code. Missing or contradictory mandatory fields cause read-only discovery; agents must not guess replacements.

## 1. Structure

```yaml
schema_version: 1
protocol_registry: .agent/protocol-registry.yml

project:
  id: stable-kebab-case-id
  name: Human readable project name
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
  additional: []

decisions:
  sources: []

work_tracking:
  provider: github-issues-pulls
  repositories:
    - project-anchor
  task_authorization:
    event_prefixes:
      - MAINTAINER AUTHORIZATION
    maintainer_allowlist: []

coordination:
  provider: github-issue-comment-ledger
  ledger:
    repository: project-anchor
    issue: 1
  lease_hours: 4
  heartbeat_minutes: 60
  worker_lease_hours: 4
  worker_heartbeat_minutes: 60
  transport:
    mode: manual-chatgpt
    automatic_session_creation: false
    background_polling: false
    worker_runtime: manual-chatgpt-only
  event_prefixes:
    - COORDINATOR CLAIM
    - COORDINATOR HEARTBEAT
    - COORDINATOR CHECKPOINT
    - COORDINATOR HANDOFF
    - COORDINATOR CLAIM WITHDRAWN

work_selection:
  priority_policy: docs/AGENT_WORKFLOW.md
  readiness_policy: docs/AGENT_WORKFLOW.md
  auto_select_worker_task: false
  max_parallel_workers: 2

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
- `protocol_registry`: required path to the single authoritative protocol registry; it must exist, validate and resolve the selected normative document before ownership-changing work.
- `project.id`: stable, unique, immutable lowercase kebab-case ID.
- `project.name`: non-empty display name.
- `project.anchor_repository`: matches exactly one repository entry with role `primary`.
- `repositories[]`: complete project scope; each ID and URL unique, each with a default branch.
- `instructions.root` and `instructions.workflow`: existing authoritative policy files.
- `instructions.roles`: existing role catalog or explicitly null.
- `work_tracking.provider`: supported adapter; `work_tracking.repositories` references only declared repository IDs.
- `coordination.provider` and `coordination.ledger`: supported and readable before any ownership claim.
- `work_selection.auto_select_worker_task`: explicit boolean; default false.
- `work_selection.max_parallel_workers`: positive integer; counts active Worker sessions with unexpired claims/heartbeats, not all open PRs. An open PR remains occupied after its Worker lease expires.
- `verification.policy`: existing source of project verification rules.
- `safety.*`: explicit authority boundaries; no implicit permission to publish, deploy or destroy.

## 3. Protocol registry and version resolution

The profile MUST contain exactly one top-level `protocol_registry` path (WebHarvest: `.agent/protocol-registry.yml`). Do not define `agent_protocol_version`, a competing default, or a fallback protocol version in the profile or schema. The registry alone defines `default_version`, `legacy_unversioned_version`, each version's normative path, lifecycle, selectability, compatibility and optional pilot scope.

Coordinator and Worker prompts accept optional `PROTOCOL_VERSION=vN`. Resolve a same-chat continuation from its immutable Session pin; require a replacement chat to explicitly carry forward its predecessor's version; accept an explicit version for a new session only when the registry permits it; otherwise use the validated registry default. Pre-registry records use only `legacy_unversioned_version`. The resolved version must match Task Card, Dispatch, authorization and session/Worker events. Invalid registry, unknown version, lifecycle/scope violation or mismatch fails closed. Startup output states the resolved version and resolution source. Normative resolver rules live in the selected versioned protocol document, not in this profile schema.

## 4. Extension rules

Profiles may add repository roles, decision sources, Coordinator and Worker lease/heartbeat settings, readiness/priority policy, non-substitutable verification gates, project safety rules and non-secret adapter configuration. Extensions may not redefine schema v1 fields.

coordination.transport declares the actual session transport. For this WebHarvest adapter, mode: manual-chatgpt and worker_runtime: manual-chatgpt-only mean a human must open each chat; automatic_session_creation and background_polling are explicitly false. A chat cannot spawn/resume another chat or guarantee background polling. GitHub Actions is not an agent runtime and Copilot is not a Worker runtime. Do not configure aspirational or unavailable transports.

`work_tracking.task_authorization` is a separate task-authority adapter, not part of `coordination.event_prefixes`:
- `event_prefixes` lists task-scoped authority event names recorded on canonical task Issues/PRs. WebHarvest registers both direct `MAINTAINER AUTHORIZATION` and `COORDINATOR AUTHORIZATION (DERIVED FROM STANDING MAINTAINER AUTHORIZATION)` events. A derived event is valid only when it references a verified standing Maintainer grant and the exact currently valid Coordinator claim/session; it is not a new independent Maintainer grant. Neither authority event belongs in `coordination.event_prefixes`.
- `maintainer_allowlist` is an optional list of exact GitHub logins used only when the provider cannot expose repository collaborator permission. An empty or absent list disables this fallback. If collaborator permission is available, the author must independently have `admin` or `maintain`; an allowlist entry cannot override a returned lower permission.



Never store credentials, access tokens, passwords, private keys or secret values in the profile.

## 5. Multi-repository identity

A logical project may include many repositories but has one anchor profile:
- `project.anchor_repository` is the canonical PROJECT_REF for repository-backed protocol v3;
- exactly one repository has role `primary` and matches the anchor;
- the profile is maintained in the primary repository;
- secondary-repository task references retain their own repository identity;
- membership is explicit and must not be inferred from organization ownership.

## 6. Adapter contract

Provider strings identify actual integrations, not aspirations. The pilot adapters are:
- `github-issues-pulls`
- `github-issue-comment-ledger`

Task-authority event recognition is configured separately under `work_tracking.task_authorization`; it does not extend the Coordinator/session event registry. The GitHub adapter must expose raw comment author identity and either repository collaborator permission (`admin`/`maintain`) or an explicitly configured exact-login allowlist fallback. If neither can be verified, Maintainer authorization is unavailable and ownership-changing work remains read-only.

Other providers may be declared only when their operations and read/write guarantees are documented and available. Otherwise, sessions remain read-only.

The checked-in `.agent/project.yml` is the WebHarvest reference profile. Its repository, roadmap, ledger Issue, roles, priority rules and CI gates are deliberately outside this generic schema.


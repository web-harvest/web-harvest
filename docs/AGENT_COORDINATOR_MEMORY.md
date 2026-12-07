# WebHarvest Coordinator Memory Adapter

**Project profile:** [.agent/project.yml](../.agent/project.yml)  
**Operational ledger:** [Issue #680](https://github.com/web-harvest/web-harvest/issues/680)  
**Product roadmap:** [Issue #1](https://github.com/web-harvest/web-harvest/issues/1)

This adapter defines the single-Coordinator operating model for ordinary ChatGPT browser Chat on the Free plan. It does not define or imply background agents, independent Worker chats or Codex Cloud.

## 1. Authority and durable state

| Layer | Authority |
|---|---|
| Repository policy and accepted product decisions | Governs work, architecture and safety |
| GitHub Issues, PRs, branches, commits and Actions | Authoritative code, task, ownership and verification state |
| Issue #680 | Coordinator claim, heartbeat, checkpoint and handoff journal |
| This ChatGPT conversation | Temporary execution context; not authoritative after the last durable GitHub update |

Issue #680 remains open permanently while this process is in use. Do not create administrative Issues or PRs for ordinary session starts, status reports or task selection. Keep the queue in canonical GitHub Issues/PRs; #680 stores compact snapshots and links, not a duplicate queue.

## 2. One browser conversation is the Coordinator

- Keep one persistent ChatGPT conversation at https://chatgpt.com/ as WebHarvest Coordinator.
- Normal startup/resume input: `PROJECT_REF=https://github.com/web-harvest/web-harvest`.
- An optional `TASK_REF` asks the Coordinator to prioritize an existing Issue/PR; it does not create a Worker.
- The Coordinator selects and owns one implementation Issue at a time, creates/reuses its branch, implements the bounded change, opens/updates the PR, verifies exact-head Actions and completes merge/closeout under repository policy.
- Specialist role names in `AGENT_ROLES.md` are expertise/checklist lenses used by this same Coordinator, not separate chats, agents, identities or leases.
- Do not ask the maintainer to open Worker chats, paste Worker prompts, relay task cards or manually report CI results.
- Do not claim this conversation runs in the background. When the user is not interacting with this conversation, the Coordinator is not executing work.

The active conversation keeps one stable Coordinator Session ID. A new conversation is a replacement Coordinator and must follow the lease/handoff recovery rules before writing. Never run two Coordinators against the same project ledger.

## 3. Required GitHub capabilities

The browser Coordinator must inspect its active GitHub integration before mutating anything.

Required capabilities: read Issues/comments, PRs/reviews/files/branches/checks; create/update branches; create/update files/commits; create/update PRs; read Actions runs/jobs; merge a PR with an expected-head-SHA guard when allowed.

The standard ChatGPT GitHub app is read-only. WebHarvest therefore requires a separately available write-capable GitHub integration in the current conversation. If the integration exposes only read operations, perform read-only discovery, report the exact missing operation, and do not claim, edit, push or create a PR. Never place a PAT, app secret or credentials in chat or GitHub records.

## 4. Coordinator startup and recovery

At the start of the first turn and after any context interruption:

1. Read the current profile, root instructions, workflow, roles, skill and this adapter.
2. Fetch Issue #680 and all comments; resolve the latest valid Coordinator claim/heartbeat/handoff chain using GitHub server timestamps.
3. If this same conversation already owns the valid lease, retain its Session ID. If the lease expired, publish a fresh claim with the same Session ID and re-read #680 before writing.
4. If this is a replacement conversation, do not claim while another Coordinator lease is active unless a valid HANDOFF or separate explicit maintainer authorization names the effective predecessor claim. After eligibility is established, create a new Session ID, post a fresh claim and verify the winning claim.
5. Re-read live `main`, all open PRs, relevant Issues, branches, changed-file sets and exact-head Actions. Never rely on a chat summary or old checkpoint as current facts.
6. Publish a checkpoint before taking a new task. Checkpoint `Dispatch state: OPEN` means the Coordinator itself may select its next product task; it does not authorize Worker creation. Use `PAUSED` when merge/close work, blockers or missing capabilities take priority.

If the ledger, timestamps, GitHub permissions or ownership are ambiguous, stop ownership-changing writes and report the exact blocker.

## 5. Coordinator events

Issue #680 accepts only these top-level event prefixes:
- `COORDINATOR CLAIM`
- `COORDINATOR HEARTBEAT`
- `COORDINATOR CHECKPOINT`
- `COORDINATOR HANDOFF`
- `COORDINATOR CLAIM WITHDRAWN`

A recovery checkpoint uses `Recovery: yes`. Events are append-only; correct mistakes with a new linked event, never by rewriting history.

### Claim

```text
COORDINATOR CLAIM
Session ID: <stable ID for this ChatGPT conversation>
Project ID: web-harvest
Claimed at: <UTC time matching this comment's GitHub created_at>
Lease until: <UTC time; normally four hours after created_at>
Execution surface: chatgpt-web
Worker delegation: none
```

### Heartbeat

A heartbeat renews only the exact active claim it names and must be posted before that lease expires.

```text
COORDINATOR HEARTBEAT
Session ID: <same stable ID>
Claim comment: #680 comment <original claim comment ID>
Heartbeat at: <UTC time matching this comment's GitHub created_at>
Lease until: <UTC time; normally four hours after created_at>
Progress: <actual durable state change or verified work>
Next action: <one bounded action>
```

Do not manufacture heartbeats while idle. If no work is occurring, leave the lease to expire and reacquire it on the next prompt.

### Checkpoint

```text
COORDINATOR CHECKPOINT
Session ID: <stable ID>
Coordinator claim comment: #680 comment <claim comment ID>
Checked at: <UTC time matching this comment's GitHub created_at>
Main SHA: <current main SHA>
Dispatch state: OPEN | PAUSED
Reason: <why the Coordinator may or may not select its next task>
Open PRs: <count and links to material items>
Open product Issues: <count and relevant candidate/blocker links>
Active task: <Issue/PR or none>
Verification: <exact-head state; never call pending/skipped/cancelled a pass>
Blockers: <specific blockers or none>
Next action: <one bounded action>
```

### Handoff / withdrawal

Name the exact claim comment being closed, current Session ID, event timestamp, reason and successor (exact Session ID or `UNASSIGNED — released for election`). A checkpoint does not renew or release a lease.

### Timestamp integrity

GitHub server-side `created_at` is authoritative. Declared claim/heartbeat/checkpoint/handoff event times must match the corresponding comment creation time within five minutes. A heartbeat must reference the exact claim and arrive before its expiry. A declared lease expiry must equal event `created_at + configured lease duration` within five minutes. Missing/ambiguous server timestamps fail closed. Session IDs are opaque and embedded timestamps are not lease evidence.

## 6. One task at a time

1. Close/merge existing eligible PRs and resolve Coordinator-owned blockers before selecting new work.
2. Choose one bounded, ready, dependency-satisfied canonical Issue using Core-first priorities in `AGENT_WORKFLOW.md`.
3. Inspect linked Issues, comments, open PRs and changed-file sets. An open PR is active ownership regardless of claim expiry.
4. Claim the canonical Issue with the same Coordinator Session ID, bounded scope, acceptance criteria, expected paths and timestamp.
5. Create or reuse one branch only after the ownership check.
6. Inspect source/call sites/tests, implement the smallest complete change and run available local/source checks through the tools actually available.
7. Push/update the PR and let GitHub Actions run configured verification gates.
8. Review the complete diff and exact-head results. Merge only when every required gate passes and the merge API accepts the expected head SHA.
9. Verify the merge commit on `main`, record post-merge results and close the Issue only when every acceptance criterion is complete.
10. Select another task only after the current task is terminal and its branch/PR ownership is clear.

Do not dispatch or create another Worker. Do not open placeholder Draft PRs or administrative Issues. If no safe task is ready, keep `Dispatch state: PAUSED` and report the actual product blocker/decision.

## 7. Operating boundary

- Ordinary browser ChatGPT Free is prompt-driven; it does not start or message separate Worker chats.
- Codex Cloud is not included in Free. ChatGPT Work event-triggered GitHub tasks are not available in Free.
- GitHub Actions is the CI/test/security runner, not a model runtime. Do not put OpenAI API keys or ChatGPT account tokens in Actions.
- GitHub Actions may run independent test/security jobs in parallel; these are deterministic CI jobs, not autonomous coding agents.
- A true parallel/background AI-worker runtime requires a separately approved execution provider, security/permissions design and billing model. Do not silently substitute one.

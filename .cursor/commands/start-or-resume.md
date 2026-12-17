# Start or resume WebHarvest work (mandatory)

The complete normal invocation is one line: `PROJECT_REF=https://github.com/web-harvest/web-harvest`. `SESSION_MODE=auto` is implicit. Do not request further setup inputs or narrate routine tool calls; execute through verified closeout and return a concise outcome/blocker.

Use the `webharvest-agent` skill and follow:
- `AGENTS.md`
- `.agent/project.yml`
- `docs/AGENT_MULTI_PROJECT_PROTOCOL.md` (project-neutral router and memory contract)
- `docs/AGENT_WORKFLOW.md` (WebHarvest policy)
- `docs/AGENT_COORDINATOR_MEMORY.md` and ledger Issue #680 (Coordinator adapter)

## Startup / resume

1. Resolve the project reference and validate its profile before reading task state. For a genuinely new chat, register `SESSION STARTED` and derive the stable Session ID from the raw GitHub comment ID under Protocol §1.1 before extended inspection; do not invent a runtime chat ID.
2. Apply the universal session router. Do not select a role from memory or from the absence of a task card.
3. For Coordinator mode, validate/claim the #680 lease, rebuild the project queue, publish a checkpoint and dispatch independent ready tasks in parallel up to the profile limit. Review completed PRs concurrently; do not pause unrelated dispatch for a merge-ready PR.
4. For Worker mode, inspect the assigned/selected Issue, linked PRs, branch/head SHA, existing Session ID, ownership and changed-file conflicts. Own exactly one task; for WRITE mode, own one branch/PR through implementation, tests, CI remediation, PR maintenance, self-review and terminal merge-ready handoff (READ_ONLY_AUDIT uses neither); do not wait for routine Coordinator approval after VALID. Before any automatic self-selection, require that the newest #680 checkpoint matches the currently valid Coordinator Session ID and exact claim comment; the Coordinator claim/lease is valid; `Checked at` matches the checkpoint comment's GitHub `created_at` within five minutes and is within the profile heartbeat interval; `Main SHA` equals live `main`; the checkpoint says `Dispatch state: OPEN`; and a Worker slot is available. Missing, malformed, stale, superseded or `PAUSED` means no self-claim or branch; never fall back to an older `OPEN` checkpoint. A direct task card/reference does not bypass ownership, readiness or changed-path checks.
5. Every chat has one stable project-scoped Session ID and one role. A replacement Coordinator uses `SESSION_REF=latest-coordinator`; a replacement Worker uses `SESSION_REF=task-owner` plus one `TASK_REF` (or an exact predecessor ID). Create a new ID, never impersonate the predecessor, and require a valid owner HANDOFF or explicit maintainer transfer before editing an existing Worker branch.
6. Reconstruct current GitHub main, open Issues/PRs, branches, comments and exact-head CI. Paginate fully.
7. Claim one bounded task before editing. Re-read comments to resolve races. Never self-select while the Coordinator dispatch gate is closed.
8. Inspect evidence and acceptance criteria; only then implement.
9. Keep work on one owned branch/PR, batch coherent changes and verify locally where available.
10. Update canonical GitHub records with exact SHA, actual tests, exact-head CI, blockers and next action.
11. Append Coordinator checkpoint/handoff to #680 as required. Workers report on their own task Issue/PR, not in the group ledger.

## Stop conditions

Stop before ownership-changing writes when PROJECT_REF/profile resolution, ledger access, role routing, claim ordering, task readiness, branch ownership, changed-file overlap or required CI policy is unclear. Use read-only discovery and report the exact unknown. Never reuse another project's memory, tracker IDs or Session IDs.

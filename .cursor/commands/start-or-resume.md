# Start or resume WebHarvest work (mandatory)

Use the `webharvest-agent` skill at `.agents/skills/webharvest-agent/SKILL.md` and follow `AGENTS.md`, `docs/AGENT_WORKFLOW.md` and `docs/AGENT_COORDINATOR_MEMORY.md`.

Do not start by coding or by trusting the prior chat summary.

## Startup / resume sequence

1. Read the mandatory policy, the Coordinator memory protocol and roadmap Issue #1.
2. If this is the explicitly designated Coordinator, fetch Issue #680 and all comments; validate the current lease and latest checkpoint, post/revalidate your own claim, rebuild live GitHub state, then publish a checkpoint before dispatch. Do not use prior chat memory as authority.
2. Inspect live GitHub `main`, all open issues, all open PRs, active branches, changed-file lists, comments and exact-head CI. Inspect local branch/worktree/index state as well.
3. Reconstruct the ownership map: issue → PR → branch/SHA → changed paths → owner/status/next action.
4. If continuing work, prove that the branch and PR still belong to this task and have not been merged, closed, superseded or modified by another session.
5. Before editing, post/update the ownership claim on the canonical issue with stable Session ID, declared role, scope, branch, expected paths and UTC timestamp.
6. Compare expected paths with every open PR. If another agent owns the same issue or overlapping files, stop and coordinate; otherwise choose a different independent ready issue.
7. If all obvious tasks are active, select the next independent ready task in the Core-first dependency order. Do not create a duplicate issue, branch or PR.
8. Inspect evidence and acceptance criteria; only then implement.
9. Batch related edits into one logical commit, verify locally, and push once per coherent checkpoint. Never commit one file at a time just to trigger CI.
10. Update GitHub with exact SHA, CI evidence, remaining work and next action.

## Stop conditions

Stop before editing when ownership, issue readiness, changed-file overlap, branch ancestry or required CI policy is unclear. Preserve the existing work and report the exact unknown. Never force-push, rewrite another agent's branch, or merge another agent's PR.

## Role selection

Before the startup sequence, declare exactly one role from `docs/AGENT_ROLES.md`:
- `COORDINATOR`: only when the maintainer explicitly starts this chat as the group's coordinator.
- `WORKER`: default for every other chat; consume the Coordinator's task card or independently select one unclaimed ready issue.

Use the copy-ready prompts in `docs/AGENT_SESSION_START.md`. Do not assume that Cursor or ChatGPT can start or send messages to another chat. Record all claims and handoffs in GitHub. GitHub comments are advisory coordination records, not transactional locks; follow the tie-break and expiry policy in `docs/AGENT_WORKFLOW.md`.

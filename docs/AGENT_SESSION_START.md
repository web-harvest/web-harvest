# WebHarvest ChatGPT Browser Session Guide

This guide is for the ordinary ChatGPT browser conversation at https://chatgpt.com/. No Desktop app, terminal, Codex CLI, Codex Cloud or separate Worker chat is required.

## Normal startup / resume

Use this one-line prompt in the persistent Coordinator conversation:

```text
PROJECT_REF=https://github.com/web-harvest/web-harvest
```

In the same conversation, a short follow-up such as `Kontynuuj` is enough. The Coordinator loads repository instructions, validates Issue #680, reconstructs the live GitHub state and proceeds with one bounded task.

Optional inputs:
- `TASK_REF=<canonical Issue or PR URL>` asks the Coordinator to prioritize an existing task; the conversation remains the Coordinator.
- `SESSION_MODE=audit` requests a read-only audit.
- `SESSION_MODE=resume SESSION_REF=latest-coordinator` is only for a new conversation replacing a lost/retired Coordinator; active lease/handoff rules still apply.

Do not paste Worker cards, task prompts, branch names or CI commands.

## One conversation

- Keep one persistent ChatGPT browser conversation for WebHarvest.
- The same conversation is the sole Coordinator and keeps one stable Session ID.
- Specialist responsibilities in `AGENT_ROLES.md` are perspectives used inside that conversation, not separate agents/chats.
- Work one product Issue at a time. GitHub Actions may run test/security jobs concurrently; those are CI jobs, not AI Workers.
- Do not start a new Coordinator while the #680 lease is active.
- The Coordinator does not run in the background between user prompts.

## GitHub write capability

The Coordinator needs a write-capable GitHub integration for branch, commit and PR operations. The standard ChatGPT GitHub app is read-only. WebHarvest declares `github-mcp-write` as its repository-write provider; check that the active conversation exposes those operations before claiming or editing.

When only read operations are available:
1. complete a safe read-only inventory;
2. do not post ownership claims or create branches/PRs;
3. report the missing write operation;
4. do not ask for PATs, passwords or tokens in chat.

## Replacement Coordinator

Only replace a Coordinator when the original conversation is genuinely unavailable or retired. Read all #680 comments and resolve the current lease/handoff chain first. An active unhanded lease is not transferable just because a new chat exists.

A replacement creates a new Coordinator Session ID, posts a fresh claim only when eligible, reconstructs current main/Issues/PRs/branches/checks, and publishes a recovery checkpoint before repository mutations.

## Free-plan boundaries

- Ordinary browser Chat is prompt-driven and has no separate Worker-chat/subagent dispatcher.
- Codex Cloud is not included in Free.
- ChatGPT Work event-triggered GitHub tasks are not available in Free.
- GitHub Actions runs repository CI/verification; it does not consume the ChatGPT Free plan allowance or execute model Workers.
- A real background/parallel AI-worker runtime needs a separately approved execution provider, permissions and billing model.

## Source of truth

- Issue #1: product roadmap and Release Stabilization Gate.
- Issue #680: Coordinator claims, heartbeats, checkpoints and handoffs.
- Canonical product Issues: requirements, acceptance and task progress.
- PRs/branches/commits: implementation state.
- GitHub Actions: exact-head verification.

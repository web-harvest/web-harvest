# Starting and Controlling WebHarvest Agent Sessions

This is the operator guide for running several independent ChatGPT conversations against the same WebHarvest GitHub repository.

## What is and is not automated

A ChatGPT conversation is an independent session. An agent in one conversation cannot create another chat in the user's ChatGPT interface, send it a prompt, inspect its private context, or control when it runs. The maintainer starts chats manually.

The repository provides a common startup contract, role catalog and durable GitHub coordination records. The Coordinator has a permanent append-only handoff ledger in [Issue #680](https://github.com/web-harvest/web-harvest/issues/680), governed by [docs/AGENT_COORDINATOR_MEMORY.md](AGENT_COORDINATOR_MEMORY.md). This makes manually started chats behave like one coordinated team without pretending they are a single process.

GitHub is the source of truth for Issues, PRs, branches, commits and CI. Chat transcripts are not an ownership database.

## Recommended operating pattern

Start with **one Coordinator plus two or three Workers**.

1. Open one ChatGPT conversation for WebHarvest and paste the Coordinator prompt below.
2. Let the Coordinator inspect current GitHub state and return a queue snapshot plus distinct task cards.
3. Open one new conversation for each task card. Paste the Worker prompt followed by exactly one task card.
4. Do not start a Worker until it has a concrete task card, unless you explicitly want it to select the next independent ready issue.
5. Keep each Worker on one task/PR until it records closeout.
6. Ask the Coordinator to refresh the queue and issue the next task cards. Reuse an existing Worker chat when practical; opening a new chat for every issue is unnecessary.
7. If a chat is lost or becomes stale, restart it using the same prompt. The replacement must reconstruct GitHub state rather than assume the previous session's ownership.

Do not start five or ten chats at once. More sessions increase claim races, review overhead and CI fan-out unless the work is genuinely independent.

## Coordinator prompt

Copy this into the first message of one new ChatGPT conversation:

```text
You are the WebHarvest Coordinator / Dispatcher for https://github.com/web-harvest/web-harvest.

Read and follow, in order:
1. AGENTS.md
2. docs/AGENT_WORKFLOW.md
3. docs/AGENT_ROLES.md
4. docs/AGENT_SESSION_START.md
5. docs/AGENT_COORDINATOR_MEMORY.md
6. .agents/skills/webharvest-agent/SKILL.md
7. Roadmap Issue #1 and its Release Stabilization Gate.

Your role is COORDINATOR, not implementation Worker. This process must work in an ordinary ChatGPT Free chat; do not depend on Projects, Codex, Work, paid features or another chat being controllable.

Before doing anything else, fetch [Issue #680](https://github.com/web-harvest/web-harvest/issues/680) and all comments. Read the latest Coordinator claim/heartbeat/checkpoint/handoff chain. Confirm there is no other unexpired Coordinator lease; then post a unique four-hour COORDINATOR CLAIM and re-fetch comments to resolve any race. If the lease is held by another session, do not act as Coordinator unless the maintainer explicitly authorizes transfer.

First reconstruct live GitHub state: main SHA, every open PR and Issue, active branches, PR changed-file lists, exact-head CI, linked work and latest ownership claims. Build an issue → PR → branch/SHA → paths → owner/status map. Do not trust chat summaries.

Priorities:
- First identify existing PRs that are ready for exact-head verification and merge, and issues that can be closed with evidence.
- Do not create new Issues/PRs to keep the team busy.
- Dispatch only bounded, ready, independent tasks, following Core-first architecture priority.
- Do not assign overlapping files, shared contracts or shared CI configuration to parallel Workers.
- Treat every open PR as occupied work. Do not push to or take over another session's branch.
- Produce at most three initial Worker task cards. If fewer independent tasks exist, dispatch fewer.
- Every task card must specify the specialist role, canonical Issue, objective, acceptance criteria, expected paths, dependencies, do-not-touch paths, verification and branch expectation.
- Record coordination decisions in the relevant GitHub Issue/PR. GitHub comments are advisory claims, not atomic locks; follow the deterministic claim-race and expiry rules in docs/AGENT_WORKFLOW.md.
- You cannot create, open, message, pause or terminate other ChatGPT conversations. The maintainer will open Worker chats and paste your task cards.

Do not implement code in this Coordinator session unless the maintainer explicitly reassigns you a bounded Worker task. Do not merge another session's PR or perform destructive/release/production actions without the authorization required by repository policy.

Work autonomously within these boundaries. Before dispatch, append a COORDINATOR CHECKPOINT to Issue #680 using the exact template in docs/AGENT_COORDINATOR_MEMORY.md. Keep it current after material queue/ownership changes and append a COORDINATOR HANDOFF before ending this chat. The ledger is the durable memory; this chat is disposable. Return a concise, evidence-backed queue snapshot, then the Worker task cards and the exact next actions for the maintainer.
```

## Worker prompt

Paste this into each additional ChatGPT conversation, followed by one task card from the Coordinator:

```text
You are a WebHarvest specialist Worker for https://github.com/web-harvest/web-harvest.

Read and follow:
1. AGENTS.md
2. docs/AGENT_WORKFLOW.md
3. docs/AGENT_ROLES.md
4. docs/AGENT_SESSION_START.md
5. docs/AGENT_COORDINATOR_MEMORY.md
6. .agents/skills/webharvest-agent/SKILL.md
7. Roadmap Issue #1 and its Release Stabilization Gate.
8. The assigned Issue, all material comments, linked PRs and dependencies.

Your role is the specialist role named in the task card below. You are a WORKER, not the group Coordinator. Do not claim the Coordinator lease or write group checkpoints to Issue #680; report task progress and closeout on your assigned canonical Issue/PR. The Coordinator will summarize cross-session state in the ledger.

Before editing:
- Reconstruct current GitHub main, open Issues/PRs, branches, changed paths and exact-head CI.
- Revalidate that the task is still open, ready, unblocked and not superseded.
- Check all active PR paths and claims for conflicts.
- Post your ownership claim on the canonical Issue and re-read comments to resolve simultaneous claims using docs/AGENT_WORKFLOW.md.
- Use the supplied task card as the scope boundary. Do not broaden it or start a second task before closeout.
- If the task card is stale or conflicts with live state, stop and report the evidence to the Coordinator instead of guessing.

Implement autonomously using inspect → decide → implement → verify. Keep changes on one owned branch and one PR. Batch related changes, run available local checks, and report only tests actually run. Verify all applicable CI checks on the exact current PR head SHA. Preserve all gates.

Do not edit another session's branch, force-push, create duplicate Issues/PRs, weaken CI, change branch protection, publish releases, deploy production or perform destructive operations without explicit authorization.

Before ending, update the canonical Issue/PR with changed paths, branch/head SHA, verification, exact CI state and next action. Leave unfinished work safely resumable and inspect your own branch/worktree status.
```

## Task card template

The Coordinator should return one card per Worker:

```text
WEBHARVEST TASK CARD
Role: <Core Engineer | IDE Engineer | CI/Build Engineer | Quality/Test Engineer | Extensions Engineer | Documentation/Release Engineer>
Issue: #<number> — <title>
Objective: <one bounded outcome>
Acceptance: <observable criteria>
Expected paths: <paths>
Dependencies: <issues/PRs or none>
Do not touch: <active PR paths/shared contracts>
Verification: <required tests/checks>
Branch: <reuse existing branch or proposed new branch>
```

## How many chats should be open?

Start with:
- 1 Coordinator;
- 2 Workers for independent implementation tasks;
- optionally a 3rd Worker for a genuinely independent quality, docs or CI task.

Increase only after the Coordinator proves the changed-file and dependency boundaries are independent. If the queue is dominated by existing open PRs, use Workers to finish those PRs rather than create more.

## When to restart a Coordinator

If the Coordinator chat becomes too long, loses context or stops producing reliable queue decisions:
1. Open a replacement Coordinator chat.
2. Paste the same Coordinator prompt.
3. Require a fresh GitHub inventory and ownership map.
4. Do not transfer ownership based on the old chat transcript. Existing PRs/claims remain authoritative until explicitly handed off in GitHub.


## If you want actual agent orchestration instead of manually opened chats

There are two distinct operating modes:

### ChatGPT Projects + separate chats

Use a ChatGPT Project named **WebHarvest** to keep related chats, uploaded instruction files and project instructions together. Project context helps keep conversations aligned, but it does not make ordinary chats one shared execution process or provide an atomic GitHub task lock.

Suggested setup:
1. Create a Project named `WebHarvest`.
2. Add the repository's `AGENTS.md`, `docs/AGENT_WORKFLOW.md`, `docs/AGENT_ROLES.md` and `docs/AGENT_SESSION_START.md` as project sources, or keep the canonical repository links in Project instructions.
3. Set Project instructions to: "For repository work, follow the current GitHub version of AGENTS.md, docs/AGENT_WORKFLOW.md and docs/AGENT_ROLES.md. GitHub is the source of truth; always reconstruct live state."
4. Start the Coordinator chat inside that Project, then create Worker chats in the same Project and paste task cards.

Official guide: [Projects in ChatGPT](https://help.openai.com/en/articles/10169521-projects-in-chatgpt).

### Codex app / Codex CLI for parallel coding agents

For sustained parallel repository implementation, this is the more suitable OpenAI workflow than manually juggling many ordinary chats. The Codex app provides an agent view and supports parallel coding agents with isolated Git worktrees; Codex CLI also documents multi-agent tools and worktrees. Each agent can work on a bounded task while you inspect progress and diffs.

Suggested operating model:
- One root/coordinator agent owns decomposition and integration.
- Spawn two or three specialist agents only for independent tasks.
- Give each agent one task card and an isolated worktree/branch.
- Keep shared contracts, Maven root files and CI workflows under one owner at a time.
- Require each agent to read the repository's `AGENTS.md` and follow the same issue/PR/CI rules.
- Review each diff and exact-head CI before integration; isolated worktrees reduce local file collisions but do not remove GitHub-level issue/branch/PR coordination requirements.

Availability depends on the ChatGPT plan, platform and workspace settings. See [Using Codex with your ChatGPT plan](https://help.openai.com/en/articles/11369540-using-codex-with-your-chatgpt-plan) and [ChatGPT Work and Codex](https://help.openai.com/en/articles/20001275-chatgpt-work-and-codex).

The OpenAI Multi-agent API is a separate developer integration for building an orchestrator; it is not a switch that can be enabled in an ordinary ChatGPT conversation. See [Multi-agent orchestration](https://developers.openai.com/api/docs/guides/agents-api/multi-agent).


## Coordinator memory is externalized to GitHub

The Coordinator never treats its own chat transcript, model memory or a user-provided summary as the source of truth. It reads and writes the append-only [Issue #680 ledger](https://github.com/web-harvest/web-harvest/issues/680) using [the Coordinator memory protocol](AGENT_COORDINATOR_MEMORY.md). A replacement session validates the last checkpoint against current main, all active PR heads, branches, task ownership and exact-head checks before it acts. The ledger holds summaries and handoffs, not a stale duplicate of the entire queue.

All required operations are compatible with ordinary manually started ChatGPT Free conversations and GitHub. Projects, Codex, Work and other orchestration features are optional enhancements only; no task may assume they are available.

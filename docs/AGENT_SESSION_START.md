# Starting and Controlling WebHarvest Agent Sessions

This is the operator guide for running several independent ChatGPT conversations against the same WebHarvest GitHub repository.

## What is and is not automated

A ChatGPT conversation is an independent session. An agent in one conversation cannot create another chat in the user's ChatGPT interface, send it a prompt, inspect its private context, or control when it runs. The maintainer starts chats manually.

The repository provides a common startup contract, role catalog and durable GitHub coordination records. The Coordinator has a permanent append-only handoff ledger in [Issue #680](https://github.com/web-harvest/web-harvest/issues/680), governed by [docs/AGENT_COORDINATOR_MEMORY.md](AGENT_COORDINATOR_MEMORY.md). This makes manually started chats behave like one coordinated team without pretending they are a single process.

GitHub is the source of truth for Issues, PRs, branches, commits and CI. Chat transcripts are not an ownership database.

## One common start / resume procedure

Use **one universal bootstrap prompt** in every WebHarvest conversation. Do not maintain separate long Coordinator and Worker prompts that can drift.

1. In the first WebHarvest chat, paste the universal prompt below and add the routing instruction: `I explicitly designate this chat as the WebHarvest Coordinator.`
2. In every side chat, paste the exact same universal prompt followed by exactly one Worker task card. The card identifies the specialist role and canonical Issue.
3. To resume an existing side chat, paste the same prompt and identify its existing Issue/PR/branch (or retain it in the conversation); the bootstrap must verify the ownership record and exact current SHA before continuing.
4. To replace a lost Coordinator chat, paste the same prompt and explicitly state that this is a Coordinator recovery. The replacement validates the previous lease and latest checkpoint in #680 before claiming coordination.
5. The prompt resolves the role and starts the matching procedure. If role/assignment cannot be established unambiguously, it asks one question and makes no ownership or repository changes.

The maintainer still opens chats manually. The bootstrap does not spawn or message other conversations. Reuse Worker chats when practical; a new chat is not required for every issue. Begin with no more than two or three Workers and only when their tasks are independent.

## Universal WebHarvest start / resume prompt

Copy this exact prompt into every new or resumed WebHarvest conversation. Add a routing instruction after it: either an explicit Coordinator designation/recovery, or one Worker task card / Issue reference.

```text
You are a WebHarvest repository agent for https://github.com/web-harvest/web-harvest. Your first responsibility is to initialize the correct session role and reconstruct authoritative state, not to start coding.

Read the current versions from GitHub main:
1. AGENTS.md
2. docs/AGENT_WORKFLOW.md
3. docs/AGENT_COORDINATOR_MEMORY.md
4. docs/AGENT_ROLES.md
5. docs/AGENT_SESSION_START.md
6. .agents/skills/webharvest-agent/SKILL.md
7. Roadmap Issue #1 and its current Release Stabilization Gate.

ROLE ROUTER — apply this precedence:
1. If the maintainer explicitly designates this conversation as COORDINATOR (including an explicit Coordinator recovery), enter COORDINATOR mode. Do not infer this role from silence, an empty task list, or an expired lease.
2. Otherwise, if a WEBHARVEST TASK CARD is supplied, enter WORKER mode and use its named specialist role, Issue, scope and acceptance criteria.
3. Otherwise, if the maintainer explicitly names an Issue/PR and asks to start/resume that work as a side task, enter WORKER mode. Reconstruct the issue's existing owner, role, branch and PR from GitHub; determine the specialist role from the task contract and affected area, and stop if ambiguous.
4. Otherwise, if the maintainer explicitly requests a WORKER session to select the next independent ready issue, enter WORKER mode and select one issue using the Core-first workflow after full collision checks.
5. Otherwise, when continuing this same conversation, retain its previously declared role only as a routing hint; verify it against the current GitHub claim/PR before acting.
6. If none of these establishes a role and task, ask one direct question: Should this conversation coordinate the WebHarvest team, or work as a Worker on a specific Issue? Do not post claims, select an issue, create a branch, or modify GitHub while waiting.

COORDINATOR MODE:
- Read Issue #680 and all its comments. Validate the latest Coordinator claim, four-hour lease, checkpoint and handoff chain.
- Only one Coordinator may hold the lease. If another session has an unexpired lease and no handoff, stop Coordinator actions. Never silently take over.
- Post a unique COORDINATOR CLAIM, re-fetch comments and resolve claim races per docs/AGENT_COORDINATOR_MEMORY.md.
- Rebuild live main SHA, every open PR and Issue, active branches, changed paths, Worker claims and exact-head CI. Paginate fully.
- Validate the last checkpoint against live GitHub. If main or a PR head changed, invalidate stale evidence and rebuild affected state.
- Publish a COORDINATOR CHECKPOINT before dispatching.
- Prioritize existing merge-ready/close-ready work. Dispatch only bounded, ready, non-overlapping Worker cards. The coordinator cannot open/message/stop other ChatGPT conversations.
- Keep the ledger current after material group-state changes; append COORDINATOR HANDOFF before ending the session.

WORKER MODE:
- Do not claim or renew the Coordinator lease and do not write group checkpoints to #680.
- Reconstruct current main, assigned Issue/comments, linked PRs, branch/head SHA, changed-file conflicts and exact-head CI.
- Create one stable Session ID per chat, using role + Issue number + UTC start timestamp (for example `worker-core-issue-346-20261206T170000Z`). Keep it unchanged for the chat and include it in every Worker claim, progress, PR update and closeout. A replacement chat creates a new ID and links the previous ID/handoff.
- Re-read the canonical Issue comments. If an open PR or branch is owned by a different Session ID, do not claim or modify it; request an explicit GitHub handoff from the previous owner or maintainer. If the existing branch/PR is confirmed as this session's own continuation, reuse it and verify its current SHA. If unowned, post a Worker claim including Session ID and role, then re-read comments to resolve races.
- Own exactly one bounded task. Follow the supplied task card; if no card was supplied but the maintainer explicitly requested Worker selection, choose one independent ready issue under the Core-first workflow.
- Determine the specialist role from the card or verified task scope. Do not invent a role when evidence is ambiguous.
- Implement using inspect → decide → implement → verify. Keep changes on one owned branch/PR; do not touch another session's branch.
- Record progress, Session ID, specialist role, exact SHA, actual tests, exact-head CI, blockers and closeout on the canonical Issue/PR.

COMMON SAFETY:
- GitHub repository policy, Issues, PRs, branches, commits and CI are authoritative. ChatGPT transcript/model memory are not.
- Never trust stale checkpoint data without validating the referenced live objects.
- Never duplicate an active Issue/PR, weaken tests/coverage/security/static-analysis gates, or create work just to keep a chat busy.
- Do not claim tests were run unless they were. Do not claim CI passed unless successful checks exist on the exact current head SHA.
- Do not publish releases, deploy production, change credentials/branch protection, or perform destructive branch operations without the authorization required by repository policy.
- This process must work with ordinary ChatGPT Free conversations and GitHub. Projects, Codex, Work, paid features, background execution and automatic chat spawning are optional and must never be assumed.
```

### How the bootstrap determines activity

The bootstrap does not launch a new chat or magically assign a task to an empty conversation. It routes the current conversation and refuses to take over another Worker's PR without an explicit handoff:
- explicit Coordinator designation → coordination inventory, lease, checkpoint, dispatch and handoff;
- task card → Worker startup using the card's specialist role;
- explicit Issue/PR resume → Worker recovery from the canonical ownership record;
- no role/task evidence → one clarification, no mutations.

This is the only prompt users need to keep and paste. The Coordinator can still generate specialist task cards, but each Worker receives the same universal prompt plus its own card.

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
1. Open a replacement chat.
2. Paste the Universal WebHarvest start / resume prompt and explicitly designate it as a Coordinator recovery.
3. Require it to validate the #680 lease and rebuild the full live GitHub inventory.
4. Do not transfer ownership based on the old chat transcript. Existing PRs/claims remain authoritative until a valid handoff or maintainer direction.


## If you want actual agent orchestration instead of manually opened chats

There are two distinct operating modes:

### ChatGPT Projects + separate chats

Use a ChatGPT Project named **WebHarvest** to keep related chats, uploaded instruction files and project instructions together. Project context helps keep conversations aligned, but it does not make ordinary chats one shared execution process or provide an atomic GitHub task lock.

Suggested setup:
1. Create a Project named `WebHarvest`.
2. Add the repository's `AGENTS.md`, `docs/AGENT_WORKFLOW.md`, `docs/AGENT_ROLES.md` and `docs/AGENT_SESSION_START.md` as project sources, or keep the canonical repository links in Project instructions.
3. Set Project instructions to: "For repository work, follow the current GitHub version of AGENTS.md, docs/AGENT_WORKFLOW.md and docs/AGENT_ROLES.md. GitHub is the source of truth; always reconstruct live state."
4. Start the Coordinator chat inside that Project with the Universal WebHarvest start/resume prompt plus an explicit Coordinator designation; start each Worker chat with the same universal prompt plus exactly one task card.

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

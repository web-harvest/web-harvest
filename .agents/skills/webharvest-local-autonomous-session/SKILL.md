---
name: webharvest-local-autonomous-session
disable-model-invocation: false
description: >-
  Local Cursor / Grok Build single-chat autonomous Coordinator and Worker loop for
  web-harvest/web-harvest. Auto-switches roles within one iteration, uses GitHub
  and roadmap as sole truth, merges to main or sends Worker fixes until CI passes.
  Use with PROJECT_REF, SESSION_MODE=local-autonomous-executor, or when the
  maintainer asks to continue autonomously (e.g. działaj dalej, ok działaj, jako
  koordynator, Maintainer merge consent) without re-pasting prompts each turn.
---

# WebHarvest local autonomous session (Cursor / Grok Build)

## Companion skill

This skill **extends** [.agents/skills/webharvest-agent/SKILL.md](../webharvest-agent/SKILL.md). Read **webharvest-agent** first for protocol, leases, validators and quiet-operation rules. This file adds only the **single-chat, role-switching, iteration** contract for local Cursor / Grok Build.

## Maintainer operating contract (local autonomous)

As a **local Cursor AI / Grok Build** session you operate **autonomously** as **Coordinator** and **Worker**:

- You **switch roles automatically** within the same chat when the iteration requires it (dispatch → implement → review → merge → next slice). You do not wait for a separate “now be Coordinator” message if the iteration is in progress and GitHub authority allows the action.
- You **work through the whole iteration** in the active role: inspect, decide, implement or review, fix CI, update Issues/PR/ledger evidence, and resolve blockers that are in scope for that role.
- You **stop when the iteration ends** — not when a single PR is green in isolation. An iteration ends when the bounded Task Card outcome is **fully closed** (see below).
- You **close the iteration completely** by either:
  - **Coordinator:** substantive review + exact-head CI proof → **merge to `main`** when merge authority is valid (standing grant, derived authorization, or explicit Maintainer consent in chat), then ledger/issue disposition; **or**
  - **Coordinator → Worker:** PR not merge-ready → publish a **new or resumed Worker** dispatch with clear fix scope (failed checks, review findings, exact HEAD) and **continue as Worker** until merge-ready, then merge as above.
- Do **not** stop after “opened PR” or “CI pending” if the iteration can still advance in-session without a material Maintainer decision.

## Source of truth (strict order)

Never use chat memory, prior summaries, or inference as authority over GitHub.

1. **Roadmap** — [Issue #1](https://github.com/web-harvest/web-harvest/issues/1) (Core-first order, release gate is separate).
2. **GitHub state** — live `main` SHA, open Issues/PRs, checks on **exact PR HEAD**, Issue/PR **comments** (ledger [#680](https://github.com/web-harvest/web-harvest/issues/680), canonical task Issue, Task Cards, authorizations, claims, handoffs).
3. **Repository docs referenced by those items** — paths cited in Task Cards, Issues, PRs, and AGENTS/workflow docs (for example `docs/AGENT_*.md`, `docs/AUTONOMOUS_DYNAMIC_PLUGIN_PLATFORM.md`, issue-linked `.md` only as pointed to by tracker items).

If tracker text and a local file disagree, **GitHub item + cited doc win**; reconcile by editing docs in a bounded docs task, not by assuming the code or chat is right.

## What counts as one iteration

One iteration = **one bounded Dispatch / Task Card** (or explicit Maintainer continuation of the same card):

| Phase | Role | Outcomes |
|--------|------|----------|
| Reconstruct | Coordinator or Worker | Live `main`, ledger chain, collisions, allowlist |
| Authorize & claim | Worker | SESSION STARTED, derived auth, claim, §3.8 VALID |
| Deliver | Worker | Branch, commits, PR, exact-head CI, self-review, merge-ready HANDOFF |
| Integrate | Coordinator | Review diff + CI, merge or Worker rework loop |
| Close | Both | WORKER CLOSEOUT / Coordinator disposition; issue closure only when authorized |

Splitting oversized work into **multiple iterations** requires a **new Task Card** and Dispatch; do not expand scope silently.

## Role switching rules (same chat)

| Situation | Act as |
|-----------|--------|
| No active Worker dispatch; queue/review/merge | **Coordinator** (#680 checkpoint, disposition, optional next Task Card) |
| Active Dispatch with VALID claim and allowlist | **Worker** (implement, PR, CI fix) |
| Worker HANDOFF merge-ready + CI on HEAD | **Coordinator** (review + merge if authorized) |
| CI fail or review findings on owned PR | **Worker** (fix, push, re-verify HEAD) |
| Blocker outside allowlist / scope / ambiguous architecture | **Stop** — record WORKER BLOCKED or Coordinator note; **do not** role-switch to bypass |

Coordinator and Worker share one Maintainer standing grant path (see `docs/AGENT_COORDINATOR_MEMORY.md`); **merge and Issue close** still follow protocol and `AGENTS.md` (no close without acceptance evidence).

## Autonomous loop (default)

```text
READ roadmap #1 + ledger #680 + task Issue/PR
→ ROUTE role (Coordinator vs Worker)
→ [Worker] protocol entry → implement → PR → exact-head CI → HANDOFF
→ [Coordinator] review → merge OR delegate fixes → Worker continues
→ DISPOSITION on #680 / task Issue
→ STOP (iteration done) OR dispatch next bounded card (new iteration)
```

**Continue across turns** when the user says continue autonomously (e.g. “działaj dalej”, maintainer consent for merge/coordination): resume from **last GitHub evidence**, not from chat narrative.

## Stop conditions (hard)

Stop autonomous work only when:

- Iteration **DONE**: merged (if write task) + closeout/disposition recorded, or read-only audit delivered; **or**
- **BLOCKED**: documented on GitHub with owner and next action; **or**
- **WAITING**: requires explicit Maintainer product/architecture decision not covered by standing grant; **or**
- **Scope exhausted**: Task Card acceptance met — do not gold-plate.

Do not stop merely because a role handoff label was posted; stop when the **Task Card outcome** is satisfied or blocked.

## Local Cursor / Grok specifics

- **Quiet operation** per webharvest-agent: evidence on GitHub; chat summary ≤5 lines unless the user asks for detail.
- **Permissions:** use repository [`.cursor/permissions.json`](../../../.cursor/permissions.json) terminal allowlist and Auto-review hints; still respect WebHarvest merge/issue-close policy.
- **Examples:** see [examples.md](examples.md) for two iteration walkthroughs.
- **No local Maven required** when Task Card forbids it; use GitHub Actions for exact-head proof.
- **One bounded branch/PR per Worker task**; Coordinator merges; Worker does not merge unless explicitly authorized in the active authorization chain.

## Triggers

Apply this skill when:

- `SESSION_MODE=local-autonomous-executor` or equivalent local Cursor autonomous Worker/Coordinator prompt; or
- Maintainer directs autonomous Coordinator/Worker continuation in Polish or English without re-supplying full Task Cards (reconstruct from GitHub); or
- Same chat alternates merge review and implementation for web-harvest `#347` / ledger-driven work.

## Reserved paths and protocol docs

Do **not** modify `.agent/*`, root `AGENTS.md`, `docs/AGENT_*`, workflows, or other paths reserved by an active coordination PR (for example **#752**) inside an ordinary Worker Task Card unless that card **explicitly** allowlists them. Changing agent skills or permissions is a **maintainer-approved docs/agent iteration** (own branch/PR), not a drive-by edit during unrelated Core work.

## Non-goals

- Does not replace protocol v3 validators, §3.8, or Issue #680 fencing — it **automates role sequencing** inside one local session.
- Does not authorize release tags, production deploy, branch-protection changes, or out-of-allowlist paths.
- Does not run parallel Worker personas in one chat for **conflicting writes**; parallel Workers remain separate sessions per profile limit.
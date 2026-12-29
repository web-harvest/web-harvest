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

**Iterations are defined by the roadmap**, not by a single PR. Start from [Issue #1](https://github.com/web-harvest/web-harvest/issues/1) (Core-first dependency order) and the canonical umbrella Issues it points to (for example #347, #346, #349). An **iteration** is a **bounded roadmap slice** — one milestone or coherent delivery tranche toward that slice — and normally requires **more than one PR**.

| Rule | Requirement |
|------|-------------|
| Branch base | Every **new** PR branches from **current `main`** after prior PRs in the same iteration are merged (rebase or fresh branch from `origin/main`; do not stack long-lived divergent bases). |
| Merge target | Each PR merges to **`main`** when review + exact-head CI are OK and merge authority is valid. |
| PR scope | **One bounded PR per deliverable** (docs-only, one Core slice, etc.); the **iteration** closes only when the **roadmap slice acceptance** for that tranche is met or explicitly deferred. |
| Sequencing | Prefer **merge PR₁ → update local `main` → branch PR₂ from `main` → …** inside the same iteration; do not leave merged work only on stale branches. |

Typical flow **within one iteration** (may repeat many times):

| Step | Role | Outcomes |
|------|------|----------|
| Plan slice | Coordinator | Map roadmap #1 → umbrella Issue → next tranche; optional Task Card / Dispatch per PR |
| Deliver | Worker | Branch from **`main`** → implement → one PR → exact-head CI → HANDOFF |
| Integrate | Coordinator | Review → **merge to `main`** or Worker fix loop |
| Next PR | Worker/Coordinator | Fetch **`main`**, start next PR for same iteration until slice acceptance |
| End iteration | Coordinator | Disposition on #680 / umbrella Issue; close Issues only when all acceptance criteria evidenced |

A **new iteration** (new roadmap slice or dependency tranche) needs explicit Coordinator queueing — new Task Card/Dispatch as required by protocol — not silent scope expansion.

**Dispatch / Task Card** usually maps to **one PR**, not the whole iteration. Multiple Dispatches may belong to **one iteration** when the roadmap slice requires multiple merged PRs.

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
READ roadmap #1 → pick iteration slice (umbrella Issue)
→ REPEAT until slice acceptance:
    branch from current main → Worker: PR → CI → HANDOFF
    → Coordinator: review → merge to main (if OK)
→ DISPOSITION on #680 / umbrella Issue
→ STOP iteration OR select next roadmap slice (new iteration)
```

**Continue across turns** when the user says continue autonomously (e.g. “działaj dalej”, maintainer consent for merge/coordination): resume from **last GitHub evidence**, not from chat narrative.

## Stop conditions (hard)

Stop autonomous work only when:

- Iteration **DONE**: roadmap slice acceptance evidenced (often **multiple PRs** already merged to `main`) + disposition recorded, or read-only audit delivered; **or**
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
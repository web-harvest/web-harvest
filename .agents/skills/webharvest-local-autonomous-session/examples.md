# Local autonomous session — examples

Abbreviated; full rules in [SKILL.md](SKILL.md) and [webharvest-agent](../webharvest-agent/SKILL.md).

## Example A — one iteration, two PRs (#347 roadmap slice)

**Iteration goal (roadmap):** document lifecycle contract, then wire ledger pins — umbrella #347 stays open until full acceptance.

1. **PR₁ (docs):** branch from `main` → #784 → merge → `main` at SHA₁.
2. **PR₂ (Core pins):** `git fetch origin main`; branch from **SHA₁** → #785 → merge → `main` at SHA₂.
3. **PR₃ (retirement on publish):** branch from **SHA₂** → #786 → merge → `main` at SHA₃.
4. **Iteration not done:** #347 acceptance still missing (managed source, conformance, etc.). **Stop** delivering this tranche only when next roadmap PR is queued or blocked.
5. Each PR had its own Worker HANDOFF; Coordinator merged each to `main` when CI OK.

## Example B — single PR with CI fix (still branches from main)

1. Branch from current `main` → PR fails CI.
2. **Worker** fix on same branch, push, re-verify exact HEAD.
3. **Coordinator** merge to `main`.
4. Next work in the **same iteration:** new branch from updated `main`, not from pre-merge topic branch.

## Anti-patterns

- Stopping after the first merged PR when the roadmap iteration still needs more PRs from `main`.
- Branching PR₂ from an old topic branch instead of **current `main`** after PR₁ merged.
- Stopping after `gh pr create` while CI is still pending and fixes are obviously local.
- Merging without exact-head check SHA recorded in PR/Issue.
- Editing `AGENTS.md` or `.agent/project.yml` during a Core-only Task Card.
- Treating chat summary as source of truth instead of GitHub comments and live `main`.
# Local autonomous session — examples

Abbreviated; full rules in [SKILL.md](SKILL.md) and [webharvest-agent](../webharvest-agent/SKILL.md).

## Example A — documentation iteration (merge on main)

1. **Coordinator** reads #680 + #1 + Task Card (allowlist: one `.md` file).
2. **Worker** `SESSION STARTED` → derived auth → claim → §3.8 VALID → branch → edit → PR.
3. **Worker** waits exact-head CI on PR HEAD → HANDOFF merge-ready on canonical Issue.
4. **Coordinator** reviews diff (docs only, FACT/TARGET labels) → merges PR → records disposition on #680.
5. **Worker** CLOSEOUT DONE; Issue stays OPEN if acceptance incomplete.
6. **Stop** — iteration ended.

## Example B — Core iteration (CI fix loop)

1. **Worker** delivers PR #N for #347 allowlisted paths; CI fails on test compile.
2. **Same chat as Worker:** fix, push, re-run checks on new HEAD (no new Dispatch if same card).
3. CI green → HANDOFF merge-ready.
4. **Coordinator** review → merge to `main` (Maintainer autonomous consent + standing grant).
5. **Coordinator** optional next Task Card for following slice; **stop** if Maintainer did not ask to chain another iteration.

## Anti-patterns

- Stopping after `gh pr create` while CI is still pending and fixes are obviously local.
- Merging without exact-head check SHA recorded in PR/Issue.
- Editing `AGENTS.md` or `.agent/project.yml` during a Core-only Task Card.
- Treating chat summary as source of truth instead of GitHub comments and live `main`.
# WebHarvest — final branch debt elimination

**Date:** 2026-12-01  
**Repo:** `web-harvest/web-harvest`  
**Canonical main SHA:** `a89dd6aa620c2d971e5159b340bc98c621b95c86`  
**Source of truth:** GitHub only (SourceForge not used)

## 1. Branch counts

| Scope | Before this session | After |
|---|---:|---:|
| Local branches | 9 | 5 |
| Remote `origin/*` (excl. HEAD) | 105 | 6 |
| Open PRs | 0 | 0 |

Baseline was taken after `git fetch origin --prune` against current `origin/main` (`a89dd6aa`). Earlier 2026-11-28 / morning-2026-12-01 reports were **not** treated as current.

## 2. Deleted local branches

| Branch | Classification | Tip SHA (at deletion) |
|---|---|---|
| `ci/bootstrap` | SUPERSEDED | `5b2bb0b4` |
| `docs/branch-cleanup-audit-20261201` | MERGED_SAFE (#492) | `9e4deced` |
| `implementation/issue-63-ci-event-deduplication` | SUPERSEDED by #134 concurrency | `35f60948` |
| `stabilization/ts-validation-25-26-27` | SUPERSEDED (extracts on main) | `7b6e7007` |

Working tree was on `main` with only untracked report artifacts; no dirty committed worktrees were removed.

## 3. Deleted remote branches

**99** remote branches deleted in this session. Full list with tip SHA: [`remote-deleted-this-session.txt`](remote-deleted-this-session.txt).

Breakdown:

- **MERGED_SAFE:** 21 — tip equals merged PR head, ancestry, or cherry-equivalent to `main`
- **SUPERSEDED:** 78 — unique tip commits exist historically, but residual value is already on `main` in evolved form (lifecycle stack #403 + #428–#497; docs/tools newer on main)

Failures: **0** (`remote-delete-failures-this-session.txt` empty of failures).

Prior campaign deletions (45 on 2026-12-01 morning, 147 on 2026-11-28) remain recorded under `reports/branch-cleanup/` and `reports/branch-cleanup-20261128/`.

## 4. Changes transferred into main

**No new code INTEGRATE PR was required in this session.**

Evidence that previously REVIEW / large-stack work is already on current `main`:

| Theme | Evidence on `main` |
|---|---|
| Execution ownership / resource ledger / drain | `ExecutionOwner`, `ResourceLedger`, `ResourceDrainTrackedSession`, drain await + diagnostics tests |
| EventBus / lifecycle integration | Merged via PR **#403** (`maintenance/runtime-lifecycle-integration`) |
| JDBC / FTP / HTTP / SMTP / Browser ownership | Merged via **#410–#421** and follow-ons; module lifecycle tests present |
| Cancellation / interruption / deadlines | `ExecutionDeadline` + HTTP `deadline.cap(...)`; interruption contract tests through **#493–#497** |
| Plugin registry / XML / config docs | Current `docs/PLUGIN_REGISTRY_GENERATION_DESIGN.md`, `CONFIGURATION_PARAMETER_AND_SECRET_MODEL.md`, XML audits |
| Security / redaction / SBOM | Current `tools/ci/shaded_*.py`, OSV workflows, XXE hardening already on main |
| CI dedup (`issue-63`) | Superseded by concurrency groups in PR **#134** |

Old stack tips still **differ** in blob SHA from `main` because `main` continued evolving after those stacks; they do **not** contain production Java paths absent from `main`. Merging them wholesale would reintroduce superseded implementations.

## 5. Preserved branches

| Branch | Class | Reason |
|---|---|---|
| `main` | KEEP | Sole current development line |
| `2.2.x` | ARCHIVE | Owner decision 2026-12-01: archival release line |
| `feature/core-execution-spi` | KEEP | Unapproved SPI concept (`WorkPlan`/`WorkExecution`); blocked pending Issue #383 / architecture decision |
| `runtime/context-identity-propagation` | KEEP | Alternate ThreadLocal `ExecutionIdentity` model; must not merge beside `ExecutionOwner` without decision |
| `stabilization/comprehensive-cleanup-20261113` | ARCHIVE | Historical GO/STOP audit; extract already on main under `reports/branch-cleanup/` |
| `build/shaded-class-origin-audit` | ARCHIVE | Forced retention of shaded-origin audit lineage; current tools on main are newer |

## 6. Unresolved / deferred

1. **Architecture decision required** before any merge of `feature/core-execution-spi` (Issue #383) or `runtime/context-identity-propagation` (Issue #357 related).
2. **TS/Jest validation workflow** from retired `stabilization/ts-validation-25-26-27` remains extracted under `reports/branch-cleanup/remaining-review-extracts/`; not restored as production CI (IDE Stage deferred).
3. **`ci/bootstrap` workflows** (`core-ci.yml` / `full-build.yml`) remain extracted; current main uses the broader workflow set instead.
4. Whether ARCHIVE branches may later be deleted after owner acceptance of extracts is **not** decided here.

## 7. Tests and CI

No code change was introduced; verification is exact-head CI on `main` `a89dd6aa`:

| Check | Result |
|---|---|
| Java 17 Reactor Static Analysis | success |
| FTP Module Coverage CI | success |
| Verify GitHub Actions dependency lockfile | success |
| Full reactor tests + static analysis (check-run) | success |
| FTP tests + JaCoCo 80% gate (check-run) | success |
| verify (check-run) | success |
| Full Core verify for runtime integration PRs | skipped (not applicable to push-main path) |

Semantic Core Contract CI last green on nearby main heads (`f4a690aa`, `79b2de3a`); not re-claimed for `a89dd6aa` without a dedicated run.

## 8. Final main SHA

`a89dd6aa620c2d971e5159b340bc98c621b95c86` — `test(ftp): cover PUT abort before completion acknowledgement`

## 9. Pull requests

Open PRs before and after: **0**. No PR heads/bases were deleted while open.

## 10. Worktrees / uncommitted work

- Single worktree: `/Users/robertbala/src/web-harvest-git` on `main`.
- No additional worktrees.
- Untracked session artifacts only under `reports/branch-cleanup-20261201-final/` (and residual untracked copies under `reports/branch-cleanup/`); no unique implementation work left solely in a dirty tree.

## Prevention

- GitHub setting **`delete_branch_on_merge`** set to **`true`** during this session.
- Default branch confirmed: **`main`**.
- Policy remains: new PRs base on `main`; stacked branches are exceptions and merge bottom-up.

## Method (short)

1. Inspect: status, remotes, worktrees, branches, all PR states, exact SHAs  
2. Classify: KEEP / ARCHIVE / MERGED_SAFE / SUPERSEDED / INTEGRATE / REVIEW  
3. Deep-compare REVIEW stacks vs #403/#428–#497 (ancestry, cherry, tip blobs, production Java absence)  
4. Integrate only missing value → none required  
5. Verify main CI at exact SHA  
6. Delete MERGED_SAFE + SUPERSEDED remotes/locals; preserve KEEP/ARCHIVE  

# Remaining branch-cleanup decisions

## Completed in the 2026-12-01 campaign

- Local branches classified as DELETE were removed after worktree/dependency checks.
- **45 remote branches were deleted**; the exact names are recorded in `remote-deleted.txt`.
- The remote deletion list was independently counted: 45 entries.
- `2.2.x` was retained as ARCHIVE by explicit owner decision; do not delete without a later explicit decision.
- Architectural KEEP refs and their knowledge extracts were preserved.

## Retained architectural references

- `feature/core-execution-spi` — candidate execution SPI; architecture decision required before merge.
- `runtime/context-identity-propagation` — do not introduce a parallel identity/ThreadLocal model without an explicit decision.
- `stabilization/comprehensive-cleanup-20261113` — historical architecture report preserved as an extract; branch remains ARCHIVE pending owner acceptance of the extract.

## Local REVIEW items

These are not deletion candidates until their unique content is either ported, explicitly rejected, or preserved and accepted:

### `ci/bootstrap`
- Adds `.github/workflows/core-ci.yml` and `full-build.yml`, absent from main at audit time.
- Also changes the Surefire/Failsafe split in `webharvest-core/pom.xml`.
- Decide whether useful jobs should be ported into the current CI design.

### `implementation/issue-63-ci-event-deduplication`
- Narrows `semantic-core-ci.yml` push triggers to reduce duplicate push/PR runs.
- Compare with current workflow before deciding whether to port.

### `stabilization/ts-validation-25-26-27`
- Contains unique TypeScript/Jest validation workflow and frontend documentation.
- Overlaps `ci/bootstrap`; requires a bounded equivalence/porting review.

## Remote REVIEW backlog

The 45 confirmed deletions do not authorize further bulk cleanup. Remaining runtime/lifecycle and architecture branches must be audited by topic, including ancestry, patch equivalence, changed paths, dependencies and current main behavior. Do not delete based on age, naming or apparent overlap.

Priority audit groups:
1. Resource ledger, leases, bounded close/retirement and shutdown.
2. Execution owner/context, session quiescence, termination disposition and worker exit.
3. EventBus/listener ownership and runtime retirement.
4. Plugin registry generations, XML configuration and global parameter/secret-provider design.
5. CI, frontend validation and distribution/SBOM branches.

## Evidence and scope notes

- The branch audit records the pre-cleanup inventory and classification snapshot; it is not a live branch count.
- `remote-deleted.txt` is the authoritative per-branch deletion record for this campaign.
- Local worktree paths and temporary-directory observations are intentionally omitted from the published report.
- This document is a decision queue, not an instruction to delete remaining REVIEW branches.
